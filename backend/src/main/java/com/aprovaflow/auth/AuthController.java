package com.aprovaflow.auth;

import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    private final AuthRegistrationService registrationService;
    private final AuthLoginService loginService;
    private final GoogleAuthService googleAuthService;
    private final AuthActionTokenService actionTokenService;

    public AuthController(
            AuthRegistrationService registrationService,
            AuthLoginService loginService,
            GoogleAuthService googleAuthService,
            AuthActionTokenService actionTokenService) {
        this.registrationService = registrationService;
        this.loginService = loginService;
        this.googleAuthService = googleAuthService;
        this.actionTokenService = actionTokenService;
    }

    @PostMapping("/register")
    public ResponseEntity<RegisteredUserResponse> register(@Valid @RequestBody RegisterRequest request) {
        RegisteredUserResponse response = registrationService.register(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @PostMapping("/login")
    public ResponseEntity<LoginResponse> login(@Valid @RequestBody LoginRequest request) {
        return ResponseEntity.ok(loginService.login(request));
    }

    @PostMapping("/google")
    public ResponseEntity<LoginResponse> googleLogin(@Valid @RequestBody GoogleLoginRequest request) {
        return ResponseEntity.ok(googleAuthService.authenticate(request));
    }

    @GetMapping("/me")
    public ResponseEntity<UserProfileResponse> me(@CurrentUserId UUID userId) {
        return ResponseEntity.ok(loginService.getProfile(userId));
    }

    @PostMapping("/verify-email")
    public ResponseEntity<VerifyEmailResponse> verifyEmail(
            @Valid @RequestBody VerifyEmailRequest request) {
        actionTokenService.verifyEmail(request.token());
        return ResponseEntity.ok(
                new VerifyEmailResponse("E-mail verificado com sucesso.", true));
    }

    @PostMapping("/resend-verification")
    public ResponseEntity<AuthActionMessageResponse> resendVerification(
            org.springframework.security.core.Authentication authentication,
            @Valid @RequestBody(required = false) ResendVerificationRequest request) {
        var authenticatedUserId = CurrentUserIdArgumentResolver.resolveOptionalUserId(authentication);
        if (authenticatedUserId.isPresent()) {
            actionTokenService.resendVerificationByUserId(authenticatedUserId.get());
        } else if (request != null && request.email() != null && !request.email().isBlank()) {
            actionTokenService.resendVerificationByEmail(request.email());
        } else {
            throw new com.aprovaflow.common.exception.BusinessRuleException(
                    "Informe o e-mail para reenviar a verificação.");
        }
        return ResponseEntity.ok(new AuthActionMessageResponse(
                "Se este e-mail estiver pendente de confirmação, enviaremos um novo link."));
    }

    @PostMapping("/forgot-password")
    public ResponseEntity<AuthActionMessageResponse> forgotPassword(
            @Valid @RequestBody ForgotPasswordRequest request) {
        actionTokenService.requestPasswordReset(request.email());
        return ResponseEntity.ok(new AuthActionMessageResponse(
                "Se este e-mail estiver cadastrado com login local, enviaremos as instruções para redefinir sua senha."));
    }

    @PostMapping("/reset-password")
    public ResponseEntity<AuthActionMessageResponse> resetPassword(
            @Valid @RequestBody ResetPasswordRequest request) {
        actionTokenService.resetPassword(request.token(), request.newPassword());
        return ResponseEntity.ok(new AuthActionMessageResponse(
                "Senha redefinida com sucesso. Já é possível entrar com a nova senha."));
    }
}
