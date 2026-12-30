package com.aprovaflow.study;

import com.aprovaflow.auth.CurrentUserId;
import com.aprovaflow.config.OpenApiConfig;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/sessions")
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH_SCHEME)
public class StudySessionController {

    private final StudySessionService studySessionService;

    public StudySessionController(StudySessionService studySessionService) {
        this.studySessionService = studySessionService;
    }

    @PostMapping
    public ResponseEntity<RecordedStudySessionResponse> record(
            @CurrentUserId UUID currentUserId,
            @Valid @RequestBody RecordStudySessionRequest request) {
        RecordedStudySessionResponse recorded = studySessionService.record(currentUserId, request);
        return ResponseEntity
                .created(URI.create("/api/v1/sessions/" + recorded.session().id()))
                .body(recorded);
    }

    @GetMapping
    public ResponseEntity<List<StudySessionResponse>> list(@CurrentUserId UUID currentUserId) {
        return ResponseEntity.ok(studySessionService.list(currentUserId));
    }
}
