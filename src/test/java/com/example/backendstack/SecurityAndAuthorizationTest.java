package com.example.backendstack;

import com.example.backendstack.security.JwtUtil;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class SecurityAndAuthorizationTest extends BaseApiIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtUtil jwtUtil;

    @Value("${app.security.jwt-secret}")
    private String jwtSecret;

    @Test
    void healthAndPublicCatalogDoNotRequireAuthentication() throws Exception {
        when(catalogRepository.findCourses()).thenReturn(List.of());

        mockMvc.perform(get("/"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ok"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("X-Frame-Options", "DENY"));

        mockMvc.perform(get("/api/catalog/courses"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));
    }

    @Test
    void crossSiteWritesAreRejectedWith403() throws Exception {
        mockMvc.perform(post("/api/learning/contact")
                        .header("Sec-Fetch-Site", "cross-site")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"firstName\":\"Alice\",\"email\":\"alice@example.test\",\"message\":\"hello world\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void forgedJwtRoleClaimIsIgnoredAndDbRoleEnforced() throws Exception {
        String sid = UUID.randomUUID().toString();
        UUID userId = UUID.randomUUID();
        String forgedToken = Jwts.builder()
                .claim("id", userId.toString())
                .claim("sid", sid)
                .claim("type", "access")
                .claim("role", "superadmin")
                .issuedAt(new Date())
                .expiration(Date.from(Instant.now().plusSeconds(300)))
                .signWith(Keys.hmacShaKeyFor(jwtSecret.getBytes(StandardCharsets.UTF_8)), Jwts.SIG.HS256)
                .compact();

        mockDbUser(userId, "learner@example.test", "Learner", "user", List.of());

        mockMvc.perform(post("/api/courses")
                        .header("Authorization", "Bearer " + forgedToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Java\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.success").value(false));

        mockMvc.perform(get("/api/learning/admin/access")
                        .header("Authorization", "Bearer " + forgedToken)
                        .header("X-Account-Id", userId.toString()))
                .andExpect(status().isForbidden());
    }

    @Test
    void refreshTokenCannotBeUsedAsAccessToken() throws Exception {
        String refreshToken = jwtUtil.createRefreshToken(UUID.randomUUID(), UUID.randomUUID().toString(), 0);
        mockMvc.perform(get("/api/auth/me")
                        .header("Authorization", "Bearer " + refreshToken))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false));
    }

    @Test
    void adminWithContentPermissionCannotAccessBillingOrSuperadminRoutes() throws Exception {
        String sid = UUID.randomUUID().toString();
        UUID editorId = UUID.randomUUID();
        String token = jwtUtil.createAccessToken(editorId, sid);
        mockDbUser(editorId, "editor@example.test", "Editor", "admin", List.of("content"));

        when(sessionDb.inTransaction(any())).thenAnswer(inv -> {
            java.util.function.Supplier<?> supplier = inv.getArgument(0);
            return supplier.get();
        });
        when(contentRepository.findCollectionSummaries(anyList()))
                .thenReturn(List.of(Map.of("Collection", "Courses", "Total", 1, "Published", 1)));

        mockMvc.perform(get("/api/learning/admin/content")
                        .header("Authorization", "Bearer " + token)
                        .header("X-Account-Id", editorId.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));

        mockMvc.perform(get("/api/payments/admin/stats")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/learning/admin/access")
                        .header("Authorization", "Bearer " + token)
                        .header("X-Account-Id", editorId.toString()))
                .andExpect(status().isForbidden());
    }

    @Test
    void staleAccountHeaderOnLearningRouteReturns409() throws Exception {
        String sid = UUID.randomUUID().toString();
        UUID userId = UUID.randomUUID();
        String token = jwtUtil.createAccessToken(userId, sid);
        mockDbUser(userId, "user5@example.test", "User 5", "user", List.of());

        mockMvc.perform(get("/api/learning")
                        .header("Authorization", "Bearer " + token)
                        .header("X-Account-Id", UUID.randomUUID().toString()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.success").value(false));
    }

    @Test
    void legacyIntegerJwtIdClaimIsRejectedWith401() throws Exception {
        String sid = UUID.randomUUID().toString();
        String legacyToken = Jwts.builder()
                .claim("id", 5)
                .claim("sid", sid)
                .claim("type", "access")
                .issuedAt(new Date())
                .expiration(Date.from(Instant.now().plusSeconds(300)))
                .signWith(Keys.hmacShaKeyFor(jwtSecret.getBytes(StandardCharsets.UTF_8)), Jwts.SIG.HS256)
                .compact();

        mockMvc.perform(get("/api/auth/me")
                        .header("Authorization", "Bearer " + legacyToken))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false));
    }
}
