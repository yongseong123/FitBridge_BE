package com.fitbridge.api.account;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;

import com.fitbridge.api.ApiTest;
import com.fitbridge.api.IntegrationTest;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.web.util.UriComponentsBuilder;

/** 가짜 Google 서버로 로그인 전체 흐름을 확인한다. 실제 Google 설정은 사람이 확인한다. */
@IntegrationTest
@ActiveProfiles("google")
@ExtendWith(OutputCaptureExtension.class)
class GoogleLoginTest extends ApiTest {

    private static final String ACCESS_TOKEN = "google-access-token";
    private static final RSAKey KEY;
    private static final HttpServer GOOGLE;

    private static volatile String nonce;

    static {
        try {
            KEY = new RSAKeyGenerator(2048).keyID("test").generate();
            GOOGLE = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
        respond("/token", () -> """
                { "access_token": "%s", "token_type": "Bearer", "expires_in": 3600, "scope": "openid profile", "id_token": "%s" }
                """.formatted(ACCESS_TOKEN, idToken()));
        respond("/certs", () -> new JWKSet(KEY.toPublicJWK()).toString());
        respond("/userinfo", () -> "{ \"sub\": \"google-user\", \"name\": \"홍길동\" }");
        GOOGLE.start();
    }

    @DynamicPropertySource
    static void useFakeGoogle(DynamicPropertyRegistry registry) {
        String url = "http://localhost:" + GOOGLE.getAddress().getPort();
        registry.add("GOOGLE_CLIENT_ID", () -> "test-client");
        registry.add("GOOGLE_CLIENT_SECRET", () -> "test-client-secret");
        registry.add("spring.security.oauth2.client.provider.google.token-uri", () -> url + "/token");
        registry.add("spring.security.oauth2.client.provider.google.jwk-set-uri", () -> url + "/certs");
        registry.add("spring.security.oauth2.client.provider.google.user-info-uri", () -> url + "/userinfo");
    }

    @AfterAll
    static void stop() {
        GOOGLE.stop(0);
    }

    @Test
    @DisplayName("Google에 다녀오면 쿠키를 받고, 그 쿠키로 접근 토큰을 받아 내 정보를 본다")
    void logsIn(CapturedOutput output) throws Exception {
        MvcResult start = start();
        MockHttpSession session = session(start);
        MvcResult done = mvc.perform(get("/api/v1/auth/callback/google")
                        .param("code", "code-1").param("state", state(start)).session(session))
                .andExpect(redirectedUrl("http://localhost:5173/"))
                .andExpect(cookie().exists("refresh_token"))
                .andReturn();

        assertThat(session.isInvalid()).as("로그인을 마치면 세션을 지운다").isTrue();
        String token = read(mvc.perform(post("/api/v1/auth/refresh")
                .cookie(done.getResponse().getCookie("refresh_token")))).get("accessToken").asString();
        mvc.perform(get("/api/v1/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.displayName").value("홍길동"));
        assertThat(output.getAll()).doesNotContain(ACCESS_TOKEN, token, "test-client-secret",
                done.getResponse().getCookie("refresh_token").getValue());
    }

    @Test
    @DisplayName("이메일을 요청하지 않고, 돌아올 주소는 설정한 화면 주소로 고정한다")
    void requestsMinimumScope() throws Exception {
        var query = UriComponentsBuilder.fromUriString(start().getResponse().getRedirectedUrl()).build().getQueryParams();

        assertThat(query.getFirst("scope")).isEqualTo("openid%20profile");
        assertThat(query.getFirst("redirect_uri")).isEqualTo("http://localhost:5173/api/v1/auth/callback/google");
    }

    @Test
    @DisplayName("로그인을 취소했거나 상태 값이 다르면 쿠키 없이 화면으로 돌아간다")
    void failsLogin() throws Exception {
        MvcResult start = start();
        mvc.perform(get("/api/v1/auth/callback/google")
                        .param("error", "access_denied").param("state", state(start)).session(session(start)))
                .andExpect(redirectedUrl("http://localhost:5173/?login=failed"))
                .andExpect(cookie().doesNotExist("refresh_token"));
        MvcResult again = start();
        mvc.perform(get("/api/v1/auth/callback/google")
                        .param("code", "code-1").param("state", "other").session(session(again)))
                .andExpect(redirectedUrl("http://localhost:5173/?login=failed"));

        assertThat(count("users")).isZero();
    }

    @Test
    @DisplayName("로그인 설정이 있어도 토큰이 없는 요청은 Google로 보내지 않고 401로 응답한다")
    void doesNotRedirectApi() throws Exception {
        mvc.perform(get("/api/v1/me").accept("text/html")).andExpect(status().isUnauthorized());
    }

    private MvcResult start() throws Exception {
        MvcResult result = mvc.perform(get("/api/v1/auth/login/google"))
                .andExpect(status().is3xxRedirection()).andReturn();
        assertThat(URI.create(result.getResponse().getRedirectedUrl()).getHost()).isEqualTo("accounts.google.com");
        nonce = query(result, "nonce");
        return result;
    }

    private static String state(MvcResult start) {
        return URLDecoder.decode(query(start, "state"), StandardCharsets.UTF_8);
    }

    private static MockHttpSession session(MvcResult start) {
        return (MockHttpSession) start.getRequest().getSession(false);
    }

    private static String query(MvcResult start, String name) {
        return UriComponentsBuilder.fromUriString(start.getResponse().getRedirectedUrl())
                .build().getQueryParams().getFirst(name);
    }

    private static String idToken() throws Exception {
        SignedJWT token = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID("test").build(),
                new JWTClaimsSet.Builder()
                        .issuer("https://accounts.google.com").audience("test-client").subject("google-user")
                        .claim("nonce", nonce).claim("name", "홍길동")
                        .issueTime(new Date()).expirationTime(Date.from(Instant.now().plusSeconds(3600))).build());
        token.sign(new RSASSASigner(KEY));
        return token.serialize();
    }

    private static void respond(String path, Body body) {
        GOOGLE.createContext(path, exchange -> {
            byte[] bytes;
            try {
                bytes = body.write().getBytes(StandardCharsets.UTF_8);
            } catch (Exception e) {
                throw new IOException(e);
            }
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
    }

    private interface Body {
        String write() throws Exception;
    }
}
