package com.fitbridge.api.common;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerExceptionResolver;

/**
 * 한 접속자가 1분에 보낼 수 있는 요청 수를 제한한다. 서버가 한 대라 메모리에서 센다.
 *
 * <p>{@code PROXY_SECRET}을 넣은 서버는 화면 서버를 거치지 않은 요청을 세지 않고 거절한다. API 주소로 바로 보내면 접속자를 구분할 수
 * 없어 제한을 피할 수 있기 때문이다.
 *
 * <p>로그인 확인도 DB를 쓰므로 그보다 먼저 거른다.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 1)
class RateLimitFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(RateLimitFilter.class);

    private static final String PROXY_SECRET = "X-Proxy-Secret";
    private static final String CLIENT = "X-Vercel-Forwarded-For";
    private static final int WINDOW_SECONDS = 60;

    private final int limit;
    private final byte[] proxySecret;
    private final HandlerExceptionResolver resolver;

    private final Map<String, Integer> counts = new HashMap<>();
    private long countedMinute;

    RateLimitFilter(
            @Value("${fitbridge.rate-limit-per-minute}") int limit,
            @Value("${fitbridge.proxy-secret}") String proxySecret,
            @Qualifier("handlerExceptionResolver") HandlerExceptionResolver resolver) {
        this.limit = limit;
        this.proxySecret = proxySecret.getBytes(StandardCharsets.UTF_8);
        this.resolver = resolver;
        if (proxySecret.isEmpty()) {
            log.warn("PROXY_SECRET이 없어 화면 서버를 거친 접속자를 구분하지 못하고, 바로 온 요청도 거절하지 않습니다. 배포한 서버라면 README의 환경 변수를 확인하세요.");
        }
    }

    /** 주소를 다르게 적어 피할 수 없도록, 제한할 주소가 아니라 제한하지 않을 주소 하나를 정한다. */
    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return request.getRequestURI().equals("/actuator/health");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if (proxySecret.length > 0 && !cameFromWebServer(request)) {
            resolver.resolveException(request, response, null, new ApiException(
                    HttpStatus.FORBIDDEN, "DIRECT_REQUEST", "이 주소로는 바로 요청할 수 없습니다. FitBridge 화면에서 이용해 주세요."));
            return;
        }
        long now = Instant.now().getEpochSecond();
        if (allows(client(request), now / WINDOW_SECONDS)) {
            chain.doFilter(request, response);
            return;
        }
        response.setHeader(HttpHeaders.RETRY_AFTER, String.valueOf(WINDOW_SECONDS - now % WINDOW_SECONDS));
        resolver.resolveException(request, response, null, new ApiException(
                HttpStatus.TOO_MANY_REQUESTS, "TOO_MANY_REQUESTS", "요청이 너무 많습니다. 잠시 후 다시 시도해 주세요."));
    }

    synchronized boolean allows(String client, long minute) {
        if (minute > countedMinute) {
            counts.clear();
            countedMinute = minute;
        }
        return counts.merge(client, 1, Integer::sum) <= limit;
    }

    /** 접속자 헤더는 누구나 꾸밀 수 있어, 화면 서버만 아는 값이 함께 왔을 때만 믿는다. */
    String client(HttpServletRequest request) {
        String client = request.getHeader(CLIENT);
        return client != null && cameFromWebServer(request) ? client : request.getRemoteAddr();
    }

    private boolean cameFromWebServer(HttpServletRequest request) {
        String secret = request.getHeader(PROXY_SECRET);
        return proxySecret.length > 0 && secret != null
                && MessageDigest.isEqual(proxySecret, secret.getBytes(StandardCharsets.UTF_8));
    }
}
