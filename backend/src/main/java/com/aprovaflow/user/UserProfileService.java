package com.aprovaflow.user;

import com.aprovaflow.admin.AdminProperties;
import com.aprovaflow.auth.UserProfileResponse;
import com.aprovaflow.common.exception.BusinessRuleException;
import com.aprovaflow.common.exception.UnauthorizedException;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UserProfileService {

    private final UserRepository userRepository;
    private final Clock clock;
    private final AdminProperties adminProperties;

    public UserProfileService(UserRepository userRepository, Clock clock) {
        this(userRepository, clock, new AdminProperties(List.of()));
    }

    @Autowired
    public UserProfileService(
            UserRepository userRepository,
            Clock clock,
            AdminProperties adminProperties) {
        this.userRepository = userRepository;
        this.clock = clock;
        this.adminProperties = adminProperties != null ? adminProperties : new AdminProperties(List.of());
    }

    @Transactional
    public UserProfileResponse updateProfile(UUID currentUserId, UpdateUserProfileRequest request) {
        if (request == null) {
            throw new BusinessRuleException("Informe ao menos um campo para atualizar.");
        }
        User user = userRepository.findById(currentUserId)
                .orElseThrow(() -> new UnauthorizedException("Sessão inválida ou expirada."));

        Instant now = clock.instant();
        user.updateProfile(
                request.name(),
                request.weeklyGoalMinutes(),
                request.restWeekdays(),
                now);
        return UserProfileResponse.from(
                user, now, adminProperties.isAdminEmail(user.getEmail()));
    }
}
