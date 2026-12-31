package com.aprovaflow.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.aprovaflow.auth.UserProfileResponse;
import com.aprovaflow.common.exception.BusinessRuleException;
import com.aprovaflow.common.exception.UnauthorizedException;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
class UserProfileServiceTest {

    private static final Instant CREATED_AT = Instant.parse("2026-12-26T12:00:00Z");
    private static final Instant UPDATED_AT = Instant.parse("2026-12-26T18:30:00Z");
    private static final String BCRYPT_HASH = "$2a$10$N9qo8uLOickgx2ZMRZoMyeIjZAgcfl7p92ldGxad68LJZdL17lhWy";

    private final UserRepository userRepository = mock(UserRepository.class);
    private final Clock clock = Clock.fixed(UPDATED_AT, ZoneOffset.UTC);
    private final UserProfileService service = new UserProfileService(userRepository, clock);

    @Test
    void updatesOnlyNameOnlyWeeklyGoalOrBothPreservingOtherFields() {
        User user = User.createLocal("Maria Original", "maria@example.com", BCRYPT_HASH, CREATED_AT);
        when(userRepository.findById(user.getId())).thenReturn(Optional.of(user));

        UserProfileResponse afterGoalOnly = service.updateProfile(
                user.getId(),
                new UpdateUserProfileRequest(null, 900));

        assertThat(afterGoalOnly.name()).isEqualTo("Maria Original");
        assertThat(afterGoalOnly.weeklyGoalMinutes()).isEqualTo(900);
        assertThat(afterGoalOnly.email()).isEqualTo("maria@example.com");
        assertThat(user.getUpdatedAt()).isEqualTo(UPDATED_AT);

        UserProfileResponse afterNameOnly = service.updateProfile(
                user.getId(),
                new UpdateUserProfileRequest("  Maria Aprovada  ", null));

        assertThat(afterNameOnly.name()).isEqualTo("Maria Aprovada");
        assertThat(afterNameOnly.weeklyGoalMinutes()).isEqualTo(900);

        UserProfileResponse afterBoth = service.updateProfile(
                user.getId(),
                new UpdateUserProfileRequest("Maria Auditora", 1200));

        assertThat(afterBoth.name()).isEqualTo("Maria Auditora");
        assertThat(afterBoth.weeklyGoalMinutes()).isEqualTo(1200);
        assertThat(afterBoth.planType()).isEqualTo(PlanType.FREE);
    }

    @Test
    void rejectsEmptyPatchOrInvalidValuesOrMissingUser() {
        User user = User.createLocal("Maria", "maria@example.com", BCRYPT_HASH, CREATED_AT);
        when(userRepository.findById(user.getId())).thenReturn(Optional.of(user));

        assertThatThrownBy(() -> service.updateProfile(
                user.getId(),
                new UpdateUserProfileRequest(null, null)))
                .isInstanceOf(BusinessRuleException.class);

        assertThatThrownBy(() -> service.updateProfile(
                user.getId(),
                new UpdateUserProfileRequest("   ", 600)))
                .isInstanceOf(BusinessRuleException.class);

        assertThatThrownBy(() -> service.updateProfile(
                user.getId(),
                new UpdateUserProfileRequest("Maria", 10081)))
                .isInstanceOf(BusinessRuleException.class);

        UUID unknownId = UUID.randomUUID();
        when(userRepository.findById(unknownId)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.updateProfile(
                unknownId,
                new UpdateUserProfileRequest("Maria", 600)))
                .isInstanceOf(UnauthorizedException.class);

        verify(userRepository, never()).delete(user);
    }

    @Test
    void updatesAndClearsUpToTwoRestWeekdaysInProfile() {
        User user = User.createLocal("Maria", "maria@example.com", BCRYPT_HASH, CREATED_AT);
        when(userRepository.findById(user.getId())).thenReturn(Optional.of(user));

        UserProfileResponse withWeekend = service.updateProfile(
                user.getId(),
                new UpdateUserProfileRequest(
                        null, null, List.of(DayOfWeek.SUNDAY, DayOfWeek.SATURDAY)));

        assertThat(withWeekend.restWeekdays())
                .containsExactly(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY);
        assertThat(user.getRestWeekdays())
                .containsExactly(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY);

        assertThatThrownBy(() -> service.updateProfile(
                user.getId(),
                new UpdateUserProfileRequest(
                        null,
                        null,
                        List.of(DayOfWeek.FRIDAY, DayOfWeek.SATURDAY, DayOfWeek.SUNDAY))))
                .isInstanceOf(BusinessRuleException.class);

        UserProfileResponse cleared = service.updateProfile(
                user.getId(),
                new UpdateUserProfileRequest(null, null, List.of()));

        assertThat(cleared.restWeekdays()).isEmpty();
        assertThat(user.getRestWeekdays()).isEmpty();
    }
}
