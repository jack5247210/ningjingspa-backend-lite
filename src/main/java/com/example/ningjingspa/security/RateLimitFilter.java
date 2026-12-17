package com.example.ningjingspa.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Sliding-window per-IP rate limiter for sensitive authentication and write endpoints.
 */
@Component
public class RateLimitFilter extends OncePerRequestFilter {

    private final Map<String, Deque<Long>> requestLogs = new ConcurrentHashMap<>();

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        String path = request.getRequestURI();
        String method = request.getMethod();

        int maxRequests = resolveLimit(path, method);
        if (maxRequests > 0) {
            String clientIp = extractClientIp(request);
            String key = clientIp + ":" + path;
            if (isRateLimited(key, maxRequests, 60_000L)) {
                response.setStatus(429);
                response.setContentType("application/json;charset=UTF-8");
                response.getWriter().write("{\"code\":429,\"message\":\"請求過於頻繁，請稍後再試\"}");
                return;
            }
        }

        filterChain.doFilter(request, response);
    }

    private int resolveLimit(String path, String method) {
        if (!"POST".equalsIgnoreCase(method)) {
            return 0;
        }
        if (path.equals("/api/auth/login") || path.equals("/api/auth/forgot-password") || path.equals("/api/auth/reset-password")) {
            return 10; // 10 requests per minute per IP
        }
        if (path.equals("/api/auth/register")) {
            return 5;
        }
        if (path.equals("/api/appointments") || path.equals("/api/oil-shop/order")) {
            return 15;
        }
        return 0;
    }

    private boolean isRateLimited(String key, int maxRequests, long windowMs) {
        long now = Instant.now().toEpochMilli();
        Deque<Long> timestamps = requestLogs.computeIfAbsent(key, k -> new ArrayDeque<>());
        synchronized (timestamps) {
            while (!timestamps.isEmpty() && now - timestamps.peekFirst() > windowMs) {
                timestamps.pollFirst();
            }
            if (timestamps.size() >= maxRequests) {
                return true;
            }
            timestamps.addLast(now);
            return false;
        }
    }

    private String extractClientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }
}
