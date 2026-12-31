package com.aprovaflow.ai;

import com.aprovaflow.auth.CurrentUserId;
import com.aprovaflow.config.OpenApiConfig;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/ai")
@Tag(name = "IA", description = "Consulta de cota mensal e recursos sob demanda de IA")
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH_SCHEME)
public class AiController {

    private final AiQuotaService aiQuotaService;
    private final AiTacticalCopilotService aiTacticalCopilotService;
    private final AiCriticalTopicSummaryService aiCriticalTopicSummaryService;
    private final AiFlashcardGeneratorService aiFlashcardGeneratorService;
    private final AiMiniMockExamService aiMiniMockExamService;

    public AiController(
            AiQuotaService aiQuotaService,
            AiTacticalCopilotService aiTacticalCopilotService,
            AiCriticalTopicSummaryService aiCriticalTopicSummaryService,
            AiFlashcardGeneratorService aiFlashcardGeneratorService,
            AiMiniMockExamService aiMiniMockExamService) {
        this.aiQuotaService = aiQuotaService;
        this.aiTacticalCopilotService = aiTacticalCopilotService;
        this.aiCriticalTopicSummaryService = aiCriticalTopicSummaryService;
        this.aiFlashcardGeneratorService = aiFlashcardGeneratorService;
        this.aiMiniMockExamService = aiMiniMockExamService;
    }

    @GetMapping("/quota")
    public ResponseEntity<AiQuotaResponse> getQuota(@CurrentUserId UUID currentUserId) {
        return ResponseEntity.ok(aiQuotaService.getQuotaSummary(currentUserId));
    }

    @PostMapping("/tactical-plan")
    public ResponseEntity<TacticalPlanResponse> generateTacticalPlan(
            @CurrentUserId UUID currentUserId,
            @RequestParam(required = false) String range) {
        return ResponseEntity.ok(aiTacticalCopilotService.generatePlan(currentUserId, range));
    }

    @PostMapping("/critical-topics/{topicId}/summary")
    public ResponseEntity<CriticalTopicSummaryResponse> summarizeCriticalTopic(
            @CurrentUserId UUID currentUserId,
            @PathVariable UUID topicId) {
        return ResponseEntity.ok(aiCriticalTopicSummaryService.summarize(currentUserId, topicId));
    }

    @PostMapping("/flashcards/generate")
    public ResponseEntity<GenerateFlashcardsAiResponse> generateFlashcards(
            @CurrentUserId UUID currentUserId,
            @Valid @RequestBody GenerateFlashcardsAiRequest request) {
        return ResponseEntity.ok(aiFlashcardGeneratorService.generate(currentUserId, request));
    }

    @PostMapping("/mini-mock-exam/generate")
    public ResponseEntity<GenerateMiniMockExamAiResponse> generateMiniMockExam(
            @CurrentUserId UUID currentUserId,
            @Valid @RequestBody(required = false) GenerateMiniMockExamAiRequest request) {
        return ResponseEntity.ok(aiMiniMockExamService.generate(currentUserId, request));
    }
}
