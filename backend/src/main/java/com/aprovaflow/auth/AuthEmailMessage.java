package com.aprovaflow.auth;

import java.time.Instant;

public record AuthEmailMessage(
        String recipientEmail,
        String recipientName,
        String actionUrl,
        Instant expiresAt) {}
