package com.bookstore.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RateLimitFilterTest {

    private static final FilterChain NOOP_CHAIN = (req, res) -> { };

    private int callLogin(RateLimitFilter filter, String ip) throws ServletException, IOException {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/auth/login");
        request.setRemoteAddr(ip);
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(request, response, NOOP_CHAIN);
        return response.getStatus();
    }

    @Test
    void allowsUpToLimitThenRejects() throws Exception {
        RateLimitFilter filter = new RateLimitFilter();
        for (int i = 0; i < 10; i++) {
            assertEquals(200, callLogin(filter, "10.0.0.1"), "第 " + (i + 1) + " 次应放行");
        }
        assertEquals(429, callLogin(filter, "10.0.0.1"), "第 11 次应被限流");
    }

    @Test
    void differentIpsAreIndependent() throws Exception {
        RateLimitFilter filter = new RateLimitFilter();
        for (int i = 0; i < 10; i++) {
            callLogin(filter, "10.0.0.2");
        }
        assertEquals(429, callLogin(filter, "10.0.0.2"));
        assertEquals(200, callLogin(filter, "10.0.0.3"), "另一个 IP 不受影响");
    }

    @Test
    void nonLoginPathIsNotLimited() throws Exception {
        RateLimitFilter filter = new RateLimitFilter();
        for (int i = 0; i < 20; i++) {
            MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/books");
            request.setRemoteAddr("10.0.0.4");
            MockHttpServletResponse response = new MockHttpServletResponse();
            filter.doFilter(request, response, NOOP_CHAIN);
            assertEquals(200, response.getStatus(), "非登录接口不应限流");
        }
    }

    /**
     * 滑动窗口的关键性质：窗口滑过去后额度应当恢复。
     * 这里注入一个「让判定时间前进 61 秒」的过滤器子类，避免测试真的 sleep。
     */
    @Test
    void windowSlidesAndRestoresQuota() throws Exception {
        long[] fakeNow = {System.currentTimeMillis()};
        RateLimitFilter filter = new RateLimitFilter() {
            @Override
            protected long currentTimeMillis() {
                return fakeNow[0];
            }
        };

        for (int i = 0; i < 10; i++) {
            assertEquals(200, callLogin(filter, "10.0.0.5"));
        }
        assertEquals(429, callLogin(filter, "10.0.0.5"));

        fakeNow[0] += 61_000L;
        assertEquals(200, callLogin(filter, "10.0.0.5"), "窗口滑过后额度应恢复");
    }
}
