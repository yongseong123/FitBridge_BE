package com.fitbridge.api.account;

import java.io.IOException;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.security.web.authentication.AuthenticationFailureHandler;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;
import org.springframework.stereotype.Component;

/**
 * Google에서 돌아온 뒤 화면으로 보낸다.
 *
 * <p>토큰을 주소에 넣지 않는다. 갱신 토큰은 쿠키로 보내고, 접근 토큰은 화면이 갱신 주소를 불러 받는다.
 */
@Component
class GoogleLoginHandler implements AuthenticationSuccessHandler, AuthenticationFailureHandler {

    private static final Logger log = LoggerFactory.getLogger(GoogleLoginHandler.class);

    private final Users users;
    private final RefreshTokens refreshTokens;
    private final String webUrl;

    GoogleLoginHandler(Users users, RefreshTokens refreshTokens, @Value("${fitbridge.web-url}") String webUrl) {
        this.users = users;
        this.refreshTokens = refreshTokens;
        this.webUrl = webUrl;
    }

    @Override
    public void onAuthenticationSuccess(
            HttpServletRequest request, HttpServletResponse response, Authentication authentication) throws IOException {
        OidcUser google = (OidcUser) authentication.getPrincipal();
        long userId = users.save(google.getSubject(), google.getFullName());
        endLoginSession(request);
        response.addHeader(HttpHeaders.SET_COOKIE, refreshTokens.issue(userId).toString());
        response.sendRedirect(webUrl + "/");
    }

    @Override
    public void onAuthenticationFailure(
            HttpServletRequest request, HttpServletResponse response, AuthenticationException exception) throws IOException {
        log.warn("Google 로그인 실패: {}", reason(exception));
        endLoginSession(request);
        response.sendRedirect(webUrl + "/?login=failed");
    }

    /** Google에 다녀오는 동안만 쓴 세션을 지운다. */
    private static void endLoginSession(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session != null) {
            session.invalidate();
        }
    }

    /** 오류 코드는 주소에서 온 값일 수 있어 정해진 형태일 때만 남긴다. */
    private static String reason(AuthenticationException exception) {
        if (exception instanceof OAuth2AuthenticationException oauth
                && oauth.getError().getErrorCode().matches("[a-z_]{1,50}")) {
            return oauth.getError().getErrorCode();
        }
        return exception.getClass().getSimpleName();
    }
}
