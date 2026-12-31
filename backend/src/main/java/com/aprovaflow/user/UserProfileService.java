package com.aprovaflow.user;

import com.aprovaflow.auth.UserProfileResponse;
import com.aprovaflow.common.exception.BusinessRuleException;
import com.aprovaflow.common.exception.UnauthorizedException;
import java.time.Clock;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UserProfileService {

    private final UserRepository userRepository;
    private final Clock clock;

    public UserProfileService(UserRepository userRepository, Clock clock) {
        this.userRepository = userRepository;
        this.clock = clock;
    }

    @Transactional
    public UserProfileResponse updateProfile(UUID currentUserId, UpdateUserProfileRequest request) {
        if (request == null) {
            throw new BusinessRuleException("Informe ao menos um campo para atualizar.");
        }
        User user = userRepository.findById(currentUserId)
                .orElseThrow(() -> new UnauthorizedException("Sessão inválida ou expirada."));

        user.updateProfile(
                request.name(),
                request.weeklyGoalMinutes(),
                request.restWeekdays(),
                clock.instant());
        return UserProfileResponse.from(user);
    }
}
