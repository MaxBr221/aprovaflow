package com.aprovaflow.billing;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

@Entity
@Table(name = "subscriptions")
public class Subscription {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Enumerated(EnumType.STRING)
    @Column(name = "gateway", nullable = false, length = 20)
    private BillingGateway gateway;

    @Column(name = "external_customer_id", length = 120)
    private String externalCustomerId;

    @Column(name = "external_subscription_id", length = 120)
    private String externalSubscriptionId;

    @Column(name = "external_checkout_session_id", length = 120)
    private String externalCheckoutSessionId;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 30)
    private SubscriptionStatus status;

    @Column(name = "current_period_end")
    private Instant currentPeriodEnd;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Subscription() {
        // Exigido pelo JPA.
    }

    private Subscription(
            UUID id,
            UUID userId,
            BillingGateway gateway,
            String externalCustomerId,
            String externalSubscriptionId,
            String externalCheckoutSessionId,
            SubscriptionStatus status,
            Instant currentPeriodEnd,
            Instant createdAt,
            Instant updatedAt) {
        this.id = Objects.requireNonNull(id);
        this.userId = Objects.requireNonNull(userId);
        this.gateway = Objects.requireNonNull(gateway);
        this.externalCustomerId = externalCustomerId;
        this.externalSubscriptionId = externalSubscriptionId;
        this.externalCheckoutSessionId = externalCheckoutSessionId;
        this.status = Objects.requireNonNull(status);
        this.currentPeriodEnd = currentPeriodEnd;
        this.createdAt = Objects.requireNonNull(createdAt);
        this.updatedAt = Objects.requireNonNull(updatedAt);
    }

    public static Subscription startPendingCheckout(
            UUID userId,
            BillingGateway gateway,
            String checkoutSessionId,
            Instant now) {
        return new Subscription(
                UUID.randomUUID(),
                userId,
                gateway,
                null,
                null,
                checkoutSessionId,
                SubscriptionStatus.PENDING,
                null,
                now,
                now);
    }

    public static Subscription activeFromWebhook(
            UUID userId,
            BillingGateway gateway,
            String customerId,
            String subscriptionId,
            String checkoutSessionId,
            Instant currentPeriodEnd,
            Instant now) {
        return new Subscription(
                UUID.randomUUID(),
                userId,
                gateway,
                customerId,
                subscriptionId,
                checkoutSessionId,
                SubscriptionStatus.ACTIVE,
                currentPeriodEnd,
                now,
                now);
    }

    public void recordPendingCheckout(String checkoutSessionId, Instant now) {
        this.externalCheckoutSessionId = checkoutSessionId;
        if (this.status != SubscriptionStatus.ACTIVE) {
            this.status = SubscriptionStatus.PENDING;
        }
        this.updatedAt = Objects.requireNonNull(now);
    }

    public void updateFromGateway(
            String customerId,
            String subscriptionId,
            String checkoutSessionId,
            SubscriptionStatus nextStatus,
            Instant periodEnd,
            Instant now) {
        if (customerId != null && !customerId.isBlank()) {
            this.externalCustomerId = customerId;
        }
        if (subscriptionId != null && !subscriptionId.isBlank()) {
            this.externalSubscriptionId = subscriptionId;
        }
        if (checkoutSessionId != null && !checkoutSessionId.isBlank()) {
            this.externalCheckoutSessionId = checkoutSessionId;
        }
        this.status = Objects.requireNonNull(nextStatus);
        if (periodEnd != null) {
            this.currentPeriodEnd = periodEnd;
        }
        this.updatedAt = Objects.requireNonNull(now);
    }

    public UUID getId() {
        return id;
    }

    public UUID getUserId() {
        return userId;
    }

    public BillingGateway getGateway() {
        return gateway;
    }

    public String getExternalCustomerId() {
        return externalCustomerId;
    }

    public String getExternalSubscriptionId() {
        return externalSubscriptionId;
    }

    public String getExternalCheckoutSessionId() {
        return externalCheckoutSessionId;
    }

    public SubscriptionStatus getStatus() {
        return status;
    }

    public Instant getCurrentPeriodEnd() {
        return currentPeriodEnd;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
