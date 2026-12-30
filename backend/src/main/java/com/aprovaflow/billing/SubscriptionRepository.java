package com.aprovaflow.billing;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SubscriptionRepository extends JpaRepository<Subscription, UUID> {

    Optional<Subscription> findByUserId(UUID userId);

    Optional<Subscription> findByExternalSubscriptionId(String externalSubscriptionId);

    Optional<Subscription> findByExternalCustomerId(String externalCustomerId);
}
