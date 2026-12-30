package com.aprovaflow.auth;

public record VerifiedGoogleUser(String subject, String email, String name) {

    @Override
    public String toString() {
        return "VerifiedGoogleUser{subject='[REDACTED]', email='[REDACTED]'}";
    }
}
