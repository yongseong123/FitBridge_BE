package com.fitbridge.api.common;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

class RateLimitFilterTest {

    private static final String SECRET = "test-only-proxy-secret";

    private final RateLimitFilter filter = new RateLimitFilter(2, SECRET, null);

    @Test
    @DisplayName("접속자마다 따로 세고, 1분이 지나면 다시 받는다")
    void countsPerClientAndMinute() {
        assertThat(filter.allows("a", 10)).isTrue();
        assertThat(filter.allows("a", 10)).isTrue();
        assertThat(filter.allows("a", 10)).isFalse();
        assertThat(filter.allows("b", 10)).isTrue();
        assertThat(filter.allows("a", 11)).isTrue();
    }

    @Test
    @DisplayName("분이 바뀌기 전에 온 요청을 늦게 세어도 새로 센 횟수를 지우지 않는다")
    void keepsCountsWhenLateRequestArrives() {
        assertThat(filter.allows("a", 11)).isTrue();
        assertThat(filter.allows("b", 10)).isTrue();
        assertThat(filter.allows("a", 11)).isTrue();
        assertThat(filter.allows("a", 11)).isFalse();
    }

    @Test
    @DisplayName("화면 서버가 보낸 요청이면 화면 서버가 알려준 접속자로 구분한다")
    void trustsWebServer() {
        assertThat(filter.client(request(SECRET, "203.0.113.7"))).isEqualTo("203.0.113.7");
    }

    @Test
    @DisplayName("API에 바로 보낸 요청은 접속자 헤더를 꾸며도 연결한 주소로 구분한다")
    void ignoresForgedClient() {
        assertThat(filter.client(request(null, "203.0.113.7"))).isEqualTo("10.0.0.1");
        assertThat(filter.client(request("wrong", "203.0.113.7"))).isEqualTo("10.0.0.1");
        assertThat(filter.client(request(SECRET, null))).isEqualTo("10.0.0.1");
    }

    @Test
    @DisplayName("비밀값을 정하지 않았으면 빈 값을 보내도 믿지 않는다")
    void trustsNobodyWithoutSecret() {
        RateLimitFilter withoutSecret = new RateLimitFilter(2, "", null);

        assertThat(withoutSecret.client(request("", "203.0.113.7"))).isEqualTo("10.0.0.1");
    }

    private static MockHttpServletRequest request(String secret, String client) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("10.0.0.1");
        if (secret != null) {
            request.addHeader("X-Proxy-Secret", secret);
        }
        if (client != null) {
            request.addHeader("X-Vercel-Forwarded-For", client);
        }
        return request;
    }
}
