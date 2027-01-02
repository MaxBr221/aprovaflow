package com.aprovaflow.support;

import com.aprovaflow.auth.CurrentUserId;
import com.aprovaflow.auth.CurrentUserIdArgumentResolver;
import com.aprovaflow.config.OpenApiConfig;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/support")
public class SupportTicketController {

    private final SupportTicketService supportTicketService;

    public SupportTicketController(SupportTicketService supportTicketService) {
        this.supportTicketService = supportTicketService;
    }

    @PostMapping("/tickets")
    public ResponseEntity<SupportTicketResponse> createTicket(
            Authentication authentication,
            @Valid @RequestBody CreateSupportTicketRequest request) {
        Optional<UUID> authenticatedUserId =
                CurrentUserIdArgumentResolver.resolveOptionalUserId(authentication);
        SupportTicketResponse created =
                supportTicketService.createTicket(authenticatedUserId, request);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @GetMapping("/tickets/me")
    @SecurityRequirement(name = OpenApiConfig.BEARER_AUTH_SCHEME)
    public ResponseEntity<List<SupportTicketResponse>> listMyTickets(
            @CurrentUserId UUID currentUserId) {
        return ResponseEntity.ok(supportTicketService.listMyTickets(currentUserId));
    }
}
