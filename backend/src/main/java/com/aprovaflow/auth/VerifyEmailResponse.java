package com.aprovaflow.auth;

public record VerifyEmailResponse(
        String message,
        boolean emailVerified) {}
