package com.aprovaflow.billing;

public record CheckoutSessionResponse(
        String sessionId,
        String checkoutUrl) {}
