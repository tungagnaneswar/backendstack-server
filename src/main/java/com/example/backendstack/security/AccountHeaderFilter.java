package com.example.backendstack.security;

import lombok.RequiredArgsConstructor;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.example.backendstack.constants.SecurityConstants;
import com.example.backendstack.dto.ApiResponse;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Objects;

/**
 * Rejects stale-tab requests on authenticated {@code /api/learning/**} routes
 * when {@code X-Account-Id} does not match the currently authenticated user ID.
 */
@Component
@RequiredArgsConstructor
public class AccountHeaderFilter extends OncePerRequestFilter {

    private final ObjectMapper objectMapper;

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        String uri = request.getRequestURI();
        if (uri.startsWith("/api/learning") && !"/api/learning/contact".equals(uri)) {
            Authentication auth = SecurityContextHolder.getContext().getAuthentication();
            if (auth != null && auth.getPrincipal() instanceof UserPrincipal user) {
                String accountHeader = request.getHeader(SecurityConstants.ACCOUNT_HEADER);
                if (!Objects.equals(accountHeader, String.valueOf(user.id()))) {
                    response.setStatus(HttpServletResponse.SC_CONFLICT);
                    response.setContentType(MediaType.APPLICATION_JSON_VALUE);
                    objectMapper.writeValue(response.getOutputStream(),
                            ApiResponse.error("Session changed. Reload this page."));
                    return;
                }
            }
        }
        filterChain.doFilter(request, response);
    }
}
