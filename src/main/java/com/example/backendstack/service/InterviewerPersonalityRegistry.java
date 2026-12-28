package com.example.backendstack.service;

import com.example.backendstack.config.AppProperties;
import com.example.backendstack.dto.InterviewerPersonality;
import com.example.backendstack.dto.InterviewerPersonalityDtos.InterviewerPersonalityPublicDto;
import com.example.backendstack.dto.InterviewerPersonalityDtos.PersonalityCatalogResponse;
import com.example.backendstack.dto.InterviewerPersonalityDtos.VoiceProfileResponse;
import com.example.backendstack.exception.ApiException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.core.io.ResourceLoader;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Extensible registry of {@link InterviewerPersonality} presets loaded from configuration
 * ({@code classpath:personalities/interviewer-personalities.json} plus optional external overrides).
 * New personalities can be added without modifying the interview or evaluation engines.
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class InterviewerPersonalityRegistry {

    public static final String DEFAULT_PERSONALITY_ID = "friendly_conversational";
    private static final String CLASSPATH_CATALOG = "personalities/interviewer-personalities.json";

    private static final Map<String, String> LEGACY_ALIASES = Map.of(
            "warm", "friendly_conversational",
            "breeze", "friendly_conversational",
            "friendly", "friendly_conversational",
            "strict", "strict_technical",
            "mentor", "friendly_mentor",
            "pro", "professional"
    );

    private final ObjectMapper objectMapper;
    private final AppProperties properties;
    private final ResourceLoader resourceLoader;

    private volatile Map<String, InterviewerPersonality> registry = Map.of();
    private volatile String defaultId = DEFAULT_PERSONALITY_ID;

    @PostConstruct
    void loadCatalog() {
        Map<String, InterviewerPersonality> loaded = new LinkedHashMap<>();
        loadIntoMap(new ClassPathResource(CLASSPATH_CATALOG), loaded, true);

        String externalLocation = properties.interview() != null
                ? properties.interview().personalitiesLocation() : null;
        if (externalLocation != null && !externalLocation.isBlank()) {
            Resource extra = resourceLoader.getResource(externalLocation.trim());
            if (extra.exists() && extra.isReadable()) {
                loadIntoMap(extra, loaded, false);
            } else {
                log.warn("Configured external personalities location not readable: {}", externalLocation);
            }
        }

        if (loaded.isEmpty()) {
            throw new IllegalStateException("No interviewer personalities loaded from " + CLASSPATH_CATALOG);
        }

        String resolvedDefault = loaded.values().stream()
                .filter(InterviewerPersonality::isDefault)
                .map(InterviewerPersonality::id)
                .findFirst()
                .orElseGet(() -> loaded.containsKey(DEFAULT_PERSONALITY_ID)
                        ? DEFAULT_PERSONALITY_ID
                        : loaded.keySet().iterator().next());

        this.registry = Collections.unmodifiableMap(loaded);
        this.defaultId = resolvedDefault;
        log.info("Loaded {} interviewer personalities (default='{}')", registry.size(), defaultId);
    }

    public List<InterviewerPersonality> getAll() {
        ensureLoaded();
        return List.copyOf(registry.values());
    }

    public InterviewerPersonality getDefault() {
        ensureLoaded();
        return registry.get(defaultId);
    }

    public Optional<InterviewerPersonality> findById(String rawId) {
        ensureLoaded();
        String normalized = normalizeKey(rawId);
        if (normalized == null) {
            return Optional.empty();
        }
        String canonical = LEGACY_ALIASES.getOrDefault(normalized, normalized);
        return Optional.ofNullable(registry.get(canonical));
    }

    public InterviewerPersonality requireById(String rawId) {
        return findById(rawId)
                .orElseThrow(() -> ApiException.badRequest("Unknown interviewer personality: " + rawId));
    }

    /**
     * Resolves the requested personality ID or legacy alias, falling back to the default
     * when blank/null, and rejecting unknown non-empty IDs with HTTP 400.
     */
    public InterviewerPersonality resolveOrDefault(String rawId) {
        ensureLoaded();
        if (rawId == null || rawId.isBlank()) {
            return getDefault();
        }
        return requireById(rawId);
    }

    public PersonalityCatalogResponse getPublicCatalog() {
        ensureLoaded();
        List<InterviewerPersonalityPublicDto> items = registry.values().stream()
                .map(this::toPublicDto)
                .toList();
        return new PersonalityCatalogResponse(defaultId, items);
    }

    public InterviewerPersonalityPublicDto toPublicDto(InterviewerPersonality p) {
        var vc = p.voiceCharacteristics();
        String openAiVoice = vc != null ? vc.resolveVoiceForProvider("openai", "verse") : "verse";
        VoiceProfileResponse voiceProfile = new VoiceProfileResponse(
                vc != null ? vc.toneDescription() : "",
                vc != null ? vc.previewSampleText() : "",
                vc != null ? vc.defaultVoiceProvider() : "openai",
                vc != null && vc.providerVoices() != null ? vc.providerVoices() : Map.of("openai", openAiVoice),
                openAiVoice,
                vc != null ? vc.pitch() : 1.0,
                p.speakingSpeed(),
                p.speakingSpeedLabel()
        );

        String greetingTemplate = p.coachingPhrasing() != null
                ? p.coachingPhrasing().openingPrefix() + " {category}: {question}"
                : "{category}: {question}";
        String debriefPrefix = p.coachingPhrasing() != null && p.coachingPhrasing().debriefIntroPrefix() != null
                ? p.coachingPhrasing().debriefIntroPrefix()
                : "Session complete.";

        return new InterviewerPersonalityPublicDto(
                p.id(),
                p.name(),
                p.tagline(),
                p.description(),
                p.characteristics() != null ? p.characteristics() : List.of(),
                p.communicationStyle(),
                voiceProfile,
                p.speakingSpeed(),
                p.speakingSpeedLabel(),
                p.formalityLevel(),
                p.emotionalExpressiveness(),
                p.humourLevel(),
                p.conversationBehaviour() != null ? p.conversationBehaviour() : List.of(),
                p.interviewBehaviour() != null ? p.interviewBehaviour() : List.of(),
                greetingTemplate,
                debriefPrefix,
                p.id().equals(defaultId)
        );
    }

    private void ensureLoaded() {
        if (registry.isEmpty()) {
            synchronized (this) {
                if (registry.isEmpty()) {
                    loadCatalog();
                }
            }
        }
    }

    private void loadIntoMap(Resource resource, Map<String, InterviewerPersonality> target, boolean required) {
        try (InputStream in = resource.getInputStream()) {
            List<InterviewerPersonality> entries = objectMapper.readValue(in, new TypeReference<>() {});
            for (InterviewerPersonality entry : entries) {
                validateEntry(entry);
                target.put(normalizeKey(entry.id()), entry);
            }
        } catch (IOException ex) {
            if (required) {
                throw new IllegalStateException("Failed to load interviewer personality catalog", ex);
            }
            log.warn("Could not read optional external personalities file: {}", ex.getMessage());
        }
    }

    private static void validateEntry(InterviewerPersonality entry) {
        if (entry == null || entry.id() == null || entry.id().isBlank()
                || entry.name() == null || entry.name().isBlank()
                || entry.systemPromptInstructions() == null || entry.systemPromptInstructions().isBlank()) {
            throw new IllegalStateException("Invalid interviewer personality entry missing id, name, or systemPromptInstructions");
        }
    }

    private static String normalizeKey(String raw) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.trim().toLowerCase(Locale.ROOT);
        return trimmed.isEmpty() ? null : trimmed;
    }
}
