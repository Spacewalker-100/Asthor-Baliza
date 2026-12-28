package com.asthor.coreservice.controller;

import com.asthor.coreservice.config.SecurityConfig;
import com.asthor.coreservice.domain.enums.IncidentSeverity;
import com.asthor.coreservice.domain.enums.IncidentStatus;
import com.asthor.coreservice.dto.IncidentRequest;
import com.asthor.coreservice.dto.IncidentResponse;
import com.asthor.coreservice.dto.PageResponse;
import com.asthor.coreservice.exception.AssetDecommissionedException;
import com.asthor.coreservice.exception.AssetNotFoundException;
import com.asthor.coreservice.exception.IncidentNotAssignableException;
import com.asthor.coreservice.exception.IncidentNotFoundException;
import com.asthor.coreservice.exception.InvalidStatusTransitionException;
import com.asthor.coreservice.service.IncidentService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.domain.Sort;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.time.Instant;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(IncidentController.class)
@Import(SecurityConfig.class)
class IncidentControllerTest {

    private static final String INCIDENTS = "/api/v1/incidents";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private IncidentService incidentService;

    @Test
    void createReturns201WithRelativeLocationAndIgnoresTheClientStatus() throws Exception {
        when(incidentService.createIncident(new IncidentRequest("High CPU", null, IncidentSeverity.HIGH, 1L)))
                .thenReturn(incident());

        mockMvc.perform(post(INCIDENTS).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"High CPU\",\"severity\":\"HIGH\",\"assetId\":1,\"status\":\"CLOSED\"}"))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", INCIDENTS + "/101"))
                .andExpect(jsonPath("$.id").value(101))
                .andExpect(jsonPath("$.status").value("OPEN"))
                .andExpect(jsonPath("$.assetId").value(1))
                .andExpect(jsonPath("$.slaDueDate").isEmpty())
                .andExpect(jsonPath("$.createdAt").value("2026-12-27T15:00:00Z"));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "{\"severity\":\"HIGH\"}           | title",
            "{\"title\":\" \",\"severity\":\"HIGH\"} | title",
            "{\"title\":\"High CPU\"}          | severity"
    })
    void createWithoutMandatoryFieldsReturns400WithTheField(String body, String field) throws Exception {
        expectInvalid(mockMvc.perform(post(INCIDENTS).contentType(MediaType.APPLICATION_JSON).content(body)), field);
    }

    @ParameterizedTest
    @CsvSource({"title, 256", "description, 5001"})
    void createWithTooLongTextReturns400(String field, int length) throws Exception {
        String title = field.equals("title") ? "a".repeat(length) : "High CPU";
        String description = field.equals("description") ? "a".repeat(length) : "";
        String body = "{\"title\":\"%s\",\"description\":\"%s\",\"severity\":\"LOW\"}".formatted(title, description);

        expectInvalid(mockMvc.perform(post(INCIDENTS).contentType(MediaType.APPLICATION_JSON).content(body)), field);
    }

    @Test
    void createForAnUnknownAssetReturns404() throws Exception {
        when(incidentService.createIncident(any())).thenThrow(new AssetNotFoundException(9L));

        expectCode(create(), 404, "ASSET_NOT_FOUND");
    }

    @Test
    void createForADecommissionedAssetReturns409() throws Exception {
        when(incidentService.createIncident(any())).thenThrow(new AssetDecommissionedException(1L));

        expectCode(create(), 409, "ASSET_DECOMMISSIONED")
                .andExpect(jsonPath("$.instance").value(INCIDENTS))
                .andExpect(jsonPath("$.type").value("about:blank"))
                .andExpect(jsonPath("$.title").value("Conflict"));
    }

    @Test
    void getReturnsTheIncidentOr404() throws Exception {
        when(incidentService.getIncident(101L)).thenReturn(incident());
        when(incidentService.getIncident(999L)).thenThrow(new IncidentNotFoundException(999L));

        mockMvc.perform(get(INCIDENTS + "/101"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("High CPU"));
        expectCode(mockMvc.perform(get(INCIDENTS + "/999")), 404, "INCIDENT_NOT_FOUND");
    }

    @Test
    void listUsesDefaultsAndReturnsTheOwnPageFormat() throws Exception {
        when(incidentService.listIncidents(null, null, null, null, 0, 20, Sort.Direction.DESC))
                .thenReturn(new PageResponse<>(List.of(incident()), 0, 20, 1, 1));

        mockMvc.perform(get(INCIDENTS))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(101))
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(20))
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.totalPages").value(1));
    }

    @Test
    void listPassesEveryFilterToTheService() throws Exception {
        mockMvc.perform(get(INCIDENTS + "?status=OPEN&severity=HIGH&assetId=1&assignee=ana&page=2&size=100"
                        + "&sort=createdAt,asc"))
                .andExpect(status().isOk());

        verify(incidentService).listIncidents(IncidentStatus.OPEN, IncidentSeverity.HIGH, 1L, "ana", 2, 100,
                Sort.Direction.ASC);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "size=101              | size",
            "size=0                | size",
            "size=abc              | size",
            "page=-1               | page",
            "page=2147483647       | page",
            "status=UNKNOWN        | status",
            "severity=UNKNOWN      | severity",
            "assetId=abc           | assetId",
            "sort=severity,desc    | sort",
            "sort=createdAt        | sort",
            "sort=createdAt,up     | sort"
    })
    void listWithInvalidParametersReturns400WithTheField(String query, String field) throws Exception {
        expectInvalid(mockMvc.perform(get(INCIDENTS + "?" + query)), field);
        verifyNoInteractions(incidentService);
    }

    @Test
    void assignReturnsTheUpdatedIncident() throws Exception {
        when(incidentService.assign(101L, "ana")).thenReturn(incident());

        putJson("/101/assignee", "{\"assignee\":\"ana\"}").andExpect(status().isOk());
    }

    @Test
    void assignWithoutOrWithTooLongAssigneeReturns400() throws Exception {
        expectInvalid(putJson("/101/assignee", "{}"), "assignee");
        expectInvalid(putJson("/101/assignee", "{\"assignee\":\" \"}"), "assignee");
        expectInvalid(putJson("/101/assignee", "{\"assignee\":\"" + "a".repeat(101) + "\"}"), "assignee");
        verifyNoInteractions(incidentService);
    }

    @Test
    void assignErrorsKeepTheirCodes() throws Exception {
        when(incidentService.assign(101L, "ana"))
                .thenThrow(new IncidentNotAssignableException(101L, IncidentStatus.CLOSED));
        when(incidentService.assign(999L, "ana")).thenThrow(new IncidentNotFoundException(999L));

        expectCode(putJson("/101/assignee", "{\"assignee\":\"ana\"}"), 409, "INCIDENT_NOT_ASSIGNABLE");
        expectCode(putJson("/999/assignee", "{\"assignee\":\"ana\"}"), 404, "INCIDENT_NOT_FOUND");
    }

    @Test
    void changeStatusReturnsTheUpdatedIncident() throws Exception {
        when(incidentService.changeStatus(101L, IncidentStatus.IN_PROGRESS)).thenReturn(incident());

        putJson("/101/status", "{\"status\":\"IN_PROGRESS\"}").andExpect(status().isOk());
    }

    @Test
    void changeStatusErrorsKeepTheirCodes() throws Exception {
        when(incidentService.changeStatus(101L, IncidentStatus.CLOSED))
                .thenThrow(new InvalidStatusTransitionException(IncidentStatus.OPEN, IncidentStatus.CLOSED));
        when(incidentService.changeStatus(999L, IncidentStatus.CLOSED))
                .thenThrow(new IncidentNotFoundException(999L));
        when(incidentService.changeStatus(102L, IncidentStatus.CLOSED))
                .thenThrow(new OptimisticLockingFailureException("stale"));
        String body = "{\"status\":\"CLOSED\"}";

        expectCode(putJson("/101/status", body), 409, "INVALID_STATUS_TRANSITION");
        expectCode(putJson("/999/status", body), 404, "INCIDENT_NOT_FOUND");
        expectCode(putJson("/102/status", body), 409, "CONCURRENT_MODIFICATION");
    }

    @Test
    void changeStatusWithInvalidBodyReturns400() throws Exception {
        expectInvalid(putJson("/101/status", "{}"), "status");
        expectCode(putJson("/101/status", "{\"status\":\"DONE\"}"), 400, "MALFORMED_REQUEST");
        expectCode(putJson("/101/status", "{\"status\":1}"), 400, "MALFORMED_REQUEST");
        verifyNoInteractions(incidentService);
    }

    private ResultActions create() throws Exception {
        return mockMvc.perform(post(INCIDENTS).contentType(MediaType.APPLICATION_JSON)
                .content("{\"title\":\"High CPU\",\"severity\":\"HIGH\",\"assetId\":1}"));
    }

    private ResultActions putJson(String path, String body) throws Exception {
        return mockMvc.perform(put(INCIDENTS + path).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private static ResultActions expectCode(ResultActions result, int httpStatus, String code) throws Exception {
        return result
                .andExpect(status().is(httpStatus))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value(code));
    }

    private static void expectInvalid(ResultActions result, String field) throws Exception {
        expectCode(result, 400, "VALIDATION_ERROR").andExpect(jsonPath("$.errors[0].field").value(field));
    }

    private static IncidentResponse incident() {
        Instant createdAt = Instant.parse("2026-12-27T15:00:00Z");
        return new IncidentResponse(101L, "High CPU", null, IncidentSeverity.HIGH, IncidentStatus.OPEN, null, 1L,
                createdAt, createdAt, null, null, null);
    }
}
