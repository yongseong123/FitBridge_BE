package com.fitbridge.api;

import static org.assertj.core.api.Assertions.assertThat;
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
import org.springframework.test.web.servlet.ResultActions;

/** 1분에 한 번만 받도록 줄인 서버. 세는 방법은 {@code RateLimitFilterTest}에서 확인한다. */
@IntegrationTest
@TestPropertySource(properties = "RATE_LIMIT_PER_MINUTE=1")
class RateLimitTest {

    @Autowired
    MockMvc mvc;

    /** 주소를 다르게 적어도 제한을 피할 수 없어야 한다. */
    @ParameterizedTest
    @ValueSource(strings = {"/api/v1/imports/preview", "/%61pi/v1/imports/preview", "/api/v1/auth/refresh", "/unknown"})
    @DisplayName("제한을 넘으면 로그인 확인보다 먼저 다른 오류와 같은 형식의 429로 응답한다")
    void rejectsTooManyRequests(String path) throws Exception {
        ResultActions rejected = rejected(path);

        rejected.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(429))
                .andExpect(jsonPath("$.code").value("TOO_MANY_REQUESTS"))
                .andExpect(jsonPath("$.title").isNotEmpty());
        assertThat(rejected.andReturn().getResponse().getHeader("Retry-After"))
                .satisfies(seconds -> assertThat(Integer.parseInt(seconds)).isBetween(1, 60));
    }

    @Test
    @DisplayName("상태 확인은 제한하지 않는다")
    void doesNotLimitHealth() throws Exception {
        for (int i = 0; i < 3; i++) {
            mvc.perform(get("/actuator/health")).andExpect(status().isOk());
        }
    }

    /** 세는 도중에 분이 한 번 바뀌어도 세 번 가운데 하나는 거절된다. */
    private ResultActions rejected(String path) throws Exception {
        for (int i = 0; i < 3; i++) {
            ResultActions result = mvc.perform(post(URI.create(path)));
            if (result.andReturn().getResponse().getStatus() == 429) {
                return result;
            }
        }
        throw new AssertionError("거절된 요청이 없습니다.");
    }
}
