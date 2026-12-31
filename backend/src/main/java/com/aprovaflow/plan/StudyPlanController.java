package com.aprovaflow.plan;

import com.aprovaflow.auth.CurrentUserId;
import com.aprovaflow.common.exception.BusinessRuleException;
import com.aprovaflow.config.OpenApiConfig;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import java.util.UUID;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/v1/plans")
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH_SCHEME)
public class StudyPlanController {

    private final StudyPlanService studyPlanService;
    private final StudyPlanTemplateService studyPlanTemplateService;
    private final StudyPlanMergeService studyPlanMergeService;
    private final StudyPlanAiExtractorService studyPlanAiExtractorService;
    private final StudyPlanImportService studyPlanImportService;

    public StudyPlanController(
            StudyPlanService studyPlanService,
            StudyPlanTemplateService studyPlanTemplateService,
            StudyPlanMergeService studyPlanMergeService,
            StudyPlanAiExtractorService studyPlanAiExtractorService,
            StudyPlanImportService studyPlanImportService) {
        this.studyPlanService = studyPlanService;
        this.studyPlanTemplateService = studyPlanTemplateService;
        this.studyPlanMergeService = studyPlanMergeService;
        this.studyPlanAiExtractorService = studyPlanAiExtractorService;
        this.studyPlanImportService = studyPlanImportService;
    }

    @PostMapping
    public ResponseEntity<StudyPlanResponse> create(
            @CurrentUserId UUID currentUserId,
            @Valid @RequestBody SaveStudyPlanRequest request) {
        StudyPlanResponse created = studyPlanService.create(currentUserId, request);
        return ResponseEntity
                .created(URI.create("/api/v1/plans/" + created.id()))
                .body(created);
    }

    @PostMapping("/templates/{type}")
    public ResponseEntity<StudyPlanResponse> createFromTemplate(
            @CurrentUserId UUID currentUserId,
            @PathVariable String type) {
        StudyPlanResponse created = studyPlanTemplateService.createFromTemplate(currentUserId, type);
        return ResponseEntity
                .created(URI.create("/api/v1/plans/" + created.id()))
                .body(created);
    }

    @PostMapping("/merge")
    public ResponseEntity<MergeStudyPlansResponse> merge(
            @CurrentUserId UUID currentUserId,
            @Valid @RequestBody MergeStudyPlansRequest request) {
        MergeStudyPlansResponse merged = studyPlanMergeService.merge(currentUserId, request);
        return ResponseEntity
                .created(URI.create("/api/v1/plans/" + merged.plan().id()))
                .body(merged);
    }

    @PostMapping(path = "/ai-extract", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ExtractedStudyPlanResponse> extractFromText(
            @CurrentUserId UUID currentUserId,
            @Valid @RequestBody ExtractStudyPlanTextRequest request) {
        return ResponseEntity.ok(studyPlanAiExtractorService.extractFromText(currentUserId, request.rawText()));
    }

    @PostMapping(path = "/ai-extract", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ExtractedStudyPlanResponse> extractFromMultipart(
            @CurrentUserId UUID currentUserId,
            @RequestParam(value = "file", required = false) MultipartFile file,
            @RequestParam(value = "rawText", required = false) String rawText) {
        boolean hasFilePart = file != null;
        boolean hasText = rawText != null && !rawText.isBlank();
        if (hasFilePart && hasText) {
            throw new BusinessRuleException("Envie apenas o arquivo PDF ou apenas o texto bruto do edital.");
        }
        if (hasFilePart) {
            return ResponseEntity.ok(studyPlanAiExtractorService.extractFromPdf(currentUserId, file));
        }
        if (hasText) {
            if (rawText.length() > 250_000) {
                throw new BusinessRuleException("O texto enviado excede o tamanho máximo suportado.");
            }
            return ResponseEntity.ok(studyPlanAiExtractorService.extractFromText(currentUserId, rawText));
        }
        throw new BusinessRuleException("Envie um arquivo PDF (.pdf) ou cole o texto do edital.");
    }

    @PostMapping("/import")
    public ResponseEntity<ImportedStudyPlanResponse> importDraft(
            @CurrentUserId UUID currentUserId,
            @Valid @RequestBody ImportStudyPlanRequest request) {
        ImportedStudyPlanResponse imported = studyPlanImportService.importDraft(currentUserId, request);
        return ResponseEntity
                .created(URI.create("/api/v1/plans/" + imported.plan().id()))
                .body(imported);
    }

    @GetMapping
    public ResponseEntity<List<StudyPlanResponse>> list(@CurrentUserId UUID currentUserId) {
        return ResponseEntity.ok(studyPlanService.list(currentUserId));
    }

    @GetMapping("/{planId}")
    public ResponseEntity<StudyPlanResponse> getById(
            @CurrentUserId UUID currentUserId,
            @PathVariable UUID planId) {
        return ResponseEntity.ok(studyPlanService.getById(currentUserId, planId));
    }

    @PutMapping("/{planId}")
    public ResponseEntity<StudyPlanResponse> update(
            @CurrentUserId UUID currentUserId,
            @PathVariable UUID planId,
            @Valid @RequestBody SaveStudyPlanRequest request) {
        return ResponseEntity.ok(studyPlanService.update(currentUserId, planId, request));
    }

    @PatchMapping("/{planId}/activate")
    public ResponseEntity<StudyPlanResponse> activate(
            @CurrentUserId UUID currentUserId,
            @PathVariable UUID planId) {
        return ResponseEntity.ok(studyPlanService.activate(currentUserId, planId));
    }

    @DeleteMapping("/{planId}")
    public ResponseEntity<Void> delete(
            @CurrentUserId UUID currentUserId,
            @PathVariable UUID planId) {
        studyPlanService.delete(currentUserId, planId);
        return ResponseEntity.noContent().build();
    }
}
