package com.aprovaflow.study;

import com.aprovaflow.auth.CurrentUserId;
import com.aprovaflow.config.OpenApiConfig;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/reviews")
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH_SCHEME)
public class ReviewController {

    private final ReviewQueryService reviewQueryService;
    private final ManualReviewService manualReviewService;

    public ReviewController(
            ReviewQueryService reviewQueryService,
            ManualReviewService manualReviewService) {
        this.reviewQueryService = reviewQueryService;
        this.manualReviewService = manualReviewService;
    }

    @GetMapping
    public ResponseEntity<ReviewsResponse> list(
            @CurrentUserId UUID currentUserId,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "false") boolean dueToday) {
        return ResponseEntity.ok(reviewQueryService.list(currentUserId, status, dueToday));
    }

    @PostMapping
    public ResponseEntity<ReviewScheduleSummary> scheduleManual(
            @CurrentUserId UUID currentUserId,
            @Valid @RequestBody ScheduleManualReviewRequest request) {
        return ResponseEntity.ok(manualReviewService.schedule(currentUserId, request));
    }
}
