package com.aprovaflow.billing;

import com.aprovaflow.auth.CurrentUserId;
import com.aprovaflow.config.OpenApiConfig;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/billing")
public class BillingController {

    private final BillingService billingService;

    public BillingController(BillingService billingService) {
        this.billingService = billingService;
    }

    @PostMapping("/checkout")
    @SecurityRequirement(name = OpenApiConfig.BEARER_AUTH_SCHEME)
    public ResponseEntity<CheckoutSessionResponse> startCheckout(
            @CurrentUserId UUID currentUserId) {
        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(billingService.startProCheckout(currentUserId));
    }

    @GetMapping("/subscription")
    @SecurityRequirement(name = OpenApiConfig.BEARER_AUTH_SCHEME)
    public ResponseEntity<SubscriptionResponse> getSubscription(
            @CurrentUserId UUID currentUserId) {
        return ResponseEntity.ok(billingService.getSubscription(currentUserId));
    }

    @PostMapping("/webhooks/stripe")
    public ResponseEntity<WebhookAckResponse> handleStripeWebhook(
            @RequestHeader(value = "Stripe-Signature", required = false) String signatureHeader,
            @RequestBody String rawPayload) {
        return ResponseEntity.ok(
                billingService.processStripeWebhook(signatureHeader, rawPayload));
    }
}
