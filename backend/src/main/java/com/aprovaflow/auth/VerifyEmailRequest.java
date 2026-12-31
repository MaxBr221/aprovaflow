package com.aprovaflow.auth;

public record VerifyEmailRequest(String token) {

    @Override
    public String toString() {
        return "VerifyEmailRequest{token='[REDACTED]'}";
    }
}
