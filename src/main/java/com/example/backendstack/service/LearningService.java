package com.example.backendstack.service;

import lombok.RequiredArgsConstructor;
import com.example.backendstack.dto.LearningDtos.ContactRequest;
import com.example.backendstack.dto.LearningDtos.DraftResponse;
import com.example.backendstack.dto.LearningDtos.DraftVersionResponse;
import com.example.backendstack.dto.LearningDtos.ImportGuestRequest;
import com.example.backendstack.dto.LearningDtos.ImportGuestResponse;
import com.example.backendstack.dto.LearningDtos.InterviewAnswerRequest;
import com.example.backendstack.dto.LearningDtos.LearningStateResponse;
import com.example.backendstack.dto.LearningDtos.LessonRefRequest;
import com.example.backendstack.dto.LearningDtos.PasswordChangeRequest;
import com.example.backendstack.dto.LearningDtos.PracticeAttemptRequest;
import com.example.backendstack.dto.LearningDtos.QuizSubmitRequest;
import com.example.backendstack.dto.LearningDtos.QuizSubmitResponse;
import com.example.backendstack.dto.LearningDtos.SaveDraftRequest;
import com.example.backendstack.dto.LearningDtos.SaveListRequest;
import com.example.backendstack.dto.LearningDtos.ThemeUpdateRequest;
import com.example.backendstack.entity.ContactMessage;
import com.example.backendstack.entity.QuizQuestion;
import com.example.backendstack.exception.ApiException;
import com.example.backendstack.mapper.LearningMapper;
import com.example.backendstack.dto.InterviewerPersonality;
import com.example.backendstack.repository.ContactMessageRepository;
import com.example.backendstack.repository.InterviewSessionRepository;
import com.example.backendstack.repository.LearningRepository;
import com.example.backendstack.repository.PracticeDraftRepository;
import com.example.backendstack.repository.QuizQuestionRepository;
import com.example.backendstack.repository.UserRepository;
import com.example.backendstack.util.ValidationUtil;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Business logic for learner state, progress tracking, practice drafts/attempts,
 * quizzes, voice interview logging, password changes, and contact submissions.
 */
@Service
@RequiredArgsConstructor
public class LearningService {

    private static final Pattern KEY_RX = Pattern.compile("^[a-zA-Z0-9_-]{1,160}$");
    private static final Pattern SLUG_RX = Pattern.compile("^[a-z0-9-]{1,160}$");
    private static final Pattern EMAIL_RX = Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$");

    private static final Map<String, ListSpec> LIST_SPECS = Map.of(
            "pins", new ListSpec("pinned_resources", "resource_id", "resources"),
            "solved", new ListSpec("practice_solves", "problem_id", "practice_problems")
    );

    private final LearningRepository learningRepository;
    private final ContactMessageRepository contactMessageRepository;
    private final PracticeDraftRepository practiceDraftRepository;
    private final QuizQuestionRepository quizQuestionRepository;
    private final UserRepository userRepository;
    private final LearningMapper learningMapper;
    private final PasswordEncoder passwordEncoder;
    private final InterviewSessionRepository interviewSessionRepository;
    private final InterviewerPersonalityRegistry personalityRegistry;
    private final VoiceEngineService voiceEngine;

    @Transactional
    public Map<String, Object> submitContact(ContactRequest request) {
        String firstName = request.firstName();
        String lastName = request.lastName() == null ? "" : request.lastName();
        String email = request.email();
        String institution = request.institution() == null ? "" : request.institution();
        String message = request.message();

        ValidationUtil.require(validText(firstName, 100) && !firstName.trim().isEmpty()
                && validText(lastName, 100)
                && validText(email, 255) && EMAIL_RX.matcher(email.trim()).matches()
                && validText(institution, 200)
                && validText(message, 5000) && !message.trim().isEmpty(),
                "Check your name, email and message.");

        ContactMessage entity = new ContactMessage();
        entity.setFirstName(firstName.trim());
        entity.setLastName(lastName.trim().isEmpty() ? null : lastName.trim());
        entity.setEmail(email.trim());
        entity.setInstitution(institution.trim().isEmpty() ? null : institution.trim());
        entity.setMessage(message.trim());
        contactMessageRepository.save(entity);
        return Map.of();
    }

    @Transactional(readOnly = true)
    public LearningStateResponse getState(UUID userId) {
        Map<String, Object> row = learningRepository.findLearnerState(userId)
                .orElseThrow(() -> ApiException.serviceUnavailable("Could not access your data. Please try again."));
        return learningMapper.toLearningStateResponse(row);
    }

    public ImportGuestResponse importGuest(UUID userId, ImportGuestRequest request) {
        List<String> lessons = requireStringList(request.lessons());
        List<String> pins = requireStringList(request.pins());
        List<String> solved = requireStringList(request.solved());

        int added = learningRepository.importGuestProgress(userId, lessons, pins, solved);
        return new ImportGuestResponse(added);
    }

    @Transactional
    public Map<String, Object> changePassword(PasswordChangeRequest request) {
        String current = request.current();
        String replacement = request.replacement();

        ValidationUtil.require(current != null && replacement != null
                && !current.equals(replacement)
                && replacement.length() >= 8
                && replacement.getBytes(StandardCharsets.UTF_8).length <= 72,
                "Use a different password of at least 8 characters and at most 72 bytes.");

        String existingHash = userRepository.findCurrentPasswordHash().orElse(null);
        if (existingHash == null || !passwordEncoder.matches(current, existingHash)) {
            throw ApiException.forbidden("Current password is incorrect.");
        }
        String nextHash = passwordEncoder.encode(replacement);
        if (!Boolean.TRUE.equals(userRepository.changePassword(existingHash, nextHash))) {
            throw ApiException.conflict("Account changed. Sign in again.");
        }
        return Map.of();
    }

    public Map<String, Object> completeLesson(UUID userId, LessonRefRequest request) {
        ValidationUtil.require(validKey(request.course()) && validKey(request.lesson()), "Invalid request.");
        if (!learningRepository.completeLesson(userId, request.course(), request.lesson())) {
            throw ApiException.notFound("Lesson not found.");
        }
        return Map.of();
    }

    public Map<String, Object> saveListItem(UUID userId, String listName, String itemId, SaveListRequest request) {
        ListSpec spec = LIST_SPECS.get(listName);
        Boolean saved = request.saved();
        ValidationUtil.require(spec != null && validKey(itemId) && saved != null, "Invalid request.");

        if (!saved) {
            learningRepository.deleteListItem(spec.table(), spec.column(), userId, itemId);
            return Map.of();
        }
        boolean found = learningRepository.insertListItem(
                spec.table(), spec.column(), spec.catalog(), "solved".equals(listName), userId, itemId);
        if (!found) {
            throw ApiException.notFound("Item not found.");
        }
        return Map.of();
    }

    public Map<String, Object> updateTheme(UUID userId, ThemeUpdateRequest request) {
        ValidationUtil.require(request.darkMode() != null, "Invalid request.");
        learningRepository.upsertDarkMode(userId, request.darkMode());
        return Map.of();
    }

    @Transactional(readOnly = true)
    public DraftResponse getDraft(UUID userId, String problemId) {
        ValidationUtil.require(validKey(problemId), "Invalid request.");
        return practiceDraftRepository.findByIdUserIdAndIdProblemId(userId, problemId)
                .map(draft -> new DraftResponse(draft.getCode(), draft.getLockVersion()))
                .orElse(new DraftResponse(null, 0));
    }

    public DraftVersionResponse saveDraft(UUID userId, String problemId, SaveDraftRequest request) {
        ValidationUtil.require(validKey(problemId) && request.version() != null && request.version() >= 0, "Invalid request.");
        String code = request.code();
        ValidationUtil.require(code != null && !code.contains("\0") && code.getBytes(StandardCharsets.UTF_8).length <= 65536,
                "Draft must be text up to 64 KB.");

        int nextVersion = learningRepository.saveDraft(userId, problemId, code, request.version())
                .orElseThrow(() -> ApiException.conflict("Draft changed elsewhere or exercise unavailable. Copy your code before reloading."));
        return new DraftVersionResponse(nextVersion);
    }

    public Map<String, Object> recordAttempt(UUID userId, String problemId, PracticeAttemptRequest request) {
        ValidationUtil.require(validKey(problemId), "Invalid request.");
        UUID requestId = ValidationUtil.parseUuid(request.requestId());
        Integer revision = request.revision();
        String mode = request.mode();
        Integer duration = request.duration();
        String interruption = request.interruption();
        List<String> statuses = request.statuses();

        ValidationUtil.require(requestId != null && revision != null && revision > 0, "Invalid request.");
        ValidationUtil.require(mode != null && Set.of("run", "submit").contains(mode)
                && duration != null && duration >= 0, "Invalid request.");
        ValidationUtil.require(statuses != null
                && statuses.stream().allMatch(s -> s != null && Set.of("passed", "failed", "error").contains(s)),
                "Invalid request.");
        ValidationUtil.require(interruption == null
                || (Set.of("error", "stopped", "timeout").contains(interruption) && statuses.isEmpty()),
                "Invalid request.");

        String outcome = interruption != null ? interruption
                : statuses.contains("error") ? "error"
                : statuses.contains("failed") ? "failed" : "passed";

        boolean recorded = learningRepository.recordAttempt(
                userId, problemId, revision, requestId, mode, outcome, duration, statuses, interruption != null);
        ValidationUtil.require(recorded, "Check the exercise revision and case count.");
        return Map.of();
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> listQuizzes(UUID userId) {
        return learningRepository.findPublishedQuizzes(userId);
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> getQuizQuestions(String quizIdRaw) {
        UUID quizId = ValidationUtil.parseUuid(quizIdRaw);
        ValidationUtil.require(quizId != null, "Invalid request.");

        List<QuizQuestion> questions = quizQuestionRepository.findPublishedQuestionsByQuizId(quizId);
        if (questions.isEmpty()) {
            throw ApiException.notFound("Quiz unavailable.");
        }
        return questions.stream().map(q -> {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("position", q.getId().getPosition());
            item.put("prompt", q.getPrompt());
            item.put("options", q.getOptions());
            return item;
        }).toList();
    }

    public QuizSubmitResponse submitQuiz(String quizIdRaw, QuizSubmitRequest request) {
        UUID quizId = ValidationUtil.parseUuid(quizIdRaw);
        List<Integer> choices = request.choices();
        ValidationUtil.require(quizId != null && choices != null && !choices.isEmpty() && choices.size() <= 100,
                "Invalid request.");
        ValidationUtil.require(choices.stream().allMatch(c -> c != null && c >= 0 && c < 100), "Invalid request.");

        List<Map<String, Object>> review = learningRepository.submitQuiz(quizId, choices);
        ValidationUtil.require(!review.isEmpty(), "Check your answers or reload the quiz.");

        long score = review.stream()
                .filter(row -> {
                    int pos = ((Number) row.get("position")).intValue();
                    int correct = ((Number) row.get("correct")).intValue();
                    return pos >= 1 && pos <= choices.size() && choices.get(pos - 1) == correct;
                })
                .count();
        return new QuizSubmitResponse(review, score);
    }

    public Map<String, Object> visitLesson(UUID userId, LessonRefRequest request) {
        ValidationUtil.require(request.course() != null && SLUG_RX.matcher(request.course()).matches()
                && request.lesson() != null && SLUG_RX.matcher(request.lesson()).matches(), "Invalid request.");
        learningRepository.recordLessonVisit(userId, request.course(), request.lesson());
        return Map.of();
    }

    public Map<String, Object> saveInterviewAnswer(UUID userId, InterviewAnswerRequest request) {
        UUID questionId = ValidationUtil.parseUuid(request.questionId());
        String answer = request.answer();
        ValidationUtil.require(questionId != null && answer != null && !answer.trim().isEmpty()
                && answer.length() <= 12000 && !answer.contains("\0"), "Invalid request.");

        UUID sessionId = ValidationUtil.parseUuid(request.sessionId());
        InterviewerPersonality personality = personalityRegistry.resolveOrDefault(request.personalityId());
        String resolvedVoice = voiceEngine.resolveOpenAiVoice(personality, null);
        Integer score = request.score() != null ? Math.max(0, Math.min(100, request.score())) : null;
        String feedback = ValidationUtil.truncate(
                request.feedback() != null ? request.feedback().trim() : null, 2000);

        int rows = interviewSessionRepository.saveVoiceAnswerWithPersonality(
                userId,
                questionId,
                sessionId,
                answer.trim(),
                score,
                feedback,
                "saved",
                personality,
                resolvedVoice
        );
        if (rows == 0) {
            throw ApiException.notFound("Question not found.");
        }
        return Map.of("personalityId", personality.id());
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> listInterviewAnswers(UUID userId) {
        return interviewSessionRepository.findRecentVoiceAnswers(userId);
    }

    private static List<String> requireStringList(List<String> list) {
        ValidationUtil.require(list != null && list.size() <= 1000, "Invalid request.");
        for (String item : list) {
            ValidationUtil.require(item != null && item.length() <= 321 && !item.contains("\0"), "Invalid request.");
        }
        return list;
    }

    private static boolean validText(String value, int maxLen) {
        return value != null && value.length() <= maxLen && !value.contains("\0");
    }

    private static boolean validKey(String value) {
        return value != null && KEY_RX.matcher(value).matches();
    }

    private record ListSpec(String table, String column, String catalog) {
    }
}
