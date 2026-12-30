package com.aprovaflow.plan;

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
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/plans/{planId}/subjects")
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH_SCHEME)
public class SubjectController {

    private final SubjectService subjectService;

    public SubjectController(SubjectService subjectService) {
        this.subjectService = subjectService;
    }

    @PostMapping
    public ResponseEntity<SubjectResponse> create(
            @CurrentUserId UUID currentUserId,
            @PathVariable UUID planId,
            @Valid @RequestBody SaveSubjectRequest request) {
        SubjectResponse created = subjectService.create(currentUserId, planId, request);
        return ResponseEntity
                .created(URI.create("/api/v1/plans/" + planId + "/subjects/" + created.id()))
                .body(created);
    }

    @GetMapping
    public ResponseEntity<List<SubjectResponse>> list(
            @CurrentUserId UUID currentUserId,
            @PathVariable UUID planId) {
        return ResponseEntity.ok(subjectService.list(currentUserId, planId));
    }

    @GetMapping("/{subjectId}")
    public ResponseEntity<SubjectResponse> getById(
            @CurrentUserId UUID currentUserId,
            @PathVariable UUID planId,
            @PathVariable UUID subjectId) {
        return ResponseEntity.ok(subjectService.getById(currentUserId, planId, subjectId));
    }

    @PutMapping("/{subjectId}")
    public ResponseEntity<SubjectResponse> update(
            @CurrentUserId UUID currentUserId,
            @PathVariable UUID planId,
            @PathVariable UUID subjectId,
            @Valid @RequestBody SaveSubjectRequest request) {
        return ResponseEntity.ok(subjectService.update(currentUserId, planId, subjectId, request));
    }

    @PatchMapping("/reorder")
    public ResponseEntity<List<SubjectResponse>> reorder(
            @CurrentUserId UUID currentUserId,
            @PathVariable UUID planId,
            @Valid @RequestBody ReorderSubjectsRequest request) {
        return ResponseEntity.ok(subjectService.reorder(currentUserId, planId, request));
    }

    @DeleteMapping("/{subjectId}")
    public ResponseEntity<Void> delete(
            @CurrentUserId UUID currentUserId,
            @PathVariable UUID planId,
            @PathVariable UUID subjectId) {
        subjectService.delete(currentUserId, planId, subjectId);
        return ResponseEntity.noContent().build();
    }
}
