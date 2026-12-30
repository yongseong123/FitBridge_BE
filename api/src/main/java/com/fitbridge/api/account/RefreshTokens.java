package com.fitbridge.api.account;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.Optional;

import com.fitbridge.api.common.Sha256;
import org.springframework.http.ResponseCookie;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 로그인을 유지하는 갱신 토큰. 원문은 쿠키로만 보내고 DB에는 해시만 둔다.
 *
 * <p>로그인한 때부터 30일 동안 쓰고, 접근 토큰을 갱신해도 바꾸지 않는다. 여러 탭이 동시에 갱신해도 로그인이 풀리지 않는다.
 */
@Component
class RefreshTokens {

    static final String COOKIE = "refresh_token";
    static final Duration LIFETIME = Duration.ofDays(30);

    private static final int TOKEN_BYTES = 32;
    private static final String COOKIE_PATH = "/api/v1/auth";

    private final SecureRandom random = new SecureRandom();
    private final JdbcClient jdbc;

    RefreshTokens(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** 새 토큰을 담은 쿠키를 만든다. 이 사용자의 만료된 토큰은 함께 정리한다. */
    @Transactional
    ResponseCookie issue(long userId) {
        byte[] bytes = new byte[TOKEN_BYTES];
        random.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        jdbc.sql("delete from refresh_tokens where user_id = :userId and expires_at <= utc_timestamp(6)")
                .param("userId", userId).update();
        jdbc.sql("""
                insert into refresh_tokens (user_id, token_hash, expires_at)
                values (:userId, :hash, utc_timestamp(6) + interval :days day)
                """).param("userId", userId).param("hash", hash(token)).param("days", LIFETIME.toDays()).update();
        return cookie(token, LIFETIME);
    }

    Optional<Long> findUser(String token) {
        return jdbc.sql("select user_id from refresh_tokens where token_hash = :hash and expires_at > utc_timestamp(6)")
                .param("hash", hash(token)).query(Long.class).optional();
    }

    void delete(String token) {
        jdbc.sql("delete from refresh_tokens where token_hash = :hash").param("hash", hash(token)).update();
    }

    /** 브라우저의 쿠키를 지운다. */
    static ResponseCookie expiredCookie() {
        return cookie("", Duration.ZERO);
    }

    private static ResponseCookie cookie(String value, Duration maxAge) {
        return ResponseCookie.from(COOKIE, value)
                .httpOnly(true)
                .secure(true)
                .sameSite("Lax")
                .path(COOKIE_PATH)
                .maxAge(maxAge)
                .build();
    }

    private static String hash(String token) {
        return Sha256.hex(token.getBytes(StandardCharsets.UTF_8));
    }
}
