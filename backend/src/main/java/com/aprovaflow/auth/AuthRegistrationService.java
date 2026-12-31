package com.aprovaflow.auth;

import com.aprovaflow.common.exception.ConflictException;
import com.aprovaflow.user.User;
import com.aprovaflow.user.UserRepository;
import java.time.Clock;
import java.util.Locale;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthRegistrationService {

    private static final String EMAIL_UNIQUE_INDEX = "uq_users_email_lower";

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuthActionTokenService actionTokenService;
    private final Clock clock;

    public AuthRegistrationService(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            AuthActionTokenService actionTokenService,
            Clock clock) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.actionTokenService = actionTokenService;
        this.clock = clock;
    }

    @Transactional
    public RegisteredUserResponse register(RegisterRequest request) {
        PasswordPolicy.validate(request.password());

        String normalizedEmail = request.email() == null
                ? ""
                : request.email().trim().toLowerCase(Locale.ROOT);
        if (!normalizedEmail.isEmpty() && userRepository.existsByEmailIgnoreCase(normalizedEmail)) {
            throw new ConflictException("Já existe um usuário cadastrado com este e-mail.");
        }

        String passwordHash = passwordEncoder.encode(request.password());
        User user = User.createLocal(request.name(), request.email(), passwordHash, clock.instant());

        try {
            User saved = userRepository.saveAndFlush(user);
            actionTokenService.issueAndSendVerificationEmail(saved);
            return RegisteredUserResponse.from(saved);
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
