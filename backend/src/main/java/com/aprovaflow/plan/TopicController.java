package com.aprovaflow.plan;

import com.aprovaflow.auth.CurrentUserId;
import com.aprovaflow.config.OpenApiConfig;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/subjects/{subjectId}/topics")
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH_SCHEME)
public class TopicController {

    private final TopicService topicService;

    public TopicController(TopicService topicService) {
        this.topicService = topicService;
    }

    @PostMapping
    public ResponseEntity<TopicResponse> create(
            @CurrentUserId UUID currentUserId,
            @PathVariable UUID subjectId,
            @Valid @RequestBody SaveTopicRequest request) {
        TopicResponse created = topicService.create(currentUserId, subjectId, request);
        return ResponseEntity
                .created(URI.create("/api/v1/subjects/" + subjectId + "/topics/" + created.id()))
                .body(created);
    }

    @PostMapping("/bulk")
    public ResponseEntity<List<TopicResponse>> createBulk(
            @CurrentUserId UUID currentUserId,
            @PathVariable UUID subjectId,
            @Valid @RequestBody BulkCreateTopicsRequest request) {
        List<TopicResponse> created = topicService.createBulk(currentUserId, subjectId, request);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @GetMapping
    public ResponseEntity<List<TopicResponse>> list(
            @CurrentUserId UUID currentUserId,
            @PathVariable UUID subjectId) {
        return ResponseEntity.ok(topicService.list(currentUserId, subjectId));
    }

    @GetMapping("/{topicId}")
    public ResponseEntity<TopicResponse> getById(
            @CurrentUserId UUID currentUserId,
            @PathVariable UUID subjectId,
            @PathVariable UUID topicId) {
        return ResponseEntity.ok(topicService.getById(currentUserId, subjectId, topicId));
    }

    @PutMapping("/{topicId}")
    public ResponseEntity<TopicResponse> update(
            @CurrentUserId UUID currentUserId,
            @PathVariable UUID subjectId,
            @PathVariable UUID topicId,
            @Valid @RequestBody SaveTopicRequest request) {
        return ResponseEntity.ok(topicService.update(currentUserId, subjectId, topicId, request));
    }

    @PatchMapping("/{topicId}/toggle-complete")
    public ResponseEntity<TopicResponse> toggleComplete(
            @CurrentUserId UUID currentUserId,
            @PathVariable UUID subjectId,
            @PathVariable UUID topicId) {
        return ResponseEntity.ok(topicService.toggleComplete(currentUserId, subjectId, topicId));
    }

    @DeleteMapping("/{topicId}")
    public ResponseEntity<Void> delete(
            @CurrentUserId UUID currentUserId,
            @PathVariable UUID subjectId,
            @PathVariable UUID topicId) {
        topicService.delete(currentUserId, subjectId, topicId);
        return ResponseEntity.noContent().build();
    }
}
