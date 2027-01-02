package com.fitbridge.api.common;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.util.Map;

import com.fitbridge.api.ApiTest;
import com.fitbridge.api.IntegrationTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.servlet.HandlerExceptionResolver;

@IntegrationTest
@ExtendWith(OutputCaptureExtension.class)
class RequestLogTest extends ApiTest {

    @Autowired
    @Qualifier("handlerExceptionResolver")
    private HandlerExceptionResolver resolver;

    @Test
    @DisplayName("요청 번호를 응답과 로그에 함께 남기고, 메모 원문은 남기지 않는다")
    void logsRequestWithId(CapturedOutput output) throws Exception {
        MockHttpServletResponse response = mvc.perform(post("/api/v1/imports/preview")
                .header("X-Request-Id", "forged").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(memoRequest(Map.of(), "2026-12-21\n비밀운동 40kg 10회")))).andReturn().getResponse();

        String id = response.getHeader("X-Request-Id");
        assertThat(id).hasSize(8);
        assertThat(output.getOut().lines().filter(line -> line.contains(id)))
                .singleElement().asString().contains("POST /api/v1/imports/preview 200");
        assertThat(output.getOut()).doesNotContain("비밀운동", "forged");
    }

    @Test
    @DisplayName("로그인을 확인하다 DB가 끊겨도 정해진 오류 형식으로 응답하고, 예외 메시지는 남기지 않는다")
    void answersErrorsBeforeController(CapturedOutput output) throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();

        new RequestLogFilter(resolver).doFilter(new MockHttpServletRequest("GET", "/api/v1/me"), response, (request, ignored) -> {
            throw new DataAccessResourceFailureException("select secret-sql");
        });

        assertThat(response.getStatus()).isEqualTo(503);
        assertThat(response.getContentAsString()).contains("TEMPORARILY_UNAVAILABLE");
        assertThat(output.getOut()).contains("GET - 503").doesNotContain("secret-sql");
    }

    @Test
    @DisplayName("실제 주소와 물음표 뒤의 값은 남기지 않는다")
    void hidesQuery(CapturedOutput output) throws Exception {
        mvc.perform(get("/api/v1/auth/callback/secretpath?code=secretcode"));
        call(newUser(), get("/api/v1/workouts?from=2026-12-01&to=2026-12-31"));

        assertThat(output.getOut()).contains("GET /api/v1/workouts 200").doesNotContain("secretpath", "secretcode", "2026-12-31&");
    }
}
