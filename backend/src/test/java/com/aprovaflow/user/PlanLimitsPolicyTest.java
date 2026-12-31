package com.aprovaflow.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.aprovaflow.common.exception.BusinessRuleException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
class PlanLimitsPolicyTest {

    private static final Instant NOW = Instant.parse("2026-12-28T21:00:00Z");
    private static final String BCRYPT_HASH =
            "$2a$10$N9qo8uLOickgx2ZMRZoMyeIjZAgcfl7p92ldGxad68LJZdL17lhWy";

    private final UserRepository userRepository = mock(UserRepository.class);
    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    private final PlanLimitsPolicy policy = new PlanLimitsPolicy(userRepository, clock);

    @Test
    void enforcesMax1Plan7DayHistoryAndWeekOnlyAnalyticsForFreeUsers() {
        User freeUser = User.createLocal("Ana", "ana@example.com", BCRYPT_HASH, NOW);
        when(userRepository.findById(freeUser.getId())).thenReturn(Optional.of(freeUser));

        // 0 editais -> permitido criar o 1º; >= 1 -> bloqueado no Free
        policy.requirePlanCreationAllowed(freeUser.getId(), 0L);
        assertThatThrownBy(() -> policy.requirePlanCreationAllowed(freeUser.getId(), 1L))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("Pro");

        // Histórico de sessões: últimos 7 dias corridos em UTC (2026-12-22T00:00:00Z .. hoje)
        Instant expectedCutoff = LocalDate.of(2026, 12, 22).atStartOfDay(ZoneOffset.UTC).toInstant();
        assertThat(policy.resolveSessionHistoryCutoff(freeUser.getId())).contains(expectedCutoff);

        // Analytics: week permitido; month/quarter/year bloqueados
        policy.requireAnalyticsRangeAllowed(freeUser.getId(), 7, "week");
        assertThatThrownBy(() -> policy.requireAnalyticsRangeAllowed(freeUser.getId(), 30, "month"))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("Pro");
        assertThatThrownBy(() -> policy.requireAnalyticsRangeAllowed(freeUser.getId(), 90, "quarter"))
                .isInstanceOf(BusinessRuleException.class);
        assertThatThrownBy(() -> policy.requireAnalyticsRangeAllowed(freeUser.getId(), 365, "year"))
                .isInstanceOf(BusinessRuleException.class);

        PlanEntitlementsResponse entitlements = policy.buildEntitlements(freeUser.getId(), 1L);
        assertThat(entitlements.planType()).isEqualTo(PlanType.FREE);
        assertThat(entitlements.maxPlans()).isEqualTo(1);
        assertThat(entitlements.currentPlansCount()).isEqualTo(1L);
        assertThat(entitlements.canCreateMorePlans()).isFalse();
        assertThat(entitlements.sessionHistoryDays()).isEqualTo(7);
        assertThat(entitlements.allowedAnalyticsRanges()).containsExactly("week");
    }

    @Test
    void unlocksUnlimitedPlansFullHistoryAndExtendedAnalyticsAfterUpgradeToPro() {
        User user = User.createLocal("Bruno", "bruno@example.com", BCRYPT_HASH, NOW.minusSeconds(60));
        user.updatePlanType(PlanType.PRO, NOW);
        when(userRepository.findById(user.getId())).thenReturn(Optional.of(user));

        policy.requirePlanCreationAllowed(user.getId(), 5L);
        assertThat(policy.resolveSessionHistoryCutoff(user.getId())).isEmpty();
        policy.requireAnalyticsRangeAllowed(user.getId(), 7, "week");
        policy.requireAnalyticsRangeAllowed(user.getId(), 30, "month");
        policy.requireAnalyticsRangeAllowed(user.getId(), 90, "quarter");
        policy.requireAnalyticsRangeAllowed(user.getId(), 365, "year");

        PlanEntitlementsResponse entitlements = policy.buildEntitlements(user.getId(), 5L);
        assertThat(entitlements.planType()).isEqualTo(PlanType.PRO);
        assertThat(entitlements.maxPlans()).isNull();
        assertThat(entitlements.currentPlansCount()).isEqualTo(5L);
        assertThat(entitlements.canCreateMorePlans()).isTrue();
        assertThat(entitlements.sessionHistoryDays()).isNull();
        assertThat(entitlements.allowedAnalyticsRanges())
                .containsExactly("week", "month", "quarter", "year");

        assertThatThrownBy(() -> user.updatePlanType(null, NOW))
                .isInstanceOf(BusinessRuleException.class);
    }

    @Test
    void enforcesMax10ErrorNotesForFreeAndUnlimitedForPro() {
        User freeUser = User.createLocal("Ana", "ana@example.com", BCRYPT_HASH, NOW);
        User proUser = User.createLocal("Bruno", "bruno@example.com", BCRYPT_HASH, NOW);
        proUser.updatePlanType(PlanType.PRO, NOW);

        when(userRepository.findById(freeUser.getId())).thenReturn(Optional.of(freeUser));
        when(userRepository.findById(proUser.getId())).thenReturn(Optional.of(proUser));

        policy.requireErrorNoteCreationAllowed(freeUser.getId(), 9L);
        assertThatThrownBy(() -> policy.requireErrorNoteCreationAllowed(freeUser.getId(), 10L))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("Pro");

        policy.requireErrorNoteCreationAllowed(proUser.getId(), 250L);

        assertThat(policy.maxErrorNotesFor(freeUser.getId())).isEqualTo(10);
        assertThat(policy.maxErrorNotesFor(proUser.getId())).isNull();
    }

    @Test
    void enforces7DayAnalyticsWindowForFreeAndUnlocksAllAndCustomForPro() {
        User freeUser = User.createLocal("Ana", "ana@example.com", BCRYPT_HASH, NOW);
        User proUser = User.createLocal("Bruno", "bruno@example.com", BCRYPT_HASH, NOW);
        proUser.updatePlanType(PlanType.PRO, NOW);

        when(userRepository.findById(freeUser.getId())).thenReturn(Optional.of(freeUser));
        when(userRepository.findById(proUser.getId())).thenReturn(Optional.of(proUser));

        LocalDate today = LocalDate.of(2026, 12, 28);
        // Free pode ver [2026-12-22 .. 2026-12-28], mas não voltar uma semana (2026-12-15 .. 2026-12-21) nem all/custom
        policy.requireAnalyticsWindowAllowed(
                freeUser.getId(), com.aprovaflow.dashboard.AnalyticsRange.WEEK, today.minusDays(6), today, today);
        assertThatThrownBy(() -> policy.requireAnalyticsWindowAllowed(
                freeUser.getId(), com.aprovaflow.dashboard.AnalyticsRange.WEEK, today.minusDays(13), today.minusDays(7), today))
                .isInstanceOf(BusinessRuleException.class);
        assertThatThrownBy(() -> policy.requireAnalyticsWindowAllowed(
                freeUser.getId(), com.aprovaflow.dashboard.AnalyticsRange.ALL, today.minusDays(30), today, today))
                .isInstanceOf(BusinessRuleException.class);
        assertThatThrownBy(() -> policy.requireAnalyticsWindowAllowed(
                freeUser.getId(), com.aprovaflow.dashboard.AnalyticsRange.CUSTOM, today.minusDays(3), today, today))
                .isInstanceOf(BusinessRuleException.class);

        // Pro tem janela irrestrita
        policy.requireAnalyticsWindowAllowed(
                proUser.getId(), com.aprovaflow.dashboard.AnalyticsRange.ALL, today.minusDays(400), today, today);
        policy.requireAnalyticsWindowAllowed(
                proUser.getId(), com.aprovaflow.dashboard.AnalyticsRange.CUSTOM, today.minusDays(45), today, today);
    }

    @Test
    void blocksClozeFlashcardsForFreeAndAllowsForPro() {
        User freeUser = User.createLocal("Ana", "ana@example.com", BCRYPT_HASH, NOW);
        User proUser = User.createLocal("Bruno", "bruno@example.com", BCRYPT_HASH, NOW);
        proUser.updatePlanType(PlanType.PRO, NOW);

        when(userRepository.findById(freeUser.getId())).thenReturn(Optional.of(freeUser));
        when(userRepository.findById(proUser.getId())).thenReturn(Optional.of(proUser));

        policy.requireErrorNoteCardTypeAllowed(freeUser.getId(), com.aprovaflow.study.FlashcardType.BASIC);
        assertThatThrownBy(() -> policy.requireErrorNoteCardTypeAllowed(
                freeUser.getId(), com.aprovaflow.study.FlashcardType.CLOZE))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("Pro");

        policy.requireErrorNoteCardTypeAllowed(proUser.getId(), com.aprovaflow.study.FlashcardType.BASIC);
        policy.requireErrorNoteCardTypeAllowed(proUser.getId(), com.aprovaflow.study.FlashcardType.CLOZE);
    }

    @Test
    void blocksMultimodalImageFlashcardsForFreeAndAllowsForPro() {
        User freeUser = User.createLocal("Ana", "ana@example.com", BCRYPT_HASH, NOW);
        User proUser = User.createLocal("Bruno", "bruno@example.com", BCRYPT_HASH, NOW);
        proUser.updatePlanType(PlanType.PRO, NOW);

        when(userRepository.findById(freeUser.getId())).thenReturn(Optional.of(freeUser));
        when(userRepository.findById(proUser.getId())).thenReturn(Optional.of(proUser));

        assertThatThrownBy(() -> policy.requireMultimodalFlashcardsAllowed(freeUser.getId()))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("Pro");

        policy.requireMultimodalFlashcardsAllowed(proUser.getId());

        assertThatThrownBy(() -> policy.requireMiniMockExamAiAllowed(freeUser.getId()))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("Pro");
        policy.requireMiniMockExamAiAllowed(proUser.getId());
    }
}
