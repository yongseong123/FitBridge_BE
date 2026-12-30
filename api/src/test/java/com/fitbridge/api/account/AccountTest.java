package com.fitbridge.api.account;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Map;

import jakarta.servlet.http.Cookie;

import com.fitbridge.api.ApiTest;
import com.fitbridge.api.IntegrationTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseCookie;

/** 로그인 유지, 로그아웃, 계정 삭제. */
@IntegrationTest
class AccountTest extends ApiTest {

    private static final String REFRESH = "/api/v1/auth/refresh";

    @Autowired
    RefreshTokens refreshTokens;

    @Autowired
    Users users;

    @Test
    @DisplayName("갱신 토큰으로 접근 토큰을 여러 번 받을 수 있고, 받은 토큰으로 내 정보를 본다")
    void refreshes() throws Exception {
        Cookie cookie = login(newUser());

        mvc.perform(post(REFRESH).cookie(cookie)).andExpect(status().isOk());
        String token = read(mvc.perform(post(REFRESH).cookie(cookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.expiresInSeconds").value(900))).get("accessToken").asString();

        mvc.perform(get("/api/v1/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.displayName").value("사용자"));
    }

    @Test
    @DisplayName("쿠키가 없거나, 모르는 토큰이거나, 만료됐으면 401이다")
    void rejectsInvalidRefreshToken() throws Exception {
        long userId = newUser();
        Cookie cookie = login(userId);
        jdbc.sql("update refresh_tokens set expires_at = utc_timestamp(6) - interval 1 second").update();

        mvc.perform(post(REFRESH)).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
        mvc.perform(post(REFRESH).cookie(new Cookie("refresh_token", "unknown"))).andExpect(status().isUnauthorized());
        mvc.perform(post(REFRESH).cookie(cookie)).andExpect(status().isUnauthorized());

        login(userId);
        assertThat(count("refresh_tokens")).as("만료된 토큰은 다시 로그인할 때 지운다").isEqualTo(1);
    }

    @Test
    @DisplayName("갱신 토큰은 원문 대신 해시로, 30일 동안 저장한다")
    void storesHashOnly() {
        Cookie cookie = login(newUser());

        assertThat(jdbc.sql("select token_hash from refresh_tokens").query(String.class).single())
                .hasSize(64).isNotEqualTo(cookie.getValue());
        assertThat(jdbc.sql("select timestampdiff(minute, utc_timestamp(6), expires_at) from refresh_tokens")
                .query(Integer.class).single()).isBetween(30 * 24 * 60 - 1, 30 * 24 * 60);
    }

    @Test
    @DisplayName("쿠키는 화면의 코드가 읽을 수 없고 로그인 주소에만 보낸다")
    void protectsCookie() {
        ResponseCookie cookie = refreshTokens.issue(newUser());

        assertThat(cookie.isHttpOnly()).isTrue();
        assertThat(cookie.isSecure()).isTrue();
        assertThat(cookie.getSameSite()).isEqualTo("Lax");
        assertThat(cookie.getPath()).isEqualTo("/api/v1/auth");
    }

    @Test
    @DisplayName("로그아웃하면 그 기기만 갱신할 수 없고, 다시 로그아웃해도 204다")
    void logsOut() throws Exception {
        long userId = newUser();
        Cookie phone = login(userId);
        Cookie laptop = login(userId);

        for (int i = 0; i < 2; i++) {
            mvc.perform(post("/api/v1/auth/logout").cookie(phone))
                    .andExpect(status().isNoContent()).andExpect(cookie().maxAge("refresh_token", 0));
        }
        mvc.perform(post("/api/v1/auth/logout")).andExpect(status().isNoContent());

        mvc.perform(post(REFRESH).cookie(phone)).andExpect(status().isUnauthorized());
        mvc.perform(post(REFRESH).cookie(laptop)).andExpect(status().isOk());
    }

    @Test
    @DisplayName("계정을 지우면 모든 데이터가 사라지고, 남은 토큰으로 아무것도 할 수 없다")
    void deletesAccount() throws Exception {
        long userId = newUser();
        long other = newUser();
        Cookie cookie = login(userId);
        save(userId, BASELINE_ANSWERS, BASELINE);
        save(other, BASELINE_ANSWERS, BASELINE);
        send(userId, post("/api/v1/rules"), Map.of(
                "ruleType", "EXERCISE_ALIAS", "scopeKey", "벤치", "choice", "벤치프레스"));

        call(userId, delete("/api/v1/me")).andExpect(status().isNoContent())
                .andExpect(cookie().maxAge("refresh_token", 0));

        call(userId, get("/api/v1/me")).andExpect(status().isUnauthorized());
        commit(userId, BASELINE_ANSWERS, List.of(create("memo-1:1", List.of())), BASELINE)
                .andExpect(status().isUnauthorized());
        mvc.perform(post(REFRESH).cookie(cookie)).andExpect(status().isUnauthorized());
        assertThat(count("users")).isEqualTo(1);
        assertThat(count("refresh_tokens") + count("user_rules")).isZero();
        assertThat(count("import_batches")).isEqualTo(1);
        assertThat(workouts(other)).hasSize(2);
    }

    @Test
    @DisplayName("다시 로그인하면 같은 사용자이고 표시 이름만 바뀐다. 긴 이름은 100자로 줄인다")
    void savesUserOnce() {
        long first = users.save("google-1", "이름");
        long second = users.save("google-1", "😀".repeat(101));

        assertThat(second).isEqualTo(first);
        assertThat(users.displayName(first)).hasValue("😀".repeat(100));
        assertThat(users.save("google-2", null)).isNotEqualTo(first);
    }

    private Cookie login(long userId) {
        return new Cookie("refresh_token", refreshTokens.issue(userId).getValue());
    }
}
