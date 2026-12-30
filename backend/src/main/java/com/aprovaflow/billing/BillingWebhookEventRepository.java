package com.aprovaflow.billing;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface BillingWebhookEventRepository extends JpaRepository<BillingWebhookEvent, UUID> {

    boolean existsByGatewayAndEventId(BillingGateway gateway, String eventId);
}
