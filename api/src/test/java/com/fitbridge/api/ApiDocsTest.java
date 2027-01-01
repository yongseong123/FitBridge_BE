package com.fitbridge.api;

import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

/** 로컬에서 켠 API 문서. 화면 저장소가 이 문서로 호출 코드를 만든다. */
@IntegrationTest
@TestPropertySource(properties = "API_DOCS_ENABLED=true")
class ApiDocsTest {

    @Autowired
    MockMvc mvc;

    @ParameterizedTest
    @ValueSource(strings = {"/v3/api-docs", "/swagger-ui/index.html"})
    @DisplayName("켜면 로그인하지 않아도 열린다")
    void opensWhenEnabled(String path) throws Exception {
        mvc.perform(get(path)).andExpect(status().isOk());
    }

    @Test
    @DisplayName("API 문서에서 모든 응답 필드가 필수이고, 비어 있을 수 있는 값은 null을 허용한다")
    void documentsNullableFields() throws Exception {
        mvc.perform(get("/v3/api-docs"))
                .andExpect(jsonPath("$.paths['/api/v1/imports/preview'].post.operationId").value("previewImport"))
                .andExpect(jsonPath("$.components.schemas.SetItem.required.length()").value(8))
                .andExpect(jsonPath("$.components.schemas.SetItem.properties.reps.type")
                        .value(containsInAnyOrder("integer", "null")))
                .andExpect(jsonPath("$.components.schemas.SetItem.properties.weight.anyOf.length()").value(2))
                .andExpect(jsonPath("$.components.securitySchemes.bearer.scheme").value("bearer"))
                .andExpect(jsonPath("$.paths['/api/v1/workouts/export'].get.responses.200.content['text/csv;charset=UTF-8'].schema.format").doesNotExist())
                .andExpect(jsonPath("$.paths['/api/v1/workouts/export'].get.responses.200.content['text/csv;charset=UTF-8'].schema.type").value("string"))
                .andExpect(jsonPath("$.paths['/api/v1/auth/logout'].post.responses.204").exists())
                .andExpect(jsonPath("$.paths['/api/v1/me'].delete.responses.200").doesNotExist())
                .andExpect(jsonPath("$.components.schemas.LoginUser").doesNotExist())
                .andExpect(jsonPath("$.components.schemas.ParsedDocument.properties.lines").exists());
    }
}
