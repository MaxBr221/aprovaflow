package com.aprovaflow.study;

import com.aprovaflow.auth.CurrentUserId;
import com.aprovaflow.config.OpenApiConfig;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/reviews")
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH_SCHEME)
public class ReviewController {

    private final ReviewQueryService reviewQueryService;

    public ReviewController(ReviewQueryService reviewQueryService) {
        this.reviewQueryService = reviewQueryService;
    }

    @GetMapping
    public ResponseEntity<ReviewsResponse> list(
            @CurrentUserId UUID currentUserId,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "false") boolean dueToday) {
        return ResponseEntity.ok(reviewQueryService.list(currentUserId, status, dueToday));
    }
}
