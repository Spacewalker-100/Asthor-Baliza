package com.asthor.coreservice.controller;

import com.asthor.coreservice.config.SecurityConfig;
import com.asthor.coreservice.domain.enums.AssetStatus;
import com.asthor.coreservice.domain.enums.AssetType;
import com.asthor.coreservice.dto.AssetRequest;
import com.asthor.coreservice.dto.AssetResponse;
import com.asthor.coreservice.dto.PageResponse;
import com.asthor.coreservice.exception.AssetDecommissionedException;
import com.asthor.coreservice.exception.AssetHasActiveIncidentsException;
import com.asthor.coreservice.exception.AssetNotFoundException;
import com.asthor.coreservice.service.AssetService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;
import java.util.Collections;
import java.util.List;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(AssetController.class)
@Import(SecurityConfig.class)
class AssetControllerTest {

    private static final String ASSETS = "/api/v1/assets";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JsonMapper jsonMapper;

    @MockitoBean
    private AssetService assetService;

    @Test
    void testCreateAssetReturns201Created() throws Exception {
        AssetRequest request = request("Database Server 01", AssetStatus.ACTIVE);
        when(assetService.createAsset(request)).thenReturn(response(AssetStatus.ACTIVE));

        mockMvc.perform(json(post(ASSETS), request))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.name").value("Database Server 01"))
                .andExpect(jsonPath("$.type").value("DATABASE"))
                .andExpect(jsonPath("$.ipAddress").value("192.168.1.50"))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.createdAt").value("2026-12-27T15:00:00Z"))
                .andExpect(jsonPath("$.updatedAt").value("2026-12-28T09:30:00Z"));
    }

    @Test
    void testCreateAssetInvalidBodyReturns400BadRequest() throws Exception {
        mockMvc.perform(json(post(ASSETS), request("", null)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void listReturnsThePageEnvelopeWithDefaults() throws Exception {
        List<AssetResponse> content = Collections.nCopies(20, response(AssetStatus.ACTIVE));
        when(assetService.getAssets(0, 20)).thenReturn(new PageResponse<>(content, 0, 20, 25, 2));

        mockMvc.perform(get(ASSETS))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(20))
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(20))
                .andExpect(jsonPath("$.totalElements").value(25))
                .andExpect(jsonPath("$.totalPages").value(2));
    }

    @Test
    void listAcceptsTheMaximumPageSize() throws Exception {
        mockMvc.perform(get(ASSETS + "?page=2&size=100"))
                .andExpect(status().isOk());

        verify(assetService).getAssets(2, 100);
    }

    @ParameterizedTest
    @CsvSource({"size=101, size", "size=0, size", "page=-1, page", "page=2147483647, page", "size=abc, size"})
    void listRejectsInvalidPaging(String query, String field) throws Exception {
        mockMvc.perform(get(ASSETS + "?" + query))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.instance").value(ASSETS))
                .andExpect(jsonPath("$.errors[0].field").value(field))
                .andExpect(jsonPath("$.errors[0].message").isNotEmpty());

        verifyNoInteractions(assetService);
    }

    @Test
    void getMissingAssetReturns404() throws Exception {
        when(assetService.getAssetById(999L)).thenThrow(new AssetNotFoundException(999L));

        mockMvc.perform(get(ASSETS + "/999"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ASSET_NOT_FOUND"));
    }

    @Test
    void updateReturns200WithTheNewData() throws Exception {
        AssetRequest request = request("Database Server 01", AssetStatus.ACTIVE);
        when(assetService.updateAsset(1L, request)).thenReturn(response(AssetStatus.ACTIVE));

        mockMvc.perform(json(put(ASSETS + "/1"), request))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Database Server 01"))
                .andExpect(jsonPath("$.updatedAt").value("2026-12-28T09:30:00Z"));
    }

    @ParameterizedTest
    @CsvSource({"0", "256"})
    void createAndUpdateRejectAnEmptyOrTooLongName(int length) throws Exception {
        AssetRequest request = request("a".repeat(length), AssetStatus.ACTIVE);

        for (MockHttpServletRequestBuilder builder : List.of(post(ASSETS), put(ASSETS + "/1"))) {
            mockMvc.perform(json(builder, request))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                    .andExpect(jsonPath("$.errors.length()").value(1))
                    .andExpect(jsonPath("$.errors[0].field").value("name"));
        }
        verifyNoInteractions(assetService);
    }

    @Test
    void createAcceptsTheLongestNameAndIpAddress() throws Exception {
        AssetRequest request = new AssetRequest("a".repeat(255), AssetType.SERVER, "b".repeat(255),
                AssetStatus.ACTIVE);

        mockMvc.perform(json(post(ASSETS), request))
                .andExpect(status().isCreated());

        verify(assetService).createAsset(request);
    }

    @Test
    void createRejectsATooLongIpAddress() throws Exception {
        AssetRequest request = new AssetRequest("a", AssetType.SERVER, "b".repeat(256), AssetStatus.ACTIVE);

        mockMvc.perform(json(post(ASSETS), request))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("ipAddress"));
    }

    @Test
    void createAndUpdateRejectTheDecommissionedStatus() throws Exception {
        AssetRequest request = request("a", AssetStatus.DECOMMISSIONED);

        for (MockHttpServletRequestBuilder builder : List.of(post(ASSETS), put(ASSETS + "/1"))) {
            mockMvc.perform(json(builder, request))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                    .andExpect(jsonPath("$.errors[0].field").value("status"));
        }
        verifyNoInteractions(assetService);
    }

    @Test
    void updateOfADecommissionedAssetReturns409() throws Exception {
        AssetRequest request = request("a", AssetStatus.ACTIVE);
        when(assetService.updateAsset(1L, request)).thenThrow(new AssetDecommissionedException(1L));

        mockMvc.perform(json(put(ASSETS + "/1"), request))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ASSET_DECOMMISSIONED"));
    }

    @Test
    void updateOfAMissingAssetReturns404() throws Exception {
        AssetRequest request = request("a", AssetStatus.ACTIVE);
        when(assetService.updateAsset(999L, request)).thenThrow(new AssetNotFoundException(999L));

        mockMvc.perform(json(put(ASSETS + "/999"), request))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ASSET_NOT_FOUND"));
    }

    @Test
    void decommissionReturns200() throws Exception {
        when(assetService.decommissionAsset(1L)).thenReturn(response(AssetStatus.DECOMMISSIONED));

        mockMvc.perform(post(ASSETS + "/1/decommission"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DECOMMISSIONED"));
    }

    @Test
    void decommissionOfAMissingAssetReturns404() throws Exception {
        when(assetService.decommissionAsset(999L)).thenThrow(new AssetNotFoundException(999L));

        mockMvc.perform(post(ASSETS + "/999/decommission"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ASSET_NOT_FOUND"));
    }

    @Test
    void repeatedDecommissionReturns409() throws Exception {
        when(assetService.decommissionAsset(1L)).thenThrow(new AssetDecommissionedException(1L));

        mockMvc.perform(post(ASSETS + "/1/decommission"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ASSET_DECOMMISSIONED"));
    }

    @Test
    void decommissionWithActiveIncidentsReturns409() throws Exception {
        when(assetService.decommissionAsset(1L)).thenThrow(new AssetHasActiveIncidentsException(1L));

        mockMvc.perform(post(ASSETS + "/1/decommission"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ASSET_HAS_ACTIVE_INCIDENTS"));
    }

    private MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder builder, AssetRequest body) {
        return builder.contentType(MediaType.APPLICATION_JSON).content(jsonMapper.writeValueAsString(body));
    }

    private static AssetRequest request(String name, AssetStatus status) {
        return new AssetRequest(name, AssetType.DATABASE, "192.168.1.50", status);
    }

    private static AssetResponse response(AssetStatus status) {
        return new AssetResponse(1L, "Database Server 01", AssetType.DATABASE, "192.168.1.50", status,
                Instant.parse("2026-12-27T15:00:00Z"), Instant.parse("2026-12-28T09:30:00Z"));
    }
}
