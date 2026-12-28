package com.asthor.coreservice;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockHttpServletResponse;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.fail;

/**
 * Real concurrency without sleeps: a separate transaction holds a PostgreSQL lock, each request is only
 * started once the previous one is seen waiting on a lock, and then the lock is released. A request that
 * finishes without ever waiting also lets the test go on, so a missing guard shows as a wrong status.
 */
class ApiConcurrencyIT extends ApiTestSupport {

    private static final Duration TIMEOUT = Duration.ofSeconds(20);

    @Autowired
    private DataSource dataSource;

    private record Outcome(MockHttpServletResponse first, MockHttpServletResponse second) {
    }

    // HU-03 and HU-04, D2: the incident takes the asset first.
    @Test
    void decommissionWaitsForTheIncidentBeingCreated() throws Exception {
        long assetId = newAsset();

        // Lets the creation lock the asset and stops it at the insert.
        Outcome outcome = race("LOCK TABLE asthor.incidents IN EXCLUSIVE MODE",
                () -> post(INCIDENTS, incidentBody(assetId)),
                () -> decommission(assetId));

        expect(outcome.first(), 201);
        expectProblem(outcome.second(), 409, "ASSET_HAS_ACTIVE_INCIDENTS",
                ASSETS + "/" + assetId + "/decommission");
        assertThat(assetStatus(assetId)).isEqualTo("ACTIVE");
        assertThat(incidentsOf(assetId)).isOne();
    }

    // HU-03 and HU-04: the decommission takes the asset first.
    @Test
    void incidentCreationWaitsForTheDecommission() throws Exception {
        long assetId = newAsset();

        // Lets the decommission lock the row and stops it at the update.
        Outcome outcome = race("LOCK TABLE asthor.assets IN SHARE MODE",
                () -> decommission(assetId),
                () -> post(INCIDENTS, incidentBody(assetId)));

        expect(outcome.first(), 200);
        expectProblem(outcome.second(), 409, "ASSET_DECOMMISSIONED", INCIDENTS);
        assertThat(assetStatus(assetId)).isEqualTo("DECOMMISSIONED");
        assertThat(incidentsOf(assetId)).isZero();
    }

    // HU-02 and HU-03: an edit must not bring back an asset being decommissioned.
    @Test
    void editWaitsForTheDecommission() throws Exception {
        long assetId = newAsset();

        Outcome outcome = race("LOCK TABLE asthor.assets IN SHARE MODE",
                () -> decommission(assetId),
                () -> put(ASSETS + "/" + assetId, assetBody("Edited")));

        expect(outcome.first(), 200);
        expectProblem(outcome.second(), 409, "ASSET_DECOMMISSIONED", ASSETS + "/" + assetId);
        assertThat(assetStatus(assetId)).isEqualTo("DECOMMISSIONED");
    }

    // HU-07, D1 and D2: the reopening takes the asset first.
    @Test
    void decommissionWaitsForTheIncidentBeingReopened() throws Exception {
        long assetId = newAsset();
        long id = resolvedIncident(assetId);

        // Lets the reopening lock the asset and stops it at the incident update.
        Outcome outcome = race("SELECT 1 FROM asthor.incidents WHERE id = " + id + " FOR UPDATE",
                () -> changeStatus(id, "IN_PROGRESS"),
                () -> decommission(assetId));

        expect(outcome.first(), 200);
        expectProblem(outcome.second(), 409, "ASSET_HAS_ACTIVE_INCIDENTS",
                ASSETS + "/" + assetId + "/decommission");
        assertThat(assetStatus(assetId)).isEqualTo("ACTIVE");
        assertThat(incidentStatus(id)).isEqualTo("IN_PROGRESS");
    }

    // HU-07 and D2: the decommission takes the asset first.
    @Test
    void reopeningWaitsForTheDecommission() throws Exception {
        long assetId = newAsset();
        long id = resolvedIncident(assetId);

        Outcome outcome = race("LOCK TABLE asthor.assets IN SHARE MODE",
                () -> decommission(assetId),
                () -> changeStatus(id, "IN_PROGRESS"));

        expect(outcome.first(), 200);
        expectProblem(outcome.second(), 409, "ASSET_DECOMMISSIONED", INCIDENTS + "/" + id + "/status");
        assertThat(assetStatus(assetId)).isEqualTo("DECOMMISSIONED");
        assertThat(incidentStatus(id)).isEqualTo("RESOLVED");
    }

    // HU-07: both requests read the same version before either of them can write.
    @Test
    void simultaneousStatusChangesEndInOneSuccessAndOneConflict() throws Exception {
        long id = newIncident(null);
        expect(changeStatus(id, "IN_PROGRESS"), 200);

        Outcome outcome = race("SELECT 1 FROM asthor.incidents WHERE id = " + id + " FOR UPDATE",
                () -> changeStatus(id, "RESOLVED"),
                () -> changeStatus(id, "RESOLVED"));

        assertOneWinner(outcome, INCIDENTS + "/" + id + "/status", INCIDENTS + "/" + id + "/status");
        assertThat(jdbc.queryForObject("SELECT version FROM asthor.incidents WHERE id = ?", Long.class, id))
                .isEqualTo(2L);
    }

    // HU-06 and HU-07: an assignment based on stale data must not overwrite a resolution.
    @Test
    void assignmentAndStatusChangeOnTheSameVersionDoNotOverwriteEachOther() throws Exception {
        long id = newIncident(null);
        expect(changeStatus(id, "IN_PROGRESS"), 200);
        String url = INCIDENTS + "/" + id;

        Outcome outcome = race("SELECT 1 FROM asthor.incidents WHERE id = " + id + " FOR UPDATE",
                () -> changeStatus(id, "RESOLVED"),
                () -> assign(id, "late writer"));

        assertOneWinner(outcome, url + "/status", url + "/assignee");
        MockHttpServletResponse stored = expect(get(url), 200);
        if (outcome.first().getStatus() == 200) {
            assertThat(ApiConcurrencyIT.<String>read(stored, "$.status")).isEqualTo("RESOLVED");
            assertThat(ApiConcurrencyIT.<Object>read(stored, "$.assignee")).isNull();
        } else {
            assertThat(ApiConcurrencyIT.<String>read(stored, "$.status")).isEqualTo("IN_PROGRESS");
            assertThat(ApiConcurrencyIT.<String>read(stored, "$.assignee")).isEqualTo("late writer");
        }
    }

    private static void assertOneWinner(Outcome outcome, String firstUrl, String secondUrl) {
        assertThat(List.of(outcome.first().getStatus(), outcome.second().getStatus()))
                .containsExactlyInAnyOrder(200, 409);
        boolean firstLost = outcome.first().getStatus() == 409;
        expectProblem(firstLost ? outcome.first() : outcome.second(), 409, "CONCURRENT_MODIFICATION",
                firstLost ? firstUrl : secondUrl);
    }

    private Outcome race(String lockSql, Callable<MockHttpServletResponse> first,
            Callable<MockHttpServletResponse> second) throws Exception {
        try (ExecutorService threads = Executors.newFixedThreadPool(2)) {
            Future<MockHttpServletResponse> firstResult;
            Future<MockHttpServletResponse> secondResult;
            try (Connection holder = dataSource.getConnection()) {
                holder.setAutoCommit(false);
                try (Statement statement = holder.createStatement()) {
                    statement.execute(lockSql);
                    firstResult = threads.submit(first);
                    awaitLockWaiters(1, firstResult);
                    secondResult = threads.submit(second);
                    awaitLockWaiters(2, secondResult);
                } finally {
                    release(holder);
                }
            }
            return new Outcome(firstResult.get(TIMEOUT.toSeconds(), TimeUnit.SECONDS),
                    secondResult.get(TIMEOUT.toSeconds(), TimeUnit.SECONDS));
        }
    }

    private static void release(Connection holder) throws SQLException {
        holder.rollback();
    }

    private void awaitLockWaiters(int expected, Future<?> request) {
        long deadline = System.nanoTime() + TIMEOUT.toNanos();
        while (!request.isDone()) {
            Integer waiting = jdbc.queryForObject("SELECT count(*) FROM pg_stat_activity "
                    + "WHERE datname = current_database() AND wait_event_type = 'Lock'", Integer.class);
            if (waiting != null && waiting >= expected) {
                return;
            }
            if (System.nanoTime() > deadline) {
                fail("Request neither finished nor waited on a lock within " + TIMEOUT);
            }
            Thread.onSpinWait();
        }
    }

    private long resolvedIncident(long assetId) {
        long id = newIncident(assetId);
        expect(changeStatus(id, "IN_PROGRESS"), 200);
        expect(changeStatus(id, "RESOLVED"), 200);
        return id;
    }

    private String incidentStatus(long id) {
        return jdbc.queryForObject("SELECT status FROM asthor.incidents WHERE id = ?", String.class, id);
    }

    private String assetStatus(long id) {
        return jdbc.queryForObject("SELECT status FROM asthor.assets WHERE id = ?", String.class, id);
    }

    private int incidentsOf(long assetId) {
        return jdbc.queryForObject("SELECT count(*) FROM asthor.incidents WHERE asset_id = ?",
                Integer.class, assetId);
    }
}
