package com.aprovaflow.study;

import com.aprovaflow.auth.CurrentUserId;
import com.aprovaflow.config.OpenApiConfig;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import java.util.UUID;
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

@RestController
@RequestMapping("/api/v1")
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH_SCHEME)
public class TopicErrorNoteController {

    private final TopicErrorNoteService topicErrorNoteService;

    public TopicErrorNoteController(TopicErrorNoteService topicErrorNoteService) {
        this.topicErrorNoteService = topicErrorNoteService;
    }

    @GetMapping("/topics/{topicId}/error-notes")
    public ResponseEntity<List<TopicErrorNoteResponse>> listByTopic(
            @CurrentUserId UUID currentUserId,
            @PathVariable UUID topicId) {
        return ResponseEntity.ok(topicErrorNoteService.listByTopic(currentUserId, topicId));
    }

    @PostMapping("/topics/{topicId}/error-notes")
    public ResponseEntity<TopicErrorNoteResponse> create(
            @CurrentUserId UUID currentUserId,
            @PathVariable UUID topicId,
            @Valid @RequestBody SaveTopicErrorNoteRequest request) {
        TopicErrorNoteResponse created = topicErrorNoteService.create(currentUserId, topicId, request);
        return ResponseEntity
                .created(URI.create("/api/v1/error-notes/" + created.id()))
                .body(created);
    }

    @GetMapping("/error-notes")
    public ResponseEntity<TopicErrorNotesOverviewResponse> listOverview(
            @CurrentUserId UUID currentUserId,
            @RequestParam(value = "topicId", required = false) UUID topicId,
            @RequestParam(value = "resolved", required = false) Boolean resolved,
            @RequestParam(value = "dueOnly", required = false) Boolean dueOnly) {
        return ResponseEntity.ok(
                topicErrorNoteService.listOverview(currentUserId, topicId, resolved, dueOnly));
    }

    @PutMapping("/error-notes/{noteId}")
    public ResponseEntity<TopicErrorNoteResponse> update(
            @CurrentUserId UUID currentUserId,
            @PathVariable UUID noteId,
            @Valid @RequestBody SaveTopicErrorNoteRequest request) {
        return ResponseEntity.ok(topicErrorNoteService.update(currentUserId, noteId, request));
    }

    @PostMapping("/error-notes/{noteId}/review")
    public ResponseEntity<TopicErrorNoteResponse> reviewFlashcard(
            @CurrentUserId UUID currentUserId,
            @PathVariable UUID noteId,
            @Valid @RequestBody ReviewFlashcardRequest request) {
        return ResponseEntity.ok(topicErrorNoteService.reviewFlashcard(currentUserId, noteId, request));
    }

    @PatchMapping("/error-notes/{noteId}/toggle-resolved")
    public ResponseEntity<TopicErrorNoteResponse> toggleResolved(
            @CurrentUserId UUID currentUserId,
            @PathVariable UUID noteId) {
        return ResponseEntity.ok(topicErrorNoteService.toggleResolved(currentUserId, noteId));
    }

    @DeleteMapping("/error-notes/{noteId}")
    public ResponseEntity<Void> delete(
            @CurrentUserId UUID currentUserId,
            @PathVariable UUID noteId) {
        topicErrorNoteService.delete(currentUserId, noteId);
        return ResponseEntity.noContent().build();
    }
}
