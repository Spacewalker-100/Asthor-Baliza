package com.asthor.coreservice;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockHttpServletResponse;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;

/** A request blocked longer than {@code lock_timeout} fails with a conflict instead of holding its connection. */
class LockTimeoutIT extends ApiTestSupport {

    @Autowired
    private DataSource dataSource;

    @Test
    void poolConnectionsHaveALockTimeout() {
        assertThat(jdbc.queryForObject("SHOW lock_timeout", String.class)).isEqualTo("5s");
    }

    // Explicit SELECT ... FOR UPDATE on the asset.
    @Test
    void waitingForALockedAssetEndsInConflict() throws SQLException {
        long assetId = newAsset();
        String url = ASSETS + "/" + assetId;

        MockHttpServletResponse response = whileHolding(
                "SELECT 1 FROM asthor.assets WHERE id = " + assetId + " FOR UPDATE",
                () -> decommission(assetId));

        expectProblem(response, 409, "CONCURRENT_MODIFICATION", url + "/decommission");
        assertThat(LockTimeoutIT.<String>read(get(url), "$.status")).isEqualTo("ACTIVE");
        expect(decommission(assetId), 200);
    }

    // The wait happens in the UPDATE issued by the flush, a different path in Hibernate.
    @Test
    void waitingToWriteALockedIncidentEndsInConflict() throws SQLException {
        long id = newIncident(null);
        String url = INCIDENTS + "/" + id + "/status";

        MockHttpServletResponse response = whileHolding(
                "SELECT 1 FROM asthor.incidents WHERE id = " + id + " FOR UPDATE",
                () -> changeStatus(id, "IN_PROGRESS"));

        expectProblem(response, 409, "CONCURRENT_MODIFICATION", url);
        expect(changeStatus(id, "IN_PROGRESS"), 200);
    }

    private MockHttpServletResponse whileHolding(String lockSql, Supplier<MockHttpServletResponse> request)
            throws SQLException {
        try (Connection holder = dataSource.getConnection()) {
            holder.setAutoCommit(false);
            try (Statement statement = holder.createStatement()) {
                statement.execute(lockSql);
                return request.get();
            } finally {
                holder.rollback();
            }
        }
    }
}
