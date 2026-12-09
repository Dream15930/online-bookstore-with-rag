package com.bookstore.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Deque;
import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 登录接口滑动窗口限流。
 * 同一 IP 在任意 60 秒窗口内最多 10 次登录请求，防止暴力破解。
 *
 * 相比固定窗口：固定窗口在窗口切换瞬间可能放过 2 倍流量
 * （0:59 打满 10 次 + 1:01 再打满 10 次 = 2 秒内 20 次）。
 * 这里为每个 IP 维护一个「请求时间戳队列」，每次判定时先淘汰窗口外的旧时间戳，
 * 再按队列长度判定，任意 60 秒区间都不会超限。
 *
 * 内存控制：每个 key 最多存 MAX_ATTEMPTS_PER_MINUTE 个 Long，
 * 且每 SWEEP_INTERVAL 次请求清扫一遍「整窗口都没有请求」的 key，避免 IP 无限增长。
 */
@Component
public class RateLimitFilter extends OncePerRequestFilter {

    private static final int MAX_ATTEMPTS_PER_MINUTE = 10;
    private static final long WINDOW_MS = 60_000;

    /** 每处理这么多次请求，触发一次过期 key 清扫 */
    private static final long SWEEP_INTERVAL = 1000;

    private final Map<String, Deque<Long>> windows = new ConcurrentHashMap<>();
    private final AtomicLong requestCounter = new AtomicLong();

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        String path = request.getRequestURI();

        // 仅对登录接口限流
        if (path.equals("/api/auth/login") || path.equals("/api/auth/admin/login")) {
            String ip = getClientIp(request);
            String key = path + ":" + ip;

            if (isRateLimited(key)) {
                response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
                response.setContentType("application/json;charset=UTF-8");
                response.getWriter().write(
                    "{\"code\":429,\"message\":\"请求过于频繁，请稍后再试\",\"data\":null}"
                );
                return;
            }
        }

        chain.doFilter(request, response);
    }

    /** 抽成方法便于测试注入假时钟，模拟窗口滑动。 */
    protected long currentTimeMillis() {
        return System.currentTimeMillis();
    }

    private boolean isRateLimited(String key) {
        long now = currentTimeMillis();
        long windowStart = now - WINDOW_MS;

        Deque<Long> timestamps = windows.computeIfAbsent(key, k -> new ConcurrentLinkedDeque<>());
        synchronized (timestamps) {
            // 淘汰窗口外的旧时间戳
            while (!timestamps.isEmpty() && timestamps.peekFirst() <= windowStart) {
                timestamps.pollFirst();
            }
            if (timestamps.size() >= MAX_ATTEMPTS_PER_MINUTE) {
                return true;
            }
            timestamps.addLast(now);
        }

        if (requestCounter.incrementAndGet() % SWEEP_INTERVAL == 0) {
            sweepIdleKeys(now);
        }
        return false;
    }

    /** 移除「整个窗口内都没有请求」的 key，防止 counters 无限增长。 */
    private void sweepIdleKeys(long now) {
        long windowStart = now - WINDOW_MS;
        Iterator<Map.Entry<String, Deque<Long>>> it = windows.entrySet().iterator();
        while (it.hasNext()) {
            Deque<Long> deque = it.next().getValue();
            synchronized (deque) {
                Long last = deque.peekLast();
                if (last == null || last <= windowStart) {
                    it.remove();
                }
            }
        }
    }

    /**
     * 获取客户端真实 IP。
     * 注意：X-Forwarded-For 可由客户端任意伪造，取第一个值意味着限流可被绕过。
     * 生产环境应只信任可信反向代理写入的最后一跳，或直接使用连接层地址。
     */
    private String getClientIp(HttpServletRequest request) {
        String xForwardedFor = request.getHeader("X-Forwarded-For");
        if (xForwardedFor != null && !xForwardedFor.isBlank()) {
            return xForwardedFor.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }
}
