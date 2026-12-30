package com.aprovaflow.user;

import com.aprovaflow.auth.CurrentUserId;
import com.aprovaflow.auth.UserProfileResponse;
import com.aprovaflow.config.OpenApiConfig;
import com.aprovaflow.plan.StudyPlanRepository;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/users")
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH_SCHEME)
public class UserController {

    private final UserProfileService userProfileService;
    private final PlanLimitsPolicy planLimitsPolicy;
    private final StudyPlanRepository studyPlanRepository;

    public UserController(
            UserProfileService userProfileService,
            PlanLimitsPolicy planLimitsPolicy,
            StudyPlanRepository studyPlanRepository) {
        this.userProfileService = userProfileService;
        this.planLimitsPolicy = planLimitsPolicy;
        this.studyPlanRepository = studyPlanRepository;
    }

    @GetMapping("/me/entitlements")
    public ResponseEntity<PlanEntitlementsResponse> getMyEntitlements(
            @CurrentUserId UUID currentUserId) {
        long currentPlansCount = studyPlanRepository.countByUserId(currentUserId);
        return ResponseEntity.ok(
                planLimitsPolicy.buildEntitlements(currentUserId, currentPlansCount));
    }

    @PatchMapping("/me")
    public ResponseEntity<UserProfileResponse> updateMe(
            @CurrentUserId UUID currentUserId,
            @Valid @RequestBody UpdateUserProfileRequest request) {
        return ResponseEntity.ok(userProfileService.updateProfile(currentUserId, request));
    }
}
