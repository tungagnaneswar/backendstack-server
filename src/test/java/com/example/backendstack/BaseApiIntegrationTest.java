package com.example.backendstack;

import com.example.backendstack.entity.User;
import com.example.backendstack.repository.AdminAuditLogRepository;
import com.example.backendstack.repository.AuthCredentialsRepository;
import com.example.backendstack.repository.CatalogRepository;
import com.example.backendstack.repository.ContactMessageRepository;
import com.example.backendstack.repository.ContentRepository;
import com.example.backendstack.repository.CourseRepository;
import com.example.backendstack.repository.InterviewQuestionRepository;
import com.example.backendstack.repository.LearningRepository;
import com.example.backendstack.repository.PaymentRepository;
import com.example.backendstack.repository.PinnedResourceRepository;
import com.example.backendstack.repository.PracticeDraftRepository;
import com.example.backendstack.repository.PracticeSolveRepository;
import com.example.backendstack.repository.PracticeTrackRepository;
import com.example.backendstack.repository.QuizQuestionRepository;
import com.example.backendstack.repository.QuizRepository;
import com.example.backendstack.repository.ResourceRepository;
import com.example.backendstack.repository.SessionDb;
import com.example.backendstack.repository.SubscriptionPlanRepository;
import com.example.backendstack.repository.UserBadgeRepository;
import com.example.backendstack.repository.UserOnboardingRepository;
import com.example.backendstack.repository.UserProfileRepository;
import com.example.backendstack.repository.UserRepository;
import com.example.backendstack.repository.UserSubscriptionRepository;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.Mockito.when;

/**
 * Shared base class for MockMvc security and contract tests running with mocked repositories
 * ({@code app.db.enabled=false}).
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(NoOpTransactionManagerConfig.class)
abstract class BaseApiIntegrationTest {

    @MockitoBean protected SessionDb sessionDb;
    @MockitoBean protected AuthCredentialsRepository authCredentials;
    @MockitoBean protected UserRepository userRepository;
    @MockitoBean protected UserProfileRepository userProfileRepository;
    @MockitoBean protected CourseRepository courseRepository;
    @MockitoBean protected AdminAuditLogRepository adminAuditLogRepository;
    @MockitoBean protected ContactMessageRepository contactMessageRepository;
    @MockitoBean protected SubscriptionPlanRepository subscriptionPlanRepository;
    @MockitoBean protected PaymentRepository paymentRepository;
    @MockitoBean protected UserSubscriptionRepository userSubscriptionRepository;
    @MockitoBean protected PracticeDraftRepository practiceDraftRepository;
    @MockitoBean protected PinnedResourceRepository pinnedResourceRepository;
    @MockitoBean protected PracticeSolveRepository practiceSolveRepository;
    @MockitoBean protected UserBadgeRepository userBadgeRepository;
    @MockitoBean protected UserOnboardingRepository userOnboardingRepository;
    @MockitoBean protected InterviewQuestionRepository interviewQuestionRepository;
    @MockitoBean protected PracticeTrackRepository practiceTrackRepository;
    @MockitoBean protected QuizRepository quizRepository;
    @MockitoBean protected QuizQuestionRepository quizQuestionRepository;
    @MockitoBean protected ResourceRepository resourceRepository;
    @MockitoBean protected CatalogRepository catalogRepository;
    @MockitoBean protected ContentRepository contentRepository;
    @MockitoBean protected LearningRepository learningRepository;

    protected void mockDbUser(UUID id, String email, String name, String role, List<String> permissions) {
        User user = new User();
        user.setId(id);
        user.setEmail(email);
        user.setName(name);
        user.setRole(role);
        user.setPermissions(permissions);
        user.setCreatedAt(Instant.now());
        when(userRepository.findCurrentActor()).thenReturn(Optional.of(user));
    }
}
