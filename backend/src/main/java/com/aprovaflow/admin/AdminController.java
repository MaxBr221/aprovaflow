package com.aprovaflow.admin;

import com.aprovaflow.auth.CurrentUserId;
import com.aprovaflow.config.OpenApiConfig;
import com.aprovaflow.support.SupportTicketResponse;
import com.aprovaflow.support.SupportTicketStatus;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin")
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH_SCHEME)
public class AdminController {

    private final AdminService adminService;

    public AdminController(AdminService adminService) {
        this.adminService = adminService;
    }

    @GetMapping("/overview")
    public ResponseEntity<AdminOverviewResponse> getOverview(@CurrentUserId UUID currentUserId) {
        return ResponseEntity.ok(adminService.getOverview(currentUserId));
    }

    @GetMapping("/tickets")
    public ResponseEntity<List<SupportTicketResponse>> listTickets(
            @CurrentUserId UUID currentUserId,
            @RequestParam(required = false) SupportTicketStatus status) {
        return ResponseEntity.ok(adminService.listTickets(currentUserId, status));
    }

    @PostMapping("/tickets/{ticketId}/reply")
    public ResponseEntity<SupportTicketResponse> replyToTicket(
            @CurrentUserId UUID currentUserId,
            @PathVariable UUID ticketId,
            @Valid @RequestBody AdminReplyTicketRequest request) {
        return ResponseEntity.ok(adminService.replyToTicket(currentUserId, ticketId, request));
    }

    @GetMapping("/users")
    public ResponseEntity<List<AdminUserResponse>> listUsers(
            @CurrentUserId UUID currentUserId,
            @RequestParam(required = false, defaultValue = "") String search) {
        return ResponseEntity.ok(adminService.listUsers(currentUserId, search));
    }

    @PostMapping("/users/{targetUserId}/courtesy-pro")
    public ResponseEntity<AdminUserResponse> applyCourtesyPro(
            @CurrentUserId UUID currentUserId,
            @PathVariable UUID targetUserId,
            @Valid @RequestBody AdminCourtesyProRequest request) {
        return ResponseEntity.ok(
                adminService.applyCourtesyAction(currentUserId, targetUserId, request));
    }
}
