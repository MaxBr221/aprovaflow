package com.aprovaflow.user;

import com.aprovaflow.common.exception.BusinessRuleException;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Collection;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

@Entity
@Table(name = "users")
public class User {

    public static final int DEFAULT_WEEKLY_GOAL_MINUTES = 600;
    public static final int MIN_WEEKLY_GOAL_MINUTES = 1;
    public static final int MAX_WEEKLY_GOAL_MINUTES = 10080;
    public static final int MAX_REST_WEEKDAYS = 2;
    public static final int MAX_NAME_LENGTH = 120;
    public static final int MAX_EMAIL_LENGTH = 254;
    public static final int MAX_PASSWORD_HASH_LENGTH = 255;

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "name", nullable = false, length = MAX_NAME_LENGTH)
    private String name;

    @Column(name = "email", nullable = false, length = MAX_EMAIL_LENGTH)
    private String email;

    @Column(name = "password_hash", length = MAX_PASSWORD_HASH_LENGTH)
    private String passwordHash;

    @Enumerated(EnumType.STRING)
    @Column(name = "auth_provider", nullable = false, length = 20)
    private AuthProvider authProvider;

    @Column(name = "email_verified", nullable = false)
    private boolean emailVerified;

    @Enumerated(EnumType.STRING)
    @Column(name = "plan_type", nullable = false, length = 20)
    private PlanType planType;

    @Column(name = "weekly_goal_minutes", nullable = false)
    private int weeklyGoalMinutes;

    @Column(name = "current_streak_days", nullable = false)
    private int currentStreakDays;

    @Column(name = "last_study_date")
    private LocalDate lastStudyDate;

    @Convert(converter = RestWeekdaysConverter.class)
    @Column(name = "rest_weekdays", length = 40)
    private Set<DayOfWeek> restWeekdays = EnumSet.noneOf(DayOfWeek.class);

    @Column(name = "pro_courtesy_expires_at")
    private Instant proCourtesyExpiresAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected User() {
        // Exigido pelo JPA.
    }

    private User(
            UUID id,
            String name,
            String email,
            String passwordHash,
            AuthProvider authProvider,
            boolean emailVerified,
            PlanType planType,
            int weeklyGoalMinutes,
            int currentStreakDays,
            LocalDate lastStudyDate,
            Instant createdAt,
            Instant updatedAt) {
        this.id = Objects.requireNonNull(id, "id não pode ser nulo");
        this.name = name;
        this.email = email;
        this.passwordHash = passwordHash;
        this.authProvider = Objects.requireNonNull(authProvider, "authProvider não pode ser nulo");
        this.emailVerified = emailVerified;
        this.planType = Objects.requireNonNull(planType, "planType não pode ser nulo");
        this.weeklyGoalMinutes = weeklyGoalMinutes;
        this.currentStreakDays = currentStreakDays;
        this.lastStudyDate = lastStudyDate;
        this.restWeekdays = EnumSet.noneOf(DayOfWeek.class);
        this.createdAt = Objects.requireNonNull(createdAt, "createdAt não pode ser nulo");
        this.updatedAt = Objects.requireNonNull(updatedAt, "updatedAt não pode ser nulo");
    }

    public static User createLocal(String rawName, String rawEmail, String passwordHash, Instant now) {
        String normalizedName = normalizeName(rawName);
        String normalizedEmail = normalizeEmail(rawEmail);
        String normalizedHash = requirePasswordHash(passwordHash);
        Instant timestamp = requireTimestamp(now);

        return new User(
                UUID.randomUUID(),
                normalizedName,
                normalizedEmail,
                normalizedHash,
                AuthProvider.LOCAL,
                false,
                PlanType.FREE,
                DEFAULT_WEEKLY_GOAL_MINUTES,
                0,
                null,
                timestamp,
                timestamp);
    }

    public static User createGoogle(String rawName, String rawEmail, Instant now) {
        String normalizedName = normalizeName(rawName);
        String normalizedEmail = normalizeEmail(rawEmail);
        Instant timestamp = requireTimestamp(now);

        return new User(
                UUID.randomUUID(),
                normalizedName,
                normalizedEmail,
                null,
                AuthProvider.GOOGLE,
                true,
                PlanType.FREE,
                DEFAULT_WEEKLY_GOAL_MINUTES,
                0,
                null,
                timestamp,
                timestamp);
    }

    public void updateProfile(String rawName, Integer newWeeklyGoalMinutes, Instant now) {
        updateProfile(rawName, newWeeklyGoalMinutes, null, now);
    }

    public void updateProfile(
            String rawName,
            Integer newWeeklyGoalMinutes,
            Collection<DayOfWeek> newRestWeekdays,
            Instant now) {
        Instant timestamp = requireTimestamp(now);
        boolean hasRestChange = newRestWeekdays != null;
        if (rawName == null && newWeeklyGoalMinutes == null && !hasRestChange) {
            throw new BusinessRuleException("Informe ao menos um campo para atualizar.");
        }

        String resolvedName = rawName != null ? normalizeName(rawName) : this.name;
        int resolvedGoal = newWeeklyGoalMinutes != null
                ? validateWeeklyGoalMinutes(newWeeklyGoalMinutes)
                : this.weeklyGoalMinutes;
        EnumSet<DayOfWeek> resolvedRestWeekdays = hasRestChange
                ? validateRestWeekdays(newRestWeekdays)
                : null;

        this.name = resolvedName;
        this.weeklyGoalMinutes = resolvedGoal;
        if (resolvedRestWeekdays != null) {
            this.restWeekdays = resolvedRestWeekdays;
        }
        this.updatedAt = timestamp;
    }

    private static EnumSet<DayOfWeek> validateRestWeekdays(Collection<DayOfWeek> days) {
        EnumSet<DayOfWeek> normalized = EnumSet.noneOf(DayOfWeek.class);
        for (DayOfWeek day : days) {
            if (day == null) {
                throw new BusinessRuleException("Dia de folga inválido.");
            }
            normalized.add(day);
        }
        if (normalized.size() > MAX_REST_WEEKDAYS) {
            throw new BusinessRuleException(
                    "Você pode escolher no máximo " + MAX_REST_WEEKDAYS + " dias de folga por semana.");
        }
        return normalized;
    }

    public void updatePlanType(PlanType newPlanType, Instant now) {
        if (newPlanType == null) {
            throw new BusinessRuleException("O tipo de plano é obrigatório.");
        }
        Instant timestamp = requireTimestamp(now);
        this.planType = newPlanType;
        this.proCourtesyExpiresAt = null;
        this.updatedAt = timestamp;
    }

    public void grantCourtesyPro(Instant expiresAt, Instant now) {
        Instant timestamp = requireTimestamp(now);
        if (expiresAt != null && !expiresAt.isAfter(timestamp)) {
            throw new BusinessRuleException("A validade da cortesia Pro deve ser uma data futura.");
        }
        this.planType = PlanType.PRO;
        this.proCourtesyExpiresAt = expiresAt;
        this.updatedAt = timestamp;
    }

    public void revokeCourtesyPro(Instant now) {
        Instant timestamp = requireTimestamp(now);
        this.planType = PlanType.FREE;
        this.proCourtesyExpiresAt = null;
        this.updatedAt = timestamp;
    }

    public PlanType effectivePlanType(Instant now) {
        Instant timestamp = requireTimestamp(now);
        if (this.planType == PlanType.PRO
                && this.proCourtesyExpiresAt != null
                && !timestamp.isBefore(this.proCourtesyExpiresAt)) {
            return PlanType.FREE;
        }
        return this.planType;
    }

    public void registerStudySession(LocalDate studyDate, Instant now) {
        if (studyDate == null) {
            throw new BusinessRuleException("A data da sessão de estudo é obrigatória.");
        }
        Instant timestamp = requireTimestamp(now);

        if (this.lastStudyDate == null) {
            this.currentStreakDays = 1;
            this.lastStudyDate = studyDate;
        } else if (studyDate.equals(this.lastStudyDate.plusDays(1))
                || isRestDayBridge(this.lastStudyDate, studyDate)) {
            this.currentStreakDays += 1;
            this.lastStudyDate = studyDate;
        } else if (studyDate.isAfter(this.lastStudyDate.plusDays(1))) {
            this.currentStreakDays = 1;
            this.lastStudyDate = studyDate;
        }
        // Mesmo dia ou sessão retroativa (< lastStudyDate) preserva a ofensiva e a data mais recente.
        this.updatedAt = timestamp;
    }

    public void recalculateStudyStreak(Collection<LocalDate> studyDatesUtc, Instant now) {
        Instant timestamp = requireTimestamp(now);
        TreeSet<LocalDate> distinctDates = new TreeSet<>();
        if (studyDatesUtc != null) {
            for (LocalDate date : studyDatesUtc) {
                if (date != null) {
                    distinctDates.add(date);
                }
            }
        }
        if (distinctDates.isEmpty()) {
            this.currentStreakDays = 0;
            this.lastStudyDate = null;
            this.updatedAt = timestamp;
            return;
        }

        LocalDate latest = distinctDates.last();
        LocalDate earliest = distinctDates.first();
        Set<DayOfWeek> restSet = safeRestWeekdays();
        int streak = 0;
        LocalDate cursor = latest;
        while (!cursor.isBefore(earliest)) {
            if (distinctDates.contains(cursor)) {
                streak++;
                cursor = cursor.minusDays(1);
                continue;
            }
            if (restSet.contains(cursor.getDayOfWeek())) {
                cursor = cursor.minusDays(1);
                continue;
            }
            break;
        }

        this.currentStreakDays = streak;
        this.lastStudyDate = latest;
        this.updatedAt = timestamp;
    }

    private boolean isRestDayBridge(LocalDate previousDate, LocalDate nextDate) {
        Set<DayOfWeek> restSet = safeRestWeekdays();
        if (restSet.isEmpty() || !nextDate.isAfter(previousDate.plusDays(1))) {
            return false;
        }
        long skippedDays = ChronoUnit.DAYS.between(previousDate, nextDate) - 1;
        if (skippedDays > restSet.size()) {
            return false;
        }
        LocalDate cursor = previousDate.plusDays(1);
        while (cursor.isBefore(nextDate)) {
            if (!restSet.contains(cursor.getDayOfWeek())) {
                return false;
            }
            cursor = cursor.plusDays(1);
        }
        return true;
    }

    private Set<DayOfWeek> safeRestWeekdays() {
        return restWeekdays == null ? Set.of() : restWeekdays;
    }

    private static int validateWeeklyGoalMinutes(int minutes) {
        if (minutes < MIN_WEEKLY_GOAL_MINUTES || minutes > MAX_WEEKLY_GOAL_MINUTES) {
            throw new BusinessRuleException(
                    "A meta semanal deve estar entre "
                            + MIN_WEEKLY_GOAL_MINUTES
                            + " e "
                            + MAX_WEEKLY_GOAL_MINUTES
                            + " minutos.");
        }
        return minutes;
    }

    private static String normalizeName(String rawName) {
        if (rawName == null) {
            throw new BusinessRuleException("Nome é obrigatório.");
        }
        String trimmed = rawName.trim();
        if (trimmed.isEmpty()) {
            throw new BusinessRuleException("Nome é obrigatório.");
        }
        if (trimmed.length() > MAX_NAME_LENGTH) {
            throw new BusinessRuleException("Nome deve ter no máximo " + MAX_NAME_LENGTH + " caracteres.");
        }
        return trimmed;
    }

    private static String normalizeEmail(String rawEmail) {
        if (rawEmail == null) {
            throw new BusinessRuleException("E-mail é obrigatório.");
        }
        String normalized = rawEmail.trim().toLowerCase(Locale.ROOT);
        if (normalized.isEmpty() || normalized.length() > MAX_EMAIL_LENGTH) {
            throw new BusinessRuleException("E-mail inválido.");
        }
        int atIndex = normalized.indexOf('@');
        if (atIndex <= 0
                || atIndex != normalized.lastIndexOf('@')
                || atIndex == normalized.length() - 1
                || normalized.chars().anyMatch(Character::isWhitespace)) {
            throw new BusinessRuleException("E-mail inválido.");
        }
        String domain = normalized.substring(atIndex + 1);
        if (!domain.contains(".") || domain.startsWith(".") || domain.endsWith(".")) {
            throw new BusinessRuleException("E-mail inválido.");
        }
        return normalized;
    }

    private static String requirePasswordHash(String passwordHash) {
        if (passwordHash == null || passwordHash.trim().isEmpty()) {
            throw new BusinessRuleException("Hash de senha é obrigatório para cadastro local.");
        }
        if (passwordHash.length() > MAX_PASSWORD_HASH_LENGTH) {
            throw new BusinessRuleException("Hash de senha excede o tamanho permitido.");
        }
        return passwordHash;
    }

    private static Instant requireTimestamp(Instant now) {
        if (now == null) {
            throw new BusinessRuleException("Timestamp é obrigatório.");
        }
        return now;
    }

    public UUID getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public String getEmail() {
        return email;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public void markEmailVerified(Instant now) {
        Instant timestamp = requireTimestamp(now);
        this.emailVerified = true;
        this.updatedAt = timestamp;
    }

    public void resetLocalPassword(String newPasswordHash, Instant now) {
        if (this.authProvider != AuthProvider.LOCAL) {
            throw new BusinessRuleException(
                    "Apenas acessos com login por e-mail e senha podem redefinir a senha.");
        }
        this.passwordHash = requirePasswordHash(newPasswordHash);
        this.updatedAt = requireTimestamp(now);
    }

    public boolean isEmailVerified() {
        return emailVerified;
    }

    public AuthProvider getAuthProvider() {
        return authProvider;
    }

    public PlanType getPlanType() {
        return planType;
    }

    public Instant getProCourtesyExpiresAt() {
        return proCourtesyExpiresAt;
    }

    public int getWeeklyGoalMinutes() {
        return weeklyGoalMinutes;
    }

    public int getCurrentStreakDays() {
        return currentStreakDays;
    }

    public LocalDate getLastStudyDate() {
        return lastStudyDate;
    }

    public List<DayOfWeek> getRestWeekdays() {
        if (restWeekdays == null || restWeekdays.isEmpty()) {
            return List.of();
        }
        return List.copyOf(EnumSet.copyOf(restWeekdays));
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof User other)) {
            return false;
        }
        return id != null && Objects.equals(id, other.id);
    }

    @Override
    public int hashCode() {
        return id != null ? id.hashCode() : getClass().hashCode();
    }

    @Override
    public String toString() {
        return "User{id=" + id
                + ", email='[REDACTED]'"
                + ", passwordHash='[REDACTED]'"
                + ", authProvider=" + authProvider
                + ", planType=" + planType
                + '}';
    }
}
