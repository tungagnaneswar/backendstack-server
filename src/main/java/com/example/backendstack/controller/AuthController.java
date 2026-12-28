package com.example.backendstack.controller;

import lombok.RequiredArgsConstructor;
import com.example.backendstack.config.AppProperties;
import com.example.backendstack.constants.SecurityConstants;
import com.example.backendstack.dto.ApiResponse;
import com.example.backendstack.dto.AuthDtos.AuthUserResponse;
import com.example.backendstack.dto.AuthDtos.LoginRequest;
import com.example.backendstack.dto.AuthDtos.RefreshResponse;
import com.example.backendstack.dto.AuthDtos.RegisterRequest;
import com.example.backendstack.dto.AuthDtos.TokenBundle;
import com.example.backendstack.dto.AuthDtos.UserResponse;
import com.example.backendstack.dto.CommonDtos.MessageResponse;
import com.example.backendstack.security.UserPrincipal;
import com.example.backendstack.exception.ApiException;
import com.example.backendstack.mapper.ProfileMapper;
import com.example.backendstack.service.AuthService;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;

/**
 * Cookie-based JWT authentication endpoints ({@code /api/auth/*}).
 */
@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private static final Pattern EMAIL_RX = Pattern.compile("^\\S+@\\S+\\.\\S+$");

    private final AuthService authService;
    private final ProfileMapper profileMapper;
    private final AppProperties properties;

    @PostMapping("/login")
    public ResponseEntity<ApiResponse.SuccessPayload<AuthUserResponse>> login(
            @RequestBody(required = false) LoginRequest request,
            HttpServletResponse response
    ) {
        String email = request != null && request.email() != null ? request.email().toLowerCase().trim() : null;
        String password = request != null ? request.password() : null;
        if (email == null || email.isEmpty() || password == null || password.isEmpty()) {
            throw ApiException.badRequest("Please provide a valid email address");
        }

        TokenBundle bundle = authService.login(email, password);
        addAuthCookies(response, bundle.accessToken(), bundle.refreshToken());
        return ResponseEntity.ok(ApiResponse.ok(new AuthUserResponse(profileMapper.toUserResponse(bundle.user()))));
    }

    @PostMapping("/register")
    public ResponseEntity<ApiResponse.SuccessPayload<AuthUserResponse>> register(
            @RequestBody(required = false) RegisterRequest request,
            HttpServletResponse response
    ) {
        String rawName = request != null ? request.name() : null;
        String rawEmail = request != null ? request.email() : null;
        String password = request != null ? request.password() : null;

        if (rawName == null || rawName.trim().length() < 2 || rawName.length() > 255) {
            throw ApiException.badRequest("Name must be at least 2 characters long");
        }
        if (rawEmail == null || rawEmail.length() > 255 || !EMAIL_RX.matcher(rawEmail).matches()) {
            throw ApiException.badRequest("Please provide a valid email address");
        }
        if (password == null || password.length() < 8 || password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw ApiException.badRequest("Password must be at least 8 characters and at most 72 bytes");
        }

        TokenBundle bundle = authService.register(
                rawName.trim(),
                rawEmail.toLowerCase().trim(),
                password
        );
        addAuthCookies(response, bundle.accessToken(), bundle.refreshToken());
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok(new AuthUserResponse(profileMapper.toUserResponse(bundle.user()))));
    }

    @PostMapping("/refresh")
    public ResponseEntity<ApiResponse.SuccessPayload<RefreshResponse>> refresh(
            @CookieValue(name = SecurityConstants.REFRESH_COOKIE, required = false) String refreshToken,
            HttpServletResponse response
    ) {
        if (refreshToken == null || refreshToken.isBlank()) {
            throw ApiException.unauthorized("No refresh token provided");
        }
        TokenBundle bundle = authService.refresh(refreshToken);
        addAuthCookies(response, bundle.accessToken(), bundle.refreshToken());
        return ResponseEntity.ok(ApiResponse.ok(new RefreshResponse(true)));
    }

    @GetMapping("/me")
    public ResponseEntity<ApiResponse.SuccessPayload<UserResponse>> me(
            @AuthenticationPrincipal UserPrincipal user
    ) {
        return ResponseEntity.ok(ApiResponse.ok(profileMapper.toUserResponse(user)));
    }

    @PostMapping("/logout")
    public ResponseEntity<ApiResponse.SuccessPayload<MessageResponse>> logout(
            @CookieValue(name = SecurityConstants.REFRESH_COOKIE, required = false) String refreshToken,
            HttpServletResponse response
    ) {
        clearAuthCookies(response);
        try {
            authService.logout(refreshToken);
        } catch (Exception ex) {
            throw ApiException.serviceUnavailable("Unable to revoke session.");
        }
        return ResponseEntity.ok(ApiResponse.ok(new MessageResponse("Logged out successfully")));
    }

    private void addAuthCookies(HttpServletResponse response, String accessToken, String refreshToken) {
        boolean secure = properties.isProduction();
        response.addHeader(HttpHeaders.SET_COOKIE, ResponseCookie.from(SecurityConstants.ACCESS_COOKIE, accessToken)
                .httpOnly(true)
                .secure(secure)
                .sameSite("Lax")
                .maxAge(properties.security().accessTtlSeconds())
                .path("/")
                .build().toString());
        response.addHeader(HttpHeaders.SET_COOKIE, ResponseCookie.from(SecurityConstants.REFRESH_COOKIE, refreshToken)
                .httpOnly(true)
                .secure(secure)
                .sameSite("Lax")
                .maxAge(properties.security().refreshTtlSeconds())
                .path("/")
                .build().toString());
    }

    private void clearAuthCookies(HttpServletResponse response) {
        boolean secure = properties.isProduction();
        response.addHeader(HttpHeaders.SET_COOKIE, ResponseCookie.from(SecurityConstants.ACCESS_COOKIE, "")
                .httpOnly(true)
                .secure(secure)
                .sameSite("Lax")
                .maxAge(0)
                .path("/")
                .build().toString());
        response.addHeader(HttpHeaders.SET_COOKIE, ResponseCookie.from(SecurityConstants.REFRESH_COOKIE, "")
                .httpOnly(true)
                .secure(secure)
                .sameSite("Lax")
                .maxAge(0)
                .path("/")
                .build().toString());
    }
}
