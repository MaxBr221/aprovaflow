package com.aprovaflow.billing;

public record WebhookAckResponse(
        boolean received,
        boolean duplicate) {}
