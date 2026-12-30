package com.aprovaflow.plan;

import com.aprovaflow.common.exception.BusinessRuleException;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Pattern;

@Entity
@Table(name = "subjects")
public class Subject {

    public static final int MAX_NAME_LENGTH = 150;
    public static final int MIN_WEIGHT = 1;
    public static final int MAX_WEIGHT = 3;
    private static final Pattern HEX_COLOR_PATTERN = Pattern.compile("^#[0-9A-F]{6}$");

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "plan_id", nullable = false, updatable = false)
    private UUID planId;

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Column(name = "name", nullable = false, length = MAX_NAME_LENGTH)
    private String name;

    @Column(name = "color_hex", nullable = false, length = 7)
    private String colorHex;

    @Column(name = "weight", nullable = false)
    private int weight;

    @Column(name = "cycle_order", nullable = false)
    private int cycleOrder;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Subject() {
        // Exigido pelo JPA.
    }

    private Subject(
            UUID id,
            UUID planId,
            UUID userId,
            String name,
            String colorHex,
            int weight,
            int cycleOrder,
            Instant createdAt,
            Instant updatedAt) {
        this.id = Objects.requireNonNull(id, "id não pode ser nulo");
        this.planId = Objects.requireNonNull(planId, "planId não pode ser nulo");
        this.userId = Objects.requireNonNull(userId, "userId não pode ser nulo");
        this.name = name;
        this.colorHex = colorHex;
        this.weight = weight;
        this.cycleOrder = cycleOrder;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    public static Subject create(
            UUID planId,
            UUID userId,
            String rawName,
            String rawColorHex,
            int weight,
            int cycleOrder,
            Instant now) {
        if (planId == null || userId == null) {
            throw new BusinessRuleException("O edital e o estudante da matéria são obrigatórios.");
        }
        Instant timestamp = requireTimestamp(now);
        String normalizedName = normalizeName(rawName);
        String normalizedColor = normalizeColorHex(rawColorHex);
        int validatedWeight = validateWeight(weight);
        int validatedOrder = validateCycleOrder(cycleOrder);

        return new Subject(
                UUID.randomUUID(),
                planId,
                userId,
                normalizedName,
                normalizedColor,
                validatedWeight,
                validatedOrder,
                timestamp,
                timestamp);
    }

    public void updateDetails(String rawName, String rawColorHex, int newWeight, Instant now) {
        Instant timestamp = requireTimestamp(now);
        String normalizedName = normalizeName(rawName);
        String normalizedColor = normalizeColorHex(rawColorHex);
        int validatedWeight = validateWeight(newWeight);

        this.name = normalizedName;
        this.colorHex = normalizedColor;
        this.weight = validatedWeight;
        this.updatedAt = timestamp;
    }

    public void updateCycleOrder(int newCycleOrder, Instant now) {
        Instant timestamp = requireTimestamp(now);
        this.cycleOrder = validateCycleOrder(newCycleOrder);
        this.updatedAt = timestamp;
    }

    private static String normalizeName(String rawName) {
        if (rawName == null) {
            throw new BusinessRuleException("O nome da matéria é obrigatório.");
        }
        String trimmed = rawName.trim();
        if (trimmed.isEmpty()) {
            throw new BusinessRuleException("O nome da matéria é obrigatório.");
        }
        if (trimmed.length() > MAX_NAME_LENGTH) {
            throw new BusinessRuleException(
                    "O nome da matéria deve ter no máximo " + MAX_NAME_LENGTH + " caracteres.");
        }
        return trimmed;
    }

    private static String normalizeColorHex(String rawColorHex) {
        if (rawColorHex == null) {
            throw new BusinessRuleException("A cor da matéria deve estar no formato #RRGGBB.");
        }
        String normalized = rawColorHex.trim().toUpperCase(Locale.ROOT);
        if (!HEX_COLOR_PATTERN.matcher(normalized).matches()) {
            throw new BusinessRuleException("A cor da matéria deve estar no formato #RRGGBB.");
        }
        return normalized;
    }

    private static int validateWeight(int weight) {
        if (weight < MIN_WEIGHT || weight > MAX_WEIGHT) {
            throw new BusinessRuleException("O peso da matéria deve ser entre 1 e 3.");
        }
        return weight;
    }

    private static int validateCycleOrder(int cycleOrder) {
        if (cycleOrder < 0) {
            throw new BusinessRuleException("A ordem da matéria no ciclo não pode ser negativa.");
        }
        return cycleOrder;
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

    public UUID getPlanId() {
        return planId;
    }

    public UUID getUserId() {
        return userId;
    }

    public String getName() {
        return name;
    }

    public String getColorHex() {
        return colorHex;
    }

    public int getWeight() {
        return weight;
    }

    public int getCycleOrder() {
        return cycleOrder;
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
        if (!(o instanceof Subject other)) {
            return false;
        }
        return id != null && Objects.equals(id, other.id);
    }

    @Override
    public int hashCode() {
        return id != null ? id.hashCode() : getClass().hashCode();
    }
}
