package com.aprovaflow.dashboard;

import com.aprovaflow.auth.CurrentUserId;
import com.aprovaflow.config.OpenApiConfig;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/dashboard")
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH_SCHEME)
public class DashboardTodayController {

    private final DashboardTodayService dashboardTodayService;

    public DashboardTodayController(DashboardTodayService dashboardTodayService) {
        this.dashboardTodayService = dashboardTodayService;
    }

    @GetMapping("/today")
    public ResponseEntity<DashboardTodayResponse> getToday(@CurrentUserId UUID currentUserId) {
        return ResponseEntity.ok(dashboardTodayService.getToday(currentUserId));
    }
}
