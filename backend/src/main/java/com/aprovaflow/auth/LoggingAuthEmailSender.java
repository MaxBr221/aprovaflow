package com.aprovaflow.auth;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class LoggingAuthEmailSender implements AuthEmailSender {

    private static final Logger log = LoggerFactory.getLogger(LoggingAuthEmailSender.class);

    @Override
    public void sendVerificationEmail(AuthEmailMessage message) {
        log.info(
                "[DEV AUTH MAIL] Verificação de e-mail para '{}' (expira em {}): {}",
                message.recipientEmail(),
                message.expiresAt(),
                message.actionUrl());
    }

    @Override
    public void sendPasswordResetEmail(AuthEmailMessage message) {
        log.info(
                "[DEV AUTH MAIL] Redefinição de senha para '{}' (expira em {}): {}",
                message.recipientEmail(),
                message.expiresAt(),
                message.actionUrl());
    }
}
