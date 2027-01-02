package com.fitbridge.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

import javax.crypto.spec.SecretKeySpec;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
import tools.jackson.databind.JsonNode;

/** 로그인 확인과 사용자 사이의 분리. */
@IntegrationTest
class SecurityTest extends ApiTest {

    private static final String UNKNOWN_API = "/api/v1/unknown";
    private static final Set<String> WITHOUT_LOGIN =
            Set.of("POST /api/v1/imports/preview", "POST /api/v1/auth/refresh", "POST /api/v1/auth/logout");

    @Autowired
    @Qualifier("requestMappingHandlerMapping")
    RequestMappingHandlerMapping mappings;

    @Test
    @DisplayName("상태 확인은 로그인하지 않아도 열린다")
    void healthIsPublic() throws Exception {
        mvc.perform(get("/actuator/health")).andExpect(status().isOk());
    }

    @ParameterizedTest
    @ValueSource(strings = {"/actuator/prometheus", "/actuator/metrics", "/actuator/env"})
    @DisplayName("서버의 지표와 설정은 로그인해도 볼 수 없다")
    void metricsAreClosed(String path) throws Exception {
        call(newUser(), get(path)).andExpect(status().isNotFound());
    }

    @ParameterizedTest
    @ValueSource(strings = {"/v3/api-docs", "/v3/api-docs.yaml", "/v3/api-docs/swagger-config", "/swagger-ui.html", "/swagger-ui/index.html"})
    @DisplayName("API 문서는 따로 켜지 않으면 로그인해도 볼 수 없다")
    void apiDocsAreClosed(String path) throws Exception {
        call(newUser(), get(path)).andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("토큰이 없으면 화면을 이동시키지 않고 정해진 형식의 401로 응답한다")
    void withoutToken() throws Exception {
        expectUnauthenticated(mvc.perform(get(UNKNOWN_API)));
    }

    @Test
    @DisplayName("올바른 토큰이면 인증을 통과한다. 없는 주소라서 404가 된다")
    void withValidToken() throws Exception {
        call(newUser(), get(UNKNOWN_API)).andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("만료된 토큰이면 401이다")
    void withExpiredToken() throws Exception {
        expectUnauthenticated(withToken(token(newUser(), Instant.now().minusSeconds(3600))));
    }

    @Test
    @DisplayName("다른 키로 서명한 토큰이면 401이다")
    void withForgedToken() throws Exception {
        byte[] otherKey = "other-secret-other-secret-other-secret".getBytes(StandardCharsets.UTF_8);
        JwtEncoder other = NimbusJwtEncoder.withSecretKey(new SecretKeySpec(otherKey, "HmacSHA256")).build();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .subject(String.valueOf(newUser())).expiresAt(Instant.now().plusSeconds(900)).build();

        expectUnauthenticated(withToken(other.encode(JwtEncoderParameters.from(claims)).getTokenValue()));
    }

    @Test
    @DisplayName("없는 사용자의 토큰이면 서명이 맞아도 401이다")
    void withUnknownUser() throws Exception {
        expectUnauthenticated(withToken(token(Long.MAX_VALUE, Instant.now())));
        expectUnauthenticated(withToken(token("not-a-number", Instant.now())));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/actuator/env", "/actuator/metrics"})
    @DisplayName("상태 확인을 뺀 운영 정보는 로그인해도 볼 수 없다")
    void actuatorIsClosed(String path) throws Exception {
        call(newUser(), get(path)).andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("미리보기와 갱신, 로그아웃을 뺀 모든 API는 로그인해야 쓸 수 있다")
    void everyApiNeedsLogin() throws Exception {
        Set<String> checked = new TreeSet<>();
        for (var mapping : mappings.getHandlerMethods().keySet()) {
            for (String path : mapping.getPatternValues()) {
                for (var method : mapping.getMethodsCondition().getMethods()) {
                    String api = method + " " + path;
                    if (!path.startsWith("/api/") || WITHOUT_LOGIN.contains(api)) {
                        continue;
                    }
                    checked.add(api);
                    expectUnauthenticated(mvc.perform(
                            request(HttpMethod.valueOf(method.name()), path.replace("{id}", "1"))));
                }
            }
        }
        assertThat(checked).hasSize(17);
    }

    @Test
    @DisplayName("TC-22 다른 사용자의 기록, 규칙, 가져오기는 404이고 데이터가 바뀌지 않는다")
    void hidesOtherUsersData() throws Exception {
        long owner = newUser();
        long other = newUser();
        JsonNode saved = save(owner, BASELINE_ANSWERS, BASELINE);
        long importId = saved.get("importId").asLong();
        long sessionId = saved.get("changes").get(0).get("sessionId").asLong();
        long ruleId = read(send(owner, post("/api/v1/rules"), Map.of(
                "ruleType", "EXERCISE_ALIAS", "scopeKey", "벤치", "choice", "벤치프레스"))).get("id").asLong();
        JsonNode before = workouts(owner);

        expectNotFound(call(other, get("/api/v1/imports/" + importId)));
        expectNotFound(call(other, delete("/api/v1/imports/" + importId)));
        expectNotFound(call(other, delete("/api/v1/rules/" + ruleId)));
        expectNotFound(send(other, put("/api/v1/rules/" + ruleId), Map.of("choice", "풀업", "version", 0)));
        expectNotFound(commit(other, Map.of(), List.of(update("memo-1:1", sessionId, 0)),
                "2026-12-21\n벤치프레스 100kg 1회"));

        Map<String, Object> edit = Map.of("expectedVersion", 0, "exercises", List.of(Map.of("position", 1, "sets", List.of(
                Map.of("outcome", "SUCCESS", "reps", 1, "warmup", false)))));
        String query = "?expectedVersion=0&requestId=" + UUID.randomUUID();
        expectNotFound(send(other, put("/api/v1/workouts/" + sessionId + query), edit));
        expectNotFound(send(other, post("/api/v1/workouts/" + sessionId + "/preview"), edit));
        expectNotFound(call(other, delete("/api/v1/workouts/" + sessionId + query)));

        assertThat(workouts(other)).isEmpty();
        assertThat(read(call(other, get("/api/v1/imports"))).get("imports")).isEmpty();
        assertThat(read(call(other, get("/api/v1/rules"))).get("rules")).isEmpty();
        assertThat(read(call(other, get("/api/v1/reports/weekly?start=2026-12-21"))).get("days")).isEmpty();
        assertThat(call(other, get("/api/v1/workouts/export?from=2026-12-01&to=2026-12-31"))
                .andReturn().getResponse().getContentAsString()).doesNotContain("벤치프레스");
        assertThat(preview(other, BASELINE_ANSWERS, BASELINE).get("changes"))
                .allMatch(change -> change.get("status").asString().equals("NEW"));
        assertThat(workouts(owner)).isEqualTo(before);
        assertThat(read(call(owner, get("/api/v1/rules"))).get("rules")).hasSize(1);
    }

    private ResultActions withToken(String token) throws Exception {
        return mvc.perform(get("/api/v1/me").header("Authorization", "Bearer " + token));
    }

    private static void expectUnauthenticated(ResultActions result) throws Exception {
        result.andExpect(status().isUnauthorized())
                .andExpect(header().string("WWW-Authenticate", "Bearer"))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    private static void expectNotFound(ResultActions result) throws Exception {
        result.andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }
}
