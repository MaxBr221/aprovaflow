package com.aprovaflow.auth;

import com.aprovaflow.common.exception.ConflictException;
import com.aprovaflow.user.AuthProvider;
import com.aprovaflow.user.User;
import com.aprovaflow.user.UserRepository;
import java.time.Clock;
import java.util.Optional;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class GoogleAuthService {

    private static final String EMAIL_UNIQUE_INDEX = "uq_users_email_lower";
    private static final String LOCAL_ACCOUNT_CONFLICT =
            "Já existe uma conta cadastrada com e-mail e senha para este endereço.";

    private final GoogleIdTokenVerifier googleIdTokenVerifier;
    private final UserRepository userRepository;
    private final AuthLoginService authLoginService;
    private final Clock clock;

    public GoogleAuthService(
            GoogleIdTokenVerifier googleIdTokenVerifier,
            UserRepository userRepository,
            AuthLoginService authLoginService,
            Clock clock) {
        this.googleIdTokenVerifier = googleIdTokenVerifier;
        this.userRepository = userRepository;
        this.authLoginService = authLoginService;
        this.clock = clock;
    }

    @Transactional
    public LoginResponse authenticate(GoogleLoginRequest request) {
        VerifiedGoogleUser verified = googleIdTokenVerifier.verify(request.idToken());

        Optional<User> existingOpt = userRepository.findByEmailIgnoreCase(verified.email());
        if (existingOpt.isPresent()) {
            User existing = existingOpt.get();
            if (existing.getAuthProvider() != AuthProvider.GOOGLE) {
                throw new ConflictException(LOCAL_ACCOUNT_CONFLICT);
            }
            return authLoginService.issueLoginResponse(existing);
        }

        User newUser = User.createGoogle(verified.name(), verified.email(), clock.instant());
        try {
            User saved = userRepository.saveAndFlush(newUser);
            return authLoginService.issueLoginResponse(saved);
        } catch (DataIntegrityViolationException ex) {
            if (isDuplicateEmailViolation(ex)) {
                throw new ConflictException("Já existe um usuário cadastrado com este e-mail.");
            }
            throw ex;
        }
    }

    private boolean isDuplicateEmailViolation(DataIntegrityViolationException ex) {
        String message = ex.getMostSpecificCause().getMessage();
        return message != null && message.contains(EMAIL_UNIQUE_INDEX);
    }
}
