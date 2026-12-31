package com.fitbridge.api;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.net.URI;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

/** 배포한 서버처럼 {@code PROXY_SECRET}을 넣은 서버. 넣지 않은 로컬 서버는 다른 테스트가 모두 확인한다. */
@IntegrationTest
@TestPropertySource(properties = "PROXY_SECRET=" + DirectRequestTest.SECRET)
class DirectRequestTest {

    static final String SECRET = "test-only-proxy-secret";

    private static final String PREVIEW = """
            {"referenceDate": "2026-12-31",
             "documents": [{"documentId": "m", "content": "2026-12-29\\n벤치프레스 60kg 10회 3세트"}],
             "answers": []}
            """;

    @Autowired
    MockMvc mvc;

    /** 주소를 다르게 적어도 거절을 피할 수 없어야 한다. */
    @ParameterizedTest
    @ValueSource(strings = {"/api/v1/imports/preview", "/%61pi/v1/imports/preview", "/api/v1/auth/refresh",
            "/actuator/health/", "/actuator/health;a=b", "/unknown"})
    @DisplayName("화면 서버를 거치지 않은 요청은 다른 오류와 같은 형식의 403으로 거절한다")
    void rejectsDirectRequest(String path) throws Exception {
        mvc.perform(post(URI.create(path)))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("DIRECT_REQUEST"))
                .andExpect(jsonPath("$.title").isNotEmpty());
    }

    @Test
    @DisplayName("비밀값이 틀리면 접속자 헤더를 꾸며도 거절한다")
    void rejectsWrongSecret() throws Exception {
        mvc.perform(post("/api/v1/imports/preview").contentType(MediaType.APPLICATION_JSON).content(PREVIEW)
                        .header("X-Proxy-Secret", "wrong")
                        .header("X-Vercel-Forwarded-For", "203.0.113.7"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("DIRECT_REQUEST"));
    }

    @Test
    @DisplayName("화면 서버를 거친 요청은 그대로 처리한다")
    void acceptsRequestFromWebServer() throws Exception {
        mvc.perform(post("/api/v1/imports/preview").contentType(MediaType.APPLICATION_JSON).content(PREVIEW)
                        .header("X-Proxy-Secret", SECRET))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("배포 서비스가 확인하는 상태 확인 주소는 바로 불러도 응답한다")
    void answersHealthCheck() throws Exception {
        mvc.perform(get("/actuator/health")).andExpect(status().isOk());
    }
}
