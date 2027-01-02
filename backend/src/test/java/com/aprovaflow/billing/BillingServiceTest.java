package com.aprovaflow.billing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.aprovaflow.common.exception.BusinessRuleException;
import com.aprovaflow.user.PlanType;
import com.aprovaflow.user.User;
import com.aprovaflow.user.UserRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
class BillingServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-29T18:10:00Z");
    private static final String BCRYPT_HASH =
            "$2a$10$N9qo8uLOickgx2ZMRZoMyeIjZAgcfl7p92ldGxad68LJZdL17lhWy";

    private final UserRepository userRepository = mock(UserRepository.class);
    private final SubscriptionRepository subscriptionRepository = mock(SubscriptionRepository.class);
    private final BillingWebhookEventRepository webhookEventRepository =
            mock(BillingWebhookEventRepository.class);
    private final StripeGatewayClient stripeGatewayClient = mock(StripeGatewayClient.class);
    private final StripeWebhookVerifier webhookVerifier = mock(StripeWebhookVerifier.class);
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);

    private final BillingService service = new BillingService(
            userRepository,
            subscriptionRepository,
            webhookEventRepository,
            stripeGatewayClient,
            webhookVerifier,
            objectMapper,
            clock);

    @Test
    void createsCheckoutSessionForFreeUserAndRejectsAlreadyProUser() {
        User freeUser = User.createLocal("Ana", "ana@example.com", BCRYPT_HASH, NOW.minusSeconds(60));
        when(userRepository.findById(freeUser.getId())).thenReturn(Optional.of(freeUser));
        when(subscriptionRepository.findByUserId(freeUser.getId())).thenReturn(Optional.empty());
        when(stripeGatewayClient.createProCheckoutSession(
                freeUser.getId(), "ana@example.com", null, BillingCycle.ANNUAL))
                .thenReturn(new CheckoutSessionResponse(
                        "cs_test_123",
                        "https://checkout.stripe.com/c/pay/cs_test_123"));
        when(stripeGatewayClient.createProCheckoutSession(
                freeUser.getId(), "ana@example.com", null, BillingCycle.MONTHLY))
                .thenReturn(new CheckoutSessionResponse(
                        "cs_test_monthly",
                        "https://checkout.stripe.com/c/pay/cs_test_monthly"));
        when(subscriptionRepository.saveAndFlush(any(Subscription.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        CheckoutSessionResponse checkout = service.startProCheckout(freeUser.getId());

        assertThat(checkout.sessionId()).isEqualTo("cs_test_123");
        assertThat(checkout.checkoutUrl()).isEqualTo("https://checkout.stripe.com/c/pay/cs_test_123");
        verify(subscriptionRepository).saveAndFlush(any(Subscription.class));

        CheckoutSessionResponse monthlyCheckout =
                service.startProCheckout(freeUser.getId(), BillingCycle.MONTHLY);
        assertThat(monthlyCheckout.sessionId()).isEqualTo("cs_test_monthly");

        // Usuário já PRO não inicia novo checkout duplicado
        freeUser.updatePlanType(PlanType.PRO, NOW);
        assertThatThrownBy(() -> service.startProCheckout(freeUser.getId()))
                .isInstanceOf(BusinessRuleException.class);
    }

    @Test
    void createsCustomerPortalSessionForLinkedStripeCustomerAndRejectsMissingCustomer() {
        User user = User.createLocal("Ana", "ana@example.com", BCRYPT_HASH, NOW.minusSeconds(120));
        user.updatePlanType(PlanType.PRO, NOW.minusSeconds(60));
        Subscription activeSub = Subscription.activeFromWebhook(
                user.getId(),
                BillingGateway.STRIPE,
                "cus_portal_123",
                "sub_portal_123",
                "cs_123",
                NOW.plusSeconds(86400),
                NOW.minusSeconds(60));

        when(userRepository.findById(user.getId())).thenReturn(Optional.of(user));
        when(subscriptionRepository.findByUserId(user.getId())).thenReturn(Optional.of(activeSub));
        when(stripeGatewayClient.createBillingPortalSession("cus_portal_123"))
                .thenReturn(new CustomerPortalSessionResponse(
                        "bps_123",
                        "https://billing.stripe.com/p/session/bps_123"));

        CustomerPortalSessionResponse portal = service.createCustomerPortalSession(user.getId());

        assertThat(portal.sessionId()).isEqualTo("bps_123");
        assertThat(portal.portalUrl()).isEqualTo("https://billing.stripe.com/p/session/bps_123");

        UUID manualUserId = UUID.randomUUID();
        User manualPro = User.createLocal("Manual", "manual@example.com", BCRYPT_HASH, NOW.minusSeconds(120));
        manualPro.updatePlanType(PlanType.PRO, NOW.minusSeconds(60));
        when(userRepository.findById(manualUserId)).thenReturn(Optional.of(manualPro));
        when(subscriptionRepository.findByUserId(manualUserId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.createCustomerPortalSession(manualUserId))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("Stripe");
    }

    @Test
    void processesCheckoutCompletedIdempotentlyAndDowngradesOnSubscriptionDeleted() {
        User user = User.createLocal("Ana", "ana@example.com", BCRYPT_HASH, NOW.minusSeconds(120));
        Subscription subscription = Subscription.startPendingCheckout(
                user.getId(), BillingGateway.STRIPE, "cs_test_1", NOW.minusSeconds(60));

        when(userRepository.findById(user.getId())).thenReturn(Optional.of(user));
        when(subscriptionRepository.findByUserId(user.getId())).thenReturn(Optional.of(subscription));
        when(subscriptionRepository.findByExternalSubscriptionId("sub_123"))
                .thenReturn(Optional.of(subscription));
        when(webhookEventRepository.existsByGatewayAndEventId(BillingGateway.STRIPE, "evt_done"))
                .thenReturn(false, true);
        when(subscriptionRepository.saveAndFlush(any(Subscription.class)))
                .thenAnswer(inv -> inv.getArgument(0));
        when(userRepository.saveAndFlush(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        String completedPayload = """
                {
                  "id": "evt_done",
                  "type": "checkout.session.completed",
                  "data": {
                    "object": {
                      "id": "cs_test_1",
                      "client_reference_id": "%s",
                      "customer": "cus_123",
                      "subscription": "sub_123"
                    }
                  }
                }
                """.formatted(user.getId());

        WebhookAckResponse first = service.processStripeWebhook("t=1,v1=ok", completedPayload);
        assertThat(first.received()).isTrue();
        assertThat(first.duplicate()).isFalse();
        assertThat(user.getPlanType()).isEqualTo(PlanType.PRO);
        assertThat(subscription.getStatus()).isEqualTo(SubscriptionStatus.ACTIVE);
        assertThat(subscription.getExternalCustomerId()).isEqualTo("cus_123");
        assertThat(subscription.getExternalSubscriptionId()).isEqualTo("sub_123");

        // Reenvio idêntico -> no-op
        WebhookAckResponse replay = service.processStripeWebhook("t=1,v1=ok", completedPayload);
        assertThat(replay.received()).isTrue();
        assertThat(replay.duplicate()).isTrue();

        // Cancelamento da assinatura -> volta para FREE
        when(webhookEventRepository.existsByGatewayAndEventId(BillingGateway.STRIPE, "evt_cancel"))
                .thenReturn(false);
        String deletedPayload = """
                {
                  "id": "evt_cancel",
                  "type": "customer.subscription.deleted",
                  "data": {
                    "object": {
                      "id": "sub_123",
                      "customer": "cus_123",
                      "status": "canceled"
                    }
                  }
                }
                """;
        WebhookAckResponse canceled = service.processStripeWebhook("t=2,v1=ok", deletedPayload);
        assertThat(canceled.duplicate()).isFalse();
        assertThat(user.getPlanType()).isEqualTo(PlanType.FREE);
        assertThat(subscription.getStatus()).isEqualTo(SubscriptionStatus.CANCELED);
        verify(webhookVerifier, times(2)).verify("t=1,v1=ok", completedPayload);
        verify(webhookVerifier).verify("t=2,v1=ok", deletedPayload);
    }

    @Test
    void ignoresUnhandledEventSafelyWhileRecordingEventIdForIdempotency() {
        when(webhookEventRepository.existsByGatewayAndEventId(BillingGateway.STRIPE, "evt_other"))
                .thenReturn(false);

        String payload = """
                {
                  "id": "evt_other",
                  "type": "payment_method.attached",
                  "data": { "object": { "id": "pm_1" } }
                }
                """;

        WebhookAckResponse ack = service.processStripeWebhook("t=1,v1=ok", payload);
        assertThat(ack.received()).isTrue();
        assertThat(ack.duplicate()).isFalse();
        verify(userRepository, never()).saveAndFlush(any());
    }
}
