package com.aprovaflow.billing;

import com.aprovaflow.user.PlanType;
import java.time.Instant;

public record SubscriptionResponse(
        PlanType planType,
        BillingGateway gateway,
        SubscriptionStatus status,
        Instant currentPeriodEnd) {}
