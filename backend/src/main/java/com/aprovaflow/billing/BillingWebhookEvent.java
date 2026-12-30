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
@Table(name = "billing_webhook_events")
public class BillingWebhookEvent {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Enumerated(EnumType.STRING)
    @Column(name = "gateway", nullable = false, length = 20)
    private BillingGateway gateway;

    @Column(name = "event_id", nullable = false, length = 120)
    private String eventId;

    @Column(name = "event_type", nullable = false, length = 100)
    private String eventType;

    @Column(name = "processed_at", nullable = false)
    private Instant processedAt;

    protected BillingWebhookEvent() {
        // Exigido pelo JPA.
    }

    private BillingWebhookEvent(
            UUID id,
            BillingGateway gateway,
            String eventId,
            String eventType,
            Instant processedAt) {
        this.id = Objects.requireNonNull(id);
        this.gateway = Objects.requireNonNull(gateway);
        this.eventId = Objects.requireNonNull(eventId);
        this.eventType = Objects.requireNonNull(eventType);
        this.processedAt = Objects.requireNonNull(processedAt);
    }

    public static BillingWebhookEvent create(
            BillingGateway gateway, String eventId, String eventType, Instant processedAt) {
        return new BillingWebhookEvent(
                UUID.randomUUID(),
                gateway,
                eventId,
                eventType,
                processedAt);
    }

    public UUID getId() {
        return id;
    }

    public BillingGateway getGateway() {
        return gateway;
    }

    public String getEventId() {
        return eventId;
    }

    public String getEventType() {
        return eventType;
    }

    public Instant getProcessedAt() {
        return processedAt;
    }
}
