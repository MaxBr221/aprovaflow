package com.aprovaflow.billing;

public record CustomerPortalSessionResponse(
        String sessionId,
        String portalUrl) {}
