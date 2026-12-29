package com.example.backendstack.config;

import com.example.backendstack.exception.ApiException;
import com.example.backendstack.security.UserPrincipal;
import com.example.backendstack.service.OnboardingService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.core.Authentication;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
@RequiredArgsConstructor
public class OnboardingWebConfig implements WebMvcConfigurer {
    private final OnboardingService onboarding;

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        // The setup screen needs account preferences and the public voice catalog.
        registry.addInterceptor(new HandlerInterceptor() {
            @Override
            public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
                if (request.getUserPrincipal() instanceof Authentication auth
                        && auth.getPrincipal() instanceof UserPrincipal learner
                        && "user".equals(learner.role())
                        && !onboarding.isCompleted(learner.id())) {
                    throw ApiException.forbidden("Finish setup to start learning.", "ONBOARDING_REQUIRED");
                }
                return true;
            }
        }).addPathPatterns("/api/learning/**", "/api/interview/**")
          .excludePathPatterns("/api/learning", "/api/learning/theme", "/api/learning/contact",
                  "/api/learning/password", "/api/learning/admin/**", "/api/interview/personalities/**",
                  "/api/interview/voice/personalities/**", "/api/interview/voice/status");
    }
}
