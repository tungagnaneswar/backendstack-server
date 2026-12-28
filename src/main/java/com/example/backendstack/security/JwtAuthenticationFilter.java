package com.example.backendstack.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.example.backendstack.constants.SecurityConstants;
import com.example.backendstack.dto.ApiResponse;
import com.example.backendstack.mapper.ProfileMapper;
import com.example.backendstack.repository.UserRepository;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.dao.DataAccessException;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Verifies the {@code accessToken} HttpOnly cookie (or {@code Authorization: Bearer} header),
 * opens a PostgreSQL RLS session scope for {@code bs.session = sid}, and resolves the live
 * user record via {@code UserRepository.findCurrentActor()} inside a transaction.
 */
@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private final JwtUtil jwtUtil;
    private final UserRepository userRepository;
    private final ProfileMapper profileMapper;
    private final TransactionTemplate txTemplate;
    private final ObjectMapper objectMapper;

    public JwtAuthenticationFilter(
            JwtUtil jwtUtil,
            UserRepository userRepository,
            ProfileMapper profileMapper,
            PlatformTransactionManager transactionManager,
            ObjectMapper objectMapper
    ) {
        this.jwtUtil = jwtUtil;
        this.userRepository = userRepository;
        this.profileMapper = profileMapper;
        this.txTemplate = new TransactionTemplate(transactionManager);
        this.objectMapper = objectMapper;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        String token = extractToken(request);
        if (token == null) {
            filterChain.doFilter(request, response);
            return;
        }

        JwtUtil.AccessClaims claims;
        try {
            claims = jwtUtil.parseAccessToken(token);
        } catch (JwtException ex) {
            request.setAttribute(SecurityConstants.AUTH_ERROR_ATTR, "Session expired.");
            filterChain.doFilter(request, response);
            return;
        }

        try {
            SessionContext.runWithSession(claims.sid(), () -> {
                Optional<UserPrincipal> loaded = txTemplate.execute(
                        status -> userRepository.findCurrentActor().map(profileMapper::toPrincipal)
                );

                if (loaded != null && loaded.isPresent()) {
                    UserPrincipal user = loaded.get();
                    if (Objects.equals(user.id(), claims.id()) && SecurityConstants.VALID_ROLES.contains(user.role())) {
                        var auth = new UsernamePasswordAuthenticationToken(user, null, buildAuthorities(user));
                        SecurityContextHolder.getContext().setAuthentication(auth);
                    } else {
                        request.setAttribute(SecurityConstants.AUTH_ERROR_ATTR, "Session expired.");
                    }
                } else {
                    request.setAttribute(SecurityConstants.AUTH_ERROR_ATTR, "Session expired.");
                }
                try {
                    filterChain.doFilter(request, response);
                } catch (IOException | ServletException ex) {
                    throw new WrappedFilterException(ex);
                }
                return null;
            });
        } catch (WrappedFilterException ex) {
            if (ex.getCause() instanceof IOException ioEx) {
                throw ioEx;
            }
            throw (ServletException) ex.getCause();
        } catch (DataAccessException ex) {
            response.setStatus(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            objectMapper.writeValue(response.getOutputStream(), ApiResponse.error("Unable to verify your account."));
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    private static List<GrantedAuthority> buildAuthorities(UserPrincipal user) {
        List<GrantedAuthority> authorities = new ArrayList<>();
        authorities.add(new SimpleGrantedAuthority("ROLE_" + user.role().toUpperCase()));
        for (String permission : user.permissions()) {
            authorities.add(new SimpleGrantedAuthority("PERM_" + permission.toUpperCase()));
        }
        return authorities;
    }

    private static String extractToken(HttpServletRequest request) {
        Cookie[] cookies = request.getCookies();
        if (cookies != null) {
            for (Cookie cookie : cookies) {
                if (SecurityConstants.ACCESS_COOKIE.equals(cookie.getName())
                        && cookie.getValue() != null && !cookie.getValue().isBlank()) {
                    return cookie.getValue();
                }
            }
        }
        String header = request.getHeader("Authorization");
        if (header != null && header.startsWith("Bearer ")) {
            String candidate = header.substring(7).trim();
            if (!candidate.isEmpty() && !candidate.contains(" ")) {
                return candidate;
            }
        }
        return null;
    }

    private static final class WrappedFilterException extends RuntimeException {
        private static final long serialVersionUID = 1L;

        WrappedFilterException(Throwable cause) {
            super(cause);
        }
    }
}
