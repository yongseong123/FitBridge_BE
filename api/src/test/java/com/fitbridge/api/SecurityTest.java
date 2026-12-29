package com.fitbridge.api;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.time.Instant;

import javax.crypto.spec.SecretKeySpec;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.web.servlet.MockMvc;

@IntegrationTest
class SecurityTest {

    private static final String UNKNOWN_API = "/api/v1/unknown";

    @Autowired
    MockMvc mvc;

    @Autowired
    JwtEncoder jwtEncoder;

    @ParameterizedTest
    @ValueSource(strings = {"/actuator/health", "/v3/api-docs", "/swagger-ui/index.html"})
    @DisplayName("상태 확인과 API 문서는 로그인하지 않아도 열린다")
    void publicPaths(String path) throws Exception {
        mvc.perform(get(path)).andExpect(status().isOk());
    }

    @Test
    @DisplayName("토큰이 없으면 401이다")
    void withoutToken() throws Exception {
        mvc.perform(get(UNKNOWN_API)).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("올바른 토큰이면 인증을 통과한다. 없는 주소라서 404가 된다")
    void withValidToken() throws Exception {
        String token = token(jwtEncoder, Instant.now());

        mvc.perform(get(UNKNOWN_API).header("Authorization", "Bearer " + token)).andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("만료된 토큰이면 401이다")
    void withExpiredToken() throws Exception {
        String token = token(jwtEncoder, Instant.now().minusSeconds(3600));

        mvc.perform(get(UNKNOWN_API).header("Authorization", "Bearer " + token)).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("다른 키로 서명한 토큰이면 401이다")
    void withForgedToken() throws Exception {
        byte[] otherKey = "other-secret-other-secret-other-secret".getBytes(StandardCharsets.UTF_8);
        JwtEncoder otherEncoder = NimbusJwtEncoder.withSecretKey(new SecretKeySpec(otherKey, "HmacSHA256")).build();
        String token = token(otherEncoder, Instant.now());

        mvc.perform(get(UNKNOWN_API).header("Authorization", "Bearer " + token)).andExpect(status().isUnauthorized());
    }

    @ParameterizedTest
    @ValueSource(strings = {"/actuator/env", "/actuator/metrics"})
    @DisplayName("상태 확인을 뺀 운영 정보는 로그인해도 볼 수 없다")
    void actuatorIsClosed(String path) throws Exception {
        String token = token(jwtEncoder, Instant.now());

        mvc.perform(get(path).header("Authorization", "Bearer " + token)).andExpect(status().isNotFound());
    }

    private static String token(JwtEncoder encoder, Instant issuedAt) {
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .subject("1")
                .issuedAt(issuedAt)
                .expiresAt(issuedAt.plusSeconds(900))
                .build();
        return encoder.encode(JwtEncoderParameters.from(claims)).getTokenValue();
    }
}
