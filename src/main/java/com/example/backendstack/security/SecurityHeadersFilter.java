package com.example.backendstack.security;

import com.example.backendstack.constants.SecurityConstants;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * Applies defensive browser security headers and blocks cross-site state-changing
 * requests signaled via {@code Sec-Fetch-Site: cross-site}.
 */
@Component
public class SecurityHeadersFilter extends OncePerRequestFilter {

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        response.setHeader("X-Content-Type-Options", "nosniff");
        response.setHeader("X-Frame-Options", "DENY");
        response.setHeader("Referrer-Policy", "strict-origin-when-cross-origin");

        String path = request.getRequestURI();
        if (path.startsWith("/api/auth") || path.startsWith("/api/learning")) {
            response.setHeader("Cache-Control", "private, no-store");
        }

        if (!SecurityConstants.SAFE_HTTP_METHODS.contains(request.getMethod())
                && "cross-site".equalsIgnoreCase(request.getHeader("Sec-Fetch-Site"))) {
            response.sendError(HttpServletResponse.SC_FORBIDDEN);
            return;
        }

        filterChain.doFilter(request, response);
    }
}
