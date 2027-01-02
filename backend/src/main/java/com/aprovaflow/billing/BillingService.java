package com.aprovaflow.billing;

import com.aprovaflow.auth.UserOwnedResources;
import com.aprovaflow.common.exception.BadRequestException;
import com.aprovaflow.common.exception.BusinessRuleException;
import com.aprovaflow.user.PlanType;
import com.aprovaflow.user.User;
import com.aprovaflow.user.UserRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class BillingService {

    private static final String USER_NOT_FOUND = "Estudante não encontrado.";

    private final UserRepository userRepository;
    private final SubscriptionRepository subscriptionRepository;
    private final BillingWebhookEventRepository webhookEventRepository;
    private final StripeGatewayClient stripeGatewayClient;
    private final StripeWebhookVerifier webhookVerifier;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public BillingService(
            UserRepository userRepository,
            SubscriptionRepository subscriptionRepository,
            BillingWebhookEventRepository webhookEventRepository,
            StripeGatewayClient stripeGatewayClient,
            StripeWebhookVerifier webhookVerifier,
            ObjectMapper objectMapper,
            Clock clock) {
        this.userRepository = userRepository;
        this.subscriptionRepository = subscriptionRepository;
        this.webhookEventRepository = webhookEventRepository;
        this.stripeGatewayClient = stripeGatewayClient;
        this.webhookVerifier = webhookVerifier;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    @Transactional
    public CheckoutSessionResponse startProCheckout(UUID currentUserId) {
        return startProCheckout(currentUserId, BillingCycle.ANNUAL);
    }

    @Transactional
    public CheckoutSessionResponse startProCheckout(UUID currentUserId, BillingCycle billingCycle) {
        User student = UserOwnedResources.requireOwned(
                userRepository.findById(currentUserId),
                USER_NOT_FOUND);

        Instant now = clock.instant();
        if (student.effectivePlanType(now) == PlanType.PRO) {
            throw new BusinessRuleException("Você já possui o plano Pro ativo.");
        }

        Optional<Subscription> existing = subscriptionRepository.findByUserId(currentUserId);
        String existingCustomerId = existing.map(Subscription::getExternalCustomerId).orElse(null);

        CheckoutSessionResponse session = stripeGatewayClient.createProCheckoutSession(
                student.getId(),
                student.getEmail(),
                existingCustomerId,
                billingCycle != null ? billingCycle : BillingCycle.ANNUAL);

        Subscription subscription = existing
                .map(sub -> {
                    sub.recordPendingCheckout(session.sessionId(), now);
                    return sub;
                })
                .orElseGet(() -> Subscription.startPendingCheckout(
                        student.getId(),
                        BillingGateway.STRIPE,
                        session.sessionId(),
                        now));
        subscriptionRepository.saveAndFlush(subscription);

        return session;
    }

    @Transactional(readOnly = true)
    public CustomerPortalSessionResponse createCustomerPortalSession(UUID currentUserId) {
        UserOwnedResources.requireOwned(
                userRepository.findById(currentUserId),
                USER_NOT_FOUND);

        String customerId = subscriptionRepository.findByUserId(currentUserId)
                .map(Subscription::getExternalCustomerId)
                .filter(id -> id != null && !id.isBlank())
                .orElseThrow(() -> new BusinessRuleException(
                        "Nenhuma assinatura Stripe vinculada a esta conta."));

        return stripeGatewayClient.createBillingPortalSession(customerId);
    }

    @Transactional(readOnly = true)
    public SubscriptionResponse getSubscription(UUID currentUserId) {
        User student = UserOwnedResources.requireOwned(
                userRepository.findById(currentUserId),
                USER_NOT_FOUND);

        PlanType effectivePlan = student.effectivePlanType(clock.instant());
        return subscriptionRepository.findByUserId(currentUserId)
                .map(sub -> new SubscriptionResponse(
                        effectivePlan,
                        sub.getGateway(),
                        sub.getStatus(),
                        sub.getCurrentPeriodEnd()))
                .orElseGet(() -> new SubscriptionResponse(
                        effectivePlan,
                        BillingGateway.STRIPE,
                        effectivePlan == PlanType.PRO
                                ? SubscriptionStatus.ACTIVE
                                : SubscriptionStatus.CANCELED,
                        null));
    }

    @Transactional
    public WebhookAckResponse processStripeWebhook(String signatureHeader, String rawPayload) {
        webhookVerifier.verify(signatureHeader, rawPayload);

        final JsonNode root;
        try {
            root = objectMapper.readTree(rawPayload);
        } catch (JsonProcessingException ex) {
            throw new BadRequestException("Payload JSON de webhook inválido.");
        }

        String eventId = textOrNull(root, "id");
        String eventType = textOrNull(root, "type");
        if (eventId == null || eventType == null) {
            throw new BadRequestException("Evento de webhook sem id ou type.");
        }

        if (webhookEventRepository.existsByGatewayAndEventId(BillingGateway.STRIPE, eventId)) {
            return new WebhookAckResponse(true, true);
        }

        Instant now = clock.instant();
        try {
            webhookEventRepository.saveAndFlush(
                    BillingWebhookEvent.create(BillingGateway.STRIPE, eventId, eventType, now));
        } catch (DataIntegrityViolationException ex) {
            return new WebhookAckResponse(true, true);
        }

        JsonNode dataObject = root.path("data").path("object");
        switch (eventType) {
            case "checkout.session.completed" -> handleCheckoutCompleted(dataObject, now);
            case "invoice.paid" -> handleInvoicePaid(dataObject, now);
            case "customer.subscription.updated" -> handleSubscriptionUpdated(dataObject, now);
            case "customer.subscription.deleted" -> handleSubscriptionDeleted(dataObject, now);
            default -> {
                // Eventos não relevantes para plano são apenas registrados para idempotência.
            }
        }

        return new WebhookAckResponse(true, false);
    }

    private void handleCheckoutCompleted(JsonNode sessionObj, Instant now) {
        String checkoutSessionId = textOrNull(sessionObj, "id");
        String customerId = textOrNull(sessionObj, "customer");
        String subscriptionId = textOrNull(sessionObj, "subscription");
        UUID userId = resolveUserId(sessionObj, subscriptionId, customerId);
        if (userId == null) {
            return;
        }

        userRepository.findById(userId).ifPresent(student -> {
            Subscription subscription = findOrCreateSubscription(
                    student.getId(), customerId, subscriptionId, checkoutSessionId, null, now);
            subscription.updateFromGateway(
                    customerId,
                    subscriptionId,
                    checkoutSessionId,
                    SubscriptionStatus.ACTIVE,
                    null,
                    now);
            subscriptionRepository.saveAndFlush(subscription);

            student.updatePlanType(PlanType.PRO, now);
            userRepository.saveAndFlush(student);
        });
    }

    private void handleInvoicePaid(JsonNode invoiceObj, Instant now) {
        String customerId = textOrNull(invoiceObj, "customer");
        String subscriptionId = textOrNull(invoiceObj, "subscription");
        Instant periodEnd = extractEpochInstant(invoiceObj.path("period_end"));

        resolveSubscription(null, subscriptionId, customerId).ifPresent(sub -> {
            sub.updateFromGateway(
                    customerId, subscriptionId, null, SubscriptionStatus.ACTIVE, periodEnd, now);
            subscriptionRepository.saveAndFlush(sub);

            userRepository.findById(sub.getUserId()).ifPresent(student -> {
                student.updatePlanType(PlanType.PRO, now);
                userRepository.saveAndFlush(student);
            });
        });
    }

    private void handleSubscriptionUpdated(JsonNode subObj, Instant now) {
        String subscriptionId = textOrNull(subObj, "id");
        String customerId = textOrNull(subObj, "customer");
        SubscriptionStatus status = SubscriptionStatus.fromStripeStatus(textOrNull(subObj, "status"));
        Instant periodEnd = extractEpochInstant(subObj.path("current_period_end"));
        UUID userId = resolveUserId(subObj, subscriptionId, customerId);

        Optional<Subscription> resolved = resolveSubscription(userId, subscriptionId, customerId);
        if (resolved.isEmpty() && userId == null) {
            return;
        }

        Subscription subscription = resolved.orElseGet(() -> Subscription.activeFromWebhook(
                userId, BillingGateway.STRIPE, customerId, subscriptionId, null, periodEnd, now));
        subscription.updateFromGateway(customerId, subscriptionId, null, status, periodEnd, now);
        subscriptionRepository.saveAndFlush(subscription);

        userRepository.findById(subscription.getUserId()).ifPresent(student -> {
            if (status == SubscriptionStatus.ACTIVE) {
                student.updatePlanType(PlanType.PRO, now);
                userRepository.saveAndFlush(student);
            } else if (status == SubscriptionStatus.CANCELED || status == SubscriptionStatus.UNPAID) {
                student.updatePlanType(PlanType.FREE, now);
                userRepository.saveAndFlush(student);
            }
        });
    }

    private void handleSubscriptionDeleted(JsonNode subObj, Instant now) {
        String subscriptionId = textOrNull(subObj, "id");
        String customerId = textOrNull(subObj, "customer");
        UUID userId = resolveUserId(subObj, subscriptionId, customerId);

        resolveSubscription(userId, subscriptionId, customerId).ifPresent(sub -> {
            sub.updateFromGateway(
                    customerId, subscriptionId, null, SubscriptionStatus.CANCELED, null, now);
            subscriptionRepository.saveAndFlush(sub);

            userRepository.findById(sub.getUserId()).ifPresent(student -> {
                student.updatePlanType(PlanType.FREE, now);
                userRepository.saveAndFlush(student);
            });
        });
    }

    private Subscription findOrCreateSubscription(
            UUID userId,
            String customerId,
            String subscriptionId,
            String checkoutSessionId,
            Instant periodEnd,
            Instant now) {
        return subscriptionRepository.findByUserId(userId)
                .orElseGet(() -> Subscription.activeFromWebhook(
                        userId,
                        BillingGateway.STRIPE,
                        customerId,
                        subscriptionId,
                        checkoutSessionId,
                        periodEnd,
                        now));
    }

    private Optional<Subscription> resolveSubscription(
            UUID userId, String subscriptionId, String customerId) {
        if (subscriptionId != null) {
            Optional<Subscription> bySub =
                    subscriptionRepository.findByExternalSubscriptionId(subscriptionId);
            if (bySub.isPresent()) {
                return bySub;
            }
        }
        if (customerId != null) {
            Optional<Subscription> byCustomer =
                    subscriptionRepository.findByExternalCustomerId(customerId);
            if (byCustomer.isPresent()) {
                return byCustomer;
            }
        }
        if (userId != null) {
            return subscriptionRepository.findByUserId(userId);
        }
        return Optional.empty();
    }

    private UUID resolveUserId(JsonNode obj, String subscriptionId, String customerId) {
        UUID fromClientRef = parseUuidSafe(textOrNull(obj, "client_reference_id"));
        if (fromClientRef != null) {
            return fromClientRef;
        }
        UUID fromMetadata = parseUuidSafe(textOrNull(obj.path("metadata"), "userId"));
        if (fromMetadata != null) {
            return fromMetadata;
        }
        return resolveSubscription(null, subscriptionId, customerId)
                .map(Subscription::getUserId)
                .orElse(null);
    }

    private static String textOrNull(JsonNode node, String fieldName) {
        if (node == null || node.isMissingNode()) {
            return null;
        }
        JsonNode child = node.path(fieldName);
        if (child.isMissingNode() || child.isNull()) {
            return null;
        }
        String text = child.asText("");
        return text.isBlank() ? null : text.trim();
    }

    private static UUID parseUuidSafe(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return UUID.fromString(raw.trim());
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    private static Instant extractEpochInstant(JsonNode node) {
        if (node != null && node.isIntegralNumber()) {
            return Instant.ofEpochSecond(node.asLong());
        }
        return null;
    }
}
