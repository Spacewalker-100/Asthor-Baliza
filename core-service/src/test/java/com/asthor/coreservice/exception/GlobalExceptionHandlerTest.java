package com.asthor.coreservice.exception;

import com.asthor.coreservice.config.SecurityConfig;
import com.asthor.coreservice.controller.AssetController;
import com.asthor.coreservice.service.AssetService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(AssetController.class)
@Import(SecurityConfig.class)
@ExtendWith(OutputCaptureExtension.class)
class GlobalExceptionHandlerTest {

    private static final String ASSETS = "/api/v1/assets";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AssetService assetService;

    @Test
    void invalidFieldsReturnValidationErrorWithFields() throws Exception {
        expectProblem(mockMvc.perform(post(ASSETS).contentType(MediaType.APPLICATION_JSON).content("{}")),
                400, "Bad Request", "VALIDATION_ERROR", ASSETS)
                .andExpect(jsonPath("$.detail").value("Validation failed"))
                .andExpect(jsonPath("$.errors[*].field").value(containsInAnyOrder("name", "type", "status")));
    }

    @Test
    void unreadableJsonReturnsMalformedRequest() throws Exception {
        expectProblem(mockMvc.perform(post(ASSETS).contentType(MediaType.APPLICATION_JSON).content("{\"name\":")),
                400, "Bad Request", "MALFORMED_REQUEST", ASSETS)
                .andExpect(jsonPath("$.errors").doesNotExist());
    }

    @Test
    void unknownEnumInBodyReturnsMalformedRequestWithoutClassNames() throws Exception {
        expectProblem(mockMvc.perform(post(ASSETS).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"a\",\"type\":\"TOASTER\",\"status\":\"ACTIVE\"}")),
                400, "Bad Request", "MALFORMED_REQUEST", ASSETS)
                .andExpect(content().string(not(
                        containsString("com.asthor"))));
    }

    @Test
    void invalidPathParameterReturnsValidationError() throws Exception {
        expectProblem(mockMvc.perform(get(ASSETS + "/abc")),
                400, "Bad Request", "VALIDATION_ERROR", ASSETS + "/abc")
                .andExpect(jsonPath("$.errors[0].field").value("id"));
    }

    @Test
    void missingAssetReturnsAssetNotFound() throws Exception {
        when(assetService.getAssetById(99L)).thenThrow(new AssetNotFoundException(99L));

        expectProblem(mockMvc.perform(get(ASSETS + "/99")),
                404, "Not Found", "ASSET_NOT_FOUND", ASSETS + "/99");
    }

    @Test
    void unknownRouteReturnsResourceNotFound() throws Exception {
        expectProblem(mockMvc.perform(get("/api/v1/nope")),
                404, "Not Found", "RESOURCE_NOT_FOUND", "/api/v1/nope");
    }

    @Test
    void unsupportedMethodReturnsMethodNotAllowed() throws Exception {
        expectProblem(mockMvc.perform(delete(ASSETS)),
                405, "Method Not Allowed", "METHOD_NOT_ALLOWED", ASSETS)
                .andExpect(header().exists("Allow"));
    }

    @Test
    void unsupportedContentTypeReturnsUnsupportedMediaType() throws Exception {
        expectProblem(mockMvc.perform(post(ASSETS).contentType(MediaType.TEXT_PLAIN).content("a")),
                415, "Unsupported Media Type", "UNSUPPORTED_MEDIA_TYPE", ASSETS);
    }

    @Test
    void optimisticLockFailureReturnsConcurrentModification() throws Exception {
        when(assetService.getAssetById(any())).thenThrow(new OptimisticLockingFailureException("stale row"));

        expectProblem(mockMvc.perform(get(ASSETS + "/1")),
                409, "Conflict", "CONCURRENT_MODIFICATION", ASSETS + "/1");
    }

    @Test
    void unexpectedErrorHidesInternalsAndIsLogged(CapturedOutput output) throws Exception {
        when(assetService.getAssetById(1L))
                .thenThrow(new IllegalStateException("SELECT * FROM asthor.assets failed"));

        expectProblem(mockMvc.perform(get(ASSETS + "/1")),
                500, "Internal Server Error", "INTERNAL_ERROR", ASSETS + "/1")
                .andExpect(jsonPath("$.detail").value("Unexpected error"))
                .andExpect(content().string(not(
                        containsString("SELECT"))))
                .andExpect(content().string(not(
                        containsString("Exception"))));

        assertThat(output)
                .contains("Unhandled error on GET " + ASSETS + "/1")
                .contains("java.lang.IllegalStateException: SELECT * FROM asthor.assets failed");
    }

    private ResultActions expectProblem(ResultActions result, int httpStatus, String title, String code,
            String instance) throws Exception {
        return result
                .andExpect(status().is(httpStatus))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.type").value("about:blank"))
                .andExpect(jsonPath("$.status").value(httpStatus))
                .andExpect(jsonPath("$.title").value(title))
                .andExpect(jsonPath("$.detail").isNotEmpty())
                .andExpect(jsonPath("$.instance").value(instance))
                .andExpect(jsonPath("$.code").value(code));
    }
}
