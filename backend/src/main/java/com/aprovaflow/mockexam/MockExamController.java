package com.aprovaflow.mockexam;

import com.aprovaflow.auth.CurrentUserId;
import com.aprovaflow.config.OpenApiConfig;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/mock-exams")
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH_SCHEME)
public class MockExamController {

    private final MockExamService mockExamService;

    public MockExamController(MockExamService mockExamService) {
        this.mockExamService = mockExamService;
    }

    @GetMapping
    public ResponseEntity<MockExamOverviewResponse> listOverview(
            @CurrentUserId UUID currentUserId,
            @RequestParam(required = false) UUID planId) {
        return ResponseEntity.ok(mockExamService.listOverview(currentUserId, planId));
    }

    @PostMapping
    public ResponseEntity<MockExamResponse> create(
            @CurrentUserId UUID currentUserId,
            @Valid @RequestBody SaveMockExamRequest request) {
        MockExamResponse created = mockExamService.create(currentUserId, request);
        return ResponseEntity
                .created(URI.create("/api/v1/mock-exams/" + created.id()))
                .body(created);
    }

    @PutMapping("/{mockExamId}")
    public ResponseEntity<MockExamResponse> update(
            @CurrentUserId UUID currentUserId,
            @PathVariable UUID mockExamId,
            @Valid @RequestBody SaveMockExamRequest request) {
        return ResponseEntity.ok(mockExamService.update(currentUserId, mockExamId, request));
    }

    @DeleteMapping("/{mockExamId}")
    public ResponseEntity<Void> delete(
            @CurrentUserId UUID currentUserId,
            @PathVariable UUID mockExamId) {
        mockExamService.delete(currentUserId, mockExamId);
        return ResponseEntity.noContent().build();
    }
}
