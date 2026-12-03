package com.sgdts.sgdts.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sgdts.sgdts.common.ApiResponse;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

final class ApiRateLimitFilter extends OncePerRequestFilter {
    private static final int MAX_CLIENT_GROUPS = 10_000;
    private static final long WINDOW = TimeUnit.MINUTES.toNanos(1);
    private static final Pattern DOCUMENT_UPLOAD =
            Pattern.compile("/api/v1/applications/[^/]+/documents(?:/[^/]+/versions)?");
    private final ObjectMapper mapper;
    private final Map<ClientGroup, Integer> counts = new HashMap<>();
    private long windowStart = System.nanoTime();

    ApiRateLimitFilter(ObjectMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        var group = groupFor(request);
        long retryAfter = group == null ? 0 : retryAfter(new ClientGroup(request.getRemoteAddr(), group));
        if (retryAfter == 0) {
            chain.doFilter(request, response);
            return;
        }
        response.setStatus(429);
        response.setHeader("Retry-After", Long.toString(retryAfter));
        response.setContentType("application/json");
        mapper.writeValue(response.getOutputStream(), ApiResponse.error("Too many requests. Try again later."));
    }

    private synchronized long retryAfter(ClientGroup key) {
        long now = System.nanoTime();
        if (now - windowStart >= WINDOW) {
            counts.clear();
            windowStart = now;
        }
        Integer count = counts.get(key);
        if ((count == null && counts.size() >= MAX_CLIENT_GROUPS)
                || (count != null && count >= key.group().limit)) {
            return 1 + TimeUnit.NANOSECONDS.toSeconds(WINDOW - (now - windowStart) - 1);
        }
        counts.put(key, count == null ? 1 : count + 1);
        return 0;
    }

    private static Group groupFor(HttpServletRequest request) {
        String path = request.getServletPath() + (request.getPathInfo() == null ? "" : request.getPathInfo());
        if (path.isEmpty()) path = request.getRequestURI().substring(request.getContextPath().length());
        if ("POST".equals(request.getMethod())) {
            switch (path) {
                case "/api/v1/auth/login", "/api/v1/auth/administrator-setup", "/api/v1/auth/local-setup": return Group.LOGIN;
                case "/api/v1/auth/register": return Group.REGISTRATION;
                case "/api/v1/auth/recovery/request", "/api/v1/auth/recovery/reset",
                     "/api/v1/auth/password": return Group.RECOVERY;
                default: if (DOCUMENT_UPLOAD.matcher(path).matches()) return Group.UPLOAD;
            }
        }
        if (path.startsWith("/api/v1/analytics/")) return Group.ANALYTICS;
        if (path.startsWith("/api/v1/admin/")) return Group.ADMIN;
        if (path.startsWith("/api/v1/notifications") || path.startsWith("/api/v1/notification-inbox")
                || path.startsWith("/api/v1/officer/notifications")) return Group.NOTIFICATIONS;
        return null;
    }

    private enum Group {
        LOGIN(15), REGISTRATION(10), RECOVERY(10), UPLOAD(30), ANALYTICS(60), ADMIN(120), NOTIFICATIONS(120);

        final int limit;

        Group(int limit) {
            this.limit = limit;
        }
    }

    private record ClientGroup(String address, Group group) {}
}
