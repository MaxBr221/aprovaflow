package com.aprovaflow.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.aprovaflow.common.exception.BusinessRuleException;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
class UserTest {

    private static final Instant NOW = Instant.parse("2026-12-26T18:00:00Z");
    private static final String BCRYPT_HASH = "$2a$10$N9qo8uLOickgx2ZMRZoMyeIjZAgcfl7p92ldGxad68LJZdL17lhWy";

    @Test
    void createLocalNormalizesFieldsAndAppliesDefaults() {
        User user = User.createLocal("  Maria Silva  ", "  Maria.Silva@Example.COM ", BCRYPT_HASH, NOW);

        assertThat(user.getId()).isNotNull();
        assertThat(user.getName()).isEqualTo("Maria Silva");
        assertThat(user.getEmail()).isEqualTo("maria.silva@example.com");
        assertThat(user.getPasswordHash()).isEqualTo(BCRYPT_HASH);
        assertThat(user.getAuthProvider()).isEqualTo(AuthProvider.LOCAL);
        assertThat(user.getPlanType()).isEqualTo(PlanType.FREE);
        assertThat(user.getWeeklyGoalMinutes()).isEqualTo(600);
        assertThat(user.getCurrentStreakDays()).isZero();
        assertThat(user.getLastStudyDate()).isNull();
        assertThat(user.getCreatedAt()).isEqualTo(NOW);
        assertThat(user.getUpdatedAt()).isEqualTo(NOW);
    }

    @Test
    void createGoogleAllowsNullPasswordHashAndAppliesDefaults() {
        User user = User.createGoogle("João Souza", "JOAO@EXAMPLE.COM", NOW);

        assertThat(user.getId()).isNotNull();
        assertThat(user.getName()).isEqualTo("João Souza");
        assertThat(user.getEmail()).isEqualTo("joao@example.com");
        assertThat(user.getPasswordHash()).isNull();
        assertThat(user.getAuthProvider()).isEqualTo(AuthProvider.GOOGLE);
        assertThat(user.getPlanType()).isEqualTo(PlanType.FREE);
        assertThat(user.getWeeklyGoalMinutes()).isEqualTo(600);
        assertThat(user.getCurrentStreakDays()).isZero();
        assertThat(user.getLastStudyDate()).isNull();
        assertThat(user.getCreatedAt()).isEqualTo(NOW);
        assertThat(user.getUpdatedAt()).isEqualTo(NOW);
    }

    @Test
    void rejectsInvalidNameEmailOrMissingLocalPasswordHash() {
        assertThatThrownBy(() -> User.createLocal("   ", "maria@example.com", BCRYPT_HASH, NOW))
                .isInstanceOf(BusinessRuleException.class);
        assertThatThrownBy(() -> User.createLocal("Maria", "invalido", BCRYPT_HASH, NOW))
                .isInstanceOf(BusinessRuleException.class);
        assertThatThrownBy(() -> User.createLocal("Maria", "maria@example.com", "   ", NOW))
                .isInstanceOf(BusinessRuleException.class);
        assertThatThrownBy(() -> User.createLocal("Maria", "maria@example.com", null, NOW))
                .isInstanceOf(BusinessRuleException.class);
        assertThatThrownBy(() -> User.createGoogle("João", null, NOW))
                .isInstanceOf(BusinessRuleException.class);
    }

    @Test
    void toStringMasksEmailAndPasswordHash() {
        User user = User.createLocal("Maria Silva", "maria@example.com", BCRYPT_HASH, NOW);

        String text = user.toString();

        assertThat(text).doesNotContain("maria@example.com");
        assertThat(text).doesNotContain(BCRYPT_HASH);
        assertThat(text).contains(user.getId().toString());
    }

    @Test
    void equalsAndHashCodeAreBasedOnId() {
        User first = User.createLocal("Maria", "maria@example.com", BCRYPT_HASH, NOW);
        User second = User.createLocal("Maria", "maria@example.com", BCRYPT_HASH, NOW);

        assertThat(first).isEqualTo(first);
        assertThat(first).isNotEqualTo(second);
        assertThat(first.hashCode()).isEqualTo(first.getId().hashCode());
    }

    @Test
    void updateProfileValidatesAtomicallyAndUpdatesTimestamp() {
        User user = User.createLocal("Maria", "maria@example.com", BCRYPT_HASH, NOW);
        Instant later = NOW.plusSeconds(3600);

        user.updateProfile("  Maria Atualizada  ", 10080, later);
        assertThat(user.getName()).isEqualTo("Maria Atualizada");
        assertThat(user.getWeeklyGoalMinutes()).isEqualTo(10080);
        assertThat(user.getUpdatedAt()).isEqualTo(later);

        // Falha atômica: se weeklyGoalMinutes falhar, name não deve ser mutado parcialmente
        assertThatThrownBy(() -> user.updateProfile("Nome Que Não Deve Salvar", 0, later.plusSeconds(60)))
                .isInstanceOf(BusinessRuleException.class);
        assertThat(user.getName()).isEqualTo("Maria Atualizada");
        assertThat(user.getWeeklyGoalMinutes()).isEqualTo(10080);
        assertThat(user.getUpdatedAt()).isEqualTo(later);

        assertThatThrownBy(() -> user.updateProfile(null, null, later))
                .isInstanceOf(BusinessRuleException.class);
        assertThatThrownBy(() -> user.updateProfile("Maria", 10081, later))
                .isInstanceOf(BusinessRuleException.class);
    }

    @Test
    void tracksEmailVerificationDefaultsAndSupportsLocalPasswordReset() {
        User local = User.createLocal("Maria", "maria@example.com", BCRYPT_HASH, NOW);
        User google = User.createGoogle("João", "joao@example.com", NOW);

        assertThat(local.isEmailVerified()).isFalse();
        assertThat(google.isEmailVerified()).isTrue();

        Instant verifiedAt = NOW.plusSeconds(300);
        local.markEmailVerified(verifiedAt);
        assertThat(local.isEmailVerified()).isTrue();
        assertThat(local.getUpdatedAt()).isEqualTo(verifiedAt);

        String newHash = "$2a$10$7EqJtq98hPqEX7fNZaFWoOhi5R0nH7s2k5h0bM7X3bZ6y3e2yQ5aW";
        Instant resetAt = verifiedAt.plusSeconds(600);
        local.resetLocalPassword(newHash, resetAt);
        assertThat(local.getPasswordHash()).isEqualTo(newHash);
        assertThat(local.getUpdatedAt()).isEqualTo(resetAt);

        assertThatThrownBy(() -> local.resetLocalPassword("   ", resetAt.plusSeconds(10)))
                .isInstanceOf(BusinessRuleException.class);
        assertThatThrownBy(() -> google.resetLocalPassword(newHash, resetAt))
                .isInstanceOf(BusinessRuleException.class);
    }

    @Test
    void recalculatesStreakDeterministicallyFromRemainingStudyDates() {
        User user = User.createLocal("Maria", "maria@example.com", BCRYPT_HASH, NOW);
        user.registerStudySession(LocalDate.of(2026, 12, 26), NOW);
        assertThat(user.getCurrentStreakDays()).isEqualTo(1);

        Instant later = NOW.plusSeconds(120);
        user.recalculateStudyStreak(
                List.of(
                        LocalDate.of(2026, 12, 28),
                        LocalDate.of(2026, 12, 27),
                        LocalDate.of(2026, 12, 27),
                        LocalDate.of(2026, 12, 25)),
                later);
        assertThat(user.getCurrentStreakDays()).isEqualTo(2);
        assertThat(user.getLastStudyDate()).isEqualTo(LocalDate.of(2026, 12, 28));
        assertThat(user.getUpdatedAt()).isEqualTo(later);

        user.recalculateStudyStreak(List.of(), later.plusSeconds(60));
        assertThat(user.getCurrentStreakDays()).isZero();
        assertThat(user.getLastStudyDate()).isNull();
    }

    @Test
    void preservesStreakAcrossConfiguredRestWeekdaysUpToTwoButBreaksOtherwise() {
        User user = User.createLocal("Maria", "maria@example.com", BCRYPT_HASH, NOW);

        // Máximo de 2 dias de folga na semana
        assertThatThrownBy(() -> user.updateProfile(
                null,
                null,
                List.of(DayOfWeek.FRIDAY, DayOfWeek.SATURDAY, DayOfWeek.SUNDAY),
                NOW))
                .isInstanceOf(BusinessRuleException.class);

        user.updateProfile(null, null, List.of(DayOfWeek.SUNDAY, DayOfWeek.SATURDAY), NOW);
        assertThat(user.getRestWeekdays()).containsExactly(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY);

        // Sexta (2026-12-25) -> pula sábado + domingo (2 folgas planejadas) -> segunda (2026-12-28) soma +1
        user.registerStudySession(LocalDate.of(2026, 12, 25), NOW);
        assertThat(user.getCurrentStreakDays()).isEqualTo(1);
        user.registerStudySession(LocalDate.of(2026, 12, 28), NOW.plusSeconds(60));
        assertThat(user.getCurrentStreakDays()).isEqualTo(2);
        assertThat(user.getLastStudyDate()).isEqualTo(LocalDate.of(2026, 12, 28));

        // Estudar normalmente na terça (2026-12-29) sobe para 3
        user.registerStudySession(LocalDate.of(2026, 12, 29), NOW.plusSeconds(120));
        assertThat(user.getCurrentStreakDays()).isEqualTo(3);

        // Pular quarta (2026-12-30, não é folga) até quinta (2026-12-31) quebra a ofensiva
        user.registerStudySession(LocalDate.of(2026, 12, 31), NOW.plusSeconds(180));
        assertThat(user.getCurrentStreakDays()).isEqualTo(1);

        // Estudar mesmo nos dias de folga também incrementa normalmente (qui 31 -> sex 1 -> sáb 2 -> dom 3 -> seg 4 = 5)
        user.registerStudySession(LocalDate.of(2027, 1, 1), NOW.plusSeconds(240));
        user.registerStudySession(LocalDate.of(2027, 1, 2), NOW.plusSeconds(300));
        user.registerStudySession(LocalDate.of(2027, 1, 3), NOW.plusSeconds(360));
        user.registerStudySession(LocalDate.of(2027, 1, 4), NOW.plusSeconds(420));
        assertThat(user.getCurrentStreakDays()).isEqualTo(5);

        // Recálculo determinístico preserva ponte sobre sábado+domingo e zera ponte ao limpar folgas
        List<LocalDate> datesWithWeekendBridge = List.of(
                LocalDate.of(2026, 12, 28),
                LocalDate.of(2026, 12, 25),
                LocalDate.of(2026, 12, 24));
        user.recalculateStudyStreak(datesWithWeekendBridge, NOW.plusSeconds(480));
        assertThat(user.getCurrentStreakDays()).isEqualTo(3);

        user.updateProfile(null, null, List.of(), NOW.plusSeconds(540));
        assertThat(user.getRestWeekdays()).isEmpty();
        user.recalculateStudyStreak(datesWithWeekendBridge, NOW.plusSeconds(600));
        assertThat(user.getCurrentStreakDays()).isEqualTo(1);
    }
}
