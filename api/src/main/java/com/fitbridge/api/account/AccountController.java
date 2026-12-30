package com.fitbridge.api.account;

import com.fitbridge.api.common.ApiException;
import com.fitbridge.api.common.LoginUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

/** 로그인 유지와 계정. Google 로그인의 시작과 돌아오는 주소는 {@code SecurityConfig}에서 처리한다. */
@RestController
@Tag(name = "account", description = "로그인과 계정")
class AccountController {

    private final Users users;
    private final AccessTokens accessTokens;
    private final RefreshTokens refreshTokens;

    AccountController(Users users, AccessTokens accessTokens, RefreshTokens refreshTokens) {
        this.users = users;
        this.accessTokens = accessTokens;
        this.refreshTokens = refreshTokens;
    }

    @PostMapping(path = "/api/v1/auth/refresh", produces = MediaType.APPLICATION_JSON_VALUE)
    @SecurityRequirements
    @Operation(operationId = "refreshToken", summary = "갱신 토큰 쿠키로 새 접근 토큰을 받는다.")
    TokenResponse refresh(
            @Parameter(hidden = true) @CookieValue(name = RefreshTokens.COOKIE, required = false) String refreshToken) {
        if (refreshToken == null) {
            throw ApiException.unauthenticated();
        }
        long userId = refreshTokens.findUser(refreshToken).orElseThrow(ApiException::unauthenticated);
        return new TokenResponse(accessTokens.issue(userId), (int) AccessTokens.LIFETIME.toSeconds());
    }

    @PostMapping("/api/v1/auth/logout")
    @SecurityRequirements
    @Operation(operationId = "logout", summary = "갱신 토큰을 지운다. 이미 로그아웃했어도 204다.")
    @ApiResponse(responseCode = "204", description = "로그아웃함")
    ResponseEntity<Void> logout(
            @Parameter(hidden = true) @CookieValue(name = RefreshTokens.COOKIE, required = false) String refreshToken) {
        if (refreshToken != null) {
            refreshTokens.delete(refreshToken);
        }
        return withoutCookie();
    }

    @GetMapping(path = "/api/v1/me", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(operationId = "getMe", summary = "내 정보")
    MeResponse me(@Parameter(hidden = true) @AuthenticationPrincipal LoginUser user) {
        return new MeResponse(users.displayName(user.id()).orElseThrow(ApiException::unauthenticated));
    }

    @DeleteMapping("/api/v1/me")
    @Operation(operationId = "deleteMe", summary = "계정과 모든 기록, 규칙, 이력을 바로 지운다. 되돌릴 수 없다.")
    @ApiResponse(responseCode = "204", description = "삭제함")
    ResponseEntity<Void> deleteMe(@Parameter(hidden = true) @AuthenticationPrincipal LoginUser user) {
        users.delete(user.id());
        return withoutCookie();
    }

    private static ResponseEntity<Void> withoutCookie() {
        return ResponseEntity.noContent()
                .header(HttpHeaders.SET_COOKIE, RefreshTokens.expiredCookie().toString())
                .build();
    }

    record TokenResponse(String accessToken, int expiresInSeconds) {

        /** 로그에 토큰이 남지 않도록 뺀다. */
        @Override
        public String toString() {
            return "TokenResponse[accessToken=(생략), expiresInSeconds=" + expiresInSeconds + "]";
        }
    }

    record MeResponse(String displayName) {
    }
}
