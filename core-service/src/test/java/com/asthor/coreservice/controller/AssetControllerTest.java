package com.asthor.coreservice.controller;

import com.asthor.coreservice.config.SecurityConfig;
import com.asthor.coreservice.domain.enums.AssetStatus;
import com.asthor.coreservice.domain.enums.AssetType;
import com.asthor.coreservice.dto.AssetDTO;
import com.asthor.coreservice.service.AssetService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(AssetController.class)
@Import(SecurityConfig.class)
class AssetControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JsonMapper jsonMapper;

    @MockitoBean
    private AssetService assetService;

    @Test
    void testCreateAssetReturns201Created() throws Exception {
        AssetDTO requestDto = AssetDTO.builder()
                .name("Database Server 01")
                .type(AssetType.DATABASE)
                .ipAddress("192.168.1.50")
                .status(AssetStatus.ACTIVE)
                .build();

        AssetDTO responseDto = AssetDTO.builder()
                .id(1L)
                .name("Database Server 01")
                .type(AssetType.DATABASE)
                .ipAddress("192.168.1.50")
                .status(AssetStatus.ACTIVE)
                .createdAt(Instant.parse("2026-12-27T15:00:00Z"))
                .build();

        when(assetService.createAsset(any(AssetDTO.class))).thenReturn(responseDto);

        mockMvc.perform(post("/api/v1/assets")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonMapper.writeValueAsString(requestDto)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.name").value("Database Server 01"))
                .andExpect(jsonPath("$.type").value("DATABASE"))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.createdAt").value("2026-12-27T15:00:00Z"));
    }

    @Test
    void testCreateAssetInvalidBodyReturns400BadRequest() throws Exception {
        AssetDTO invalidDto = AssetDTO.builder()
                .name("") // blank name
                .build();

        mockMvc.perform(post("/api/v1/assets")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonMapper.writeValueAsString(invalidDto)))
                .andExpect(status().isBadRequest());
    }
}
