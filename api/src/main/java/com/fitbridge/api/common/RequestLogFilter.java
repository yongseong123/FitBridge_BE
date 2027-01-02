package com.fitbridge.api.common;

import java.io.IOException;
import java.util.UUID;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerExceptionResolver;
import org.springframework.web.servlet.HandlerMapping;

/**
 * 요청마다 번호를 붙여 응답 헤더와 그 요청의 모든 로그에 남긴다. 사용자가 알려준 번호로 오류 로그를 찾을 수 있다.
 *
 * <p>주소는 {@code /api/v1/workouts/{sessionId}}처럼 정해 둔 형태로만 남긴다. 실제 주소에는 로그인 코드가 들어 있을 수 있다.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
class RequestLogFilter extends OncePerRequestFilter {

    static final String HEADER = "X-Request-Id";

    private static final Logger log = LoggerFactory.getLogger(RequestLogFilter.class);
    private static final String REQUEST_ID = "requestId";

    private final HandlerExceptionResolver resolver;

    RequestLogFilter(@Qualifier("handlerExceptionResolver") HandlerExceptionResolver resolver) {
        this.resolver = resolver;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return request.getRequestURI().startsWith("/actuator/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        // 요청에 적혀 온 번호는 누구나 꾸밀 수 있어 쓰지 않는다.
        String id = UUID.randomUUID().toString().substring(0, 8);
        long start = System.nanoTime();
        response.setHeader(HEADER, id);
        try (MDC.MDCCloseable ignored = MDC.putCloseable(REQUEST_ID, id)) {
            try {
                chain.doFilter(request, response);
            } catch (RuntimeException ex) {
                // 로그인을 확인하다 난 오류는 컨트롤러에 닿기 전이라 여기서 같은 형식으로 응답한다.
                if (response.isCommitted() || resolver.resolveException(request, response, null, ex) == null) {
                    throw ex;
                }
            } finally {
                Object pattern = request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
                log.info("{} {} {} {}ms", request.getMethod(), pattern == null ? "-" : pattern,
                        response.getStatus(), (System.nanoTime() - start) / 1_000_000);
            }
        }
    }
}
