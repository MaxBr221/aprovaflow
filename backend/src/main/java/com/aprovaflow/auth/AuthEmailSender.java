package com.aprovaflow.auth;

public interface AuthEmailSender {

    void sendVerificationEmail(AuthEmailMessage message);

    void sendPasswordResetEmail(AuthEmailMessage message);
}
