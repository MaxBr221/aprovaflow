package com.aprovaflow.ai;

import com.aprovaflow.user.PlanType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

@Entity
@Table(name = "ai_usage_logs")
public class AiUsageLog {

    private static final int MAX_ACTION_LENGTH = 60;
    private static final int MAX_MODEL_NAME_LENGTH = 80;
    private static final int MAX_ERROR_SUMMARY_LENGTH = 240;

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Enumerated(EnumType.STRING)
    @Column(name = "operation", nullable = false, updatable = false, length = 40)
    private AiOperation operation;

    @Column(name = "action", nullable = false, updatable = false, length = 60)
    private String action;

    @Column(name = "usage_month", nullable = false, updatable = false, length = 7)
    private String usageMonth;

    @Enumerated(EnumType.STRING)
    @Column(name = "plan_type", nullable = false, updatable = false, length = 20)
    private PlanType planType;

    @Column(name = "model_name", nullable = false, updatable = false, length = 80)
    private String modelName;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private AiUsageStatus status;

    @Column(name = "input_tokens")
    private Integer inputTokens;

    @Column(name = "output_tokens")
    private Integer outputTokens;

    @Column(name = "total_tokens")
    private Integer totalTokens;

    @Column(name = "error_summary", length = 240)
    private String errorSummary;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "finished_at")
    private Instant finishedAt;

    protected AiUsageLog() {}

    private AiUsageLog(
            UUID userId,
            AiOperation operation,
            String action,
            String usageMonth,
            PlanType planType,
            String modelName,
            Instant createdAt) {
        this.userId = Objects.requireNonNull(userId, "userId é obrigatório.");
        this.operation = Objects.requireNonNull(operation, "operation é obrigatória.");
        this.action = requireBounded(action, MAX_ACTION_LENGTH, "action");
        this.usageMonth = requireBounded(usageMonth, 7, "usageMonth");
        this.planType = Objects.requireNonNull(planType, "planType é obrigatório.");
        this.modelName = requireBounded(modelName, MAX_MODEL_NAME_LENGTH, "modelName");
        this.status = AiUsageStatus.PENDING;
        this.createdAt = Objects.requireNonNull(createdAt, "createdAt é obrigatório.");
    }

    public static AiUsageLog startPending(
            UUID userId,
            AiOperation operation,
            String action,
            String usageMonth,
            PlanType planType,
            String modelName,
            Instant now) {
        return new AiUsageLog(userId, operation, action, usageMonth, planType, modelName, now);
    }

    public void markCompleted(
            Integer inputTokens,
            Integer outputTokens,
            Integer totalTokens,
            Instant finishedAt) {
        if (this.status != AiUsageStatus.PENDING) {
            throw new IllegalStateException("Somente logs PENDING podem ser concluídos.");
        }
        this.status = AiUsageStatus.COMPLETED;
        this.inputTokens = sanitizeNonNegative(inputTokens);
        this.outputTokens = sanitizeNonNegative(outputTokens);
        this.totalTokens = sanitizeNonNegative(totalTokens);
        this.errorSummary = null;
        this.finishedAt = clampFinishedAt(finishedAt);
    }

    public void markFailed(String rawErrorSummary, Instant finishedAt) {
        if (this.status != AiUsageStatus.PENDING) {
            throw new IllegalStateException("Somente logs PENDING podem ser marcados como FAILED.");
        }
        this.status = AiUsageStatus.FAILED;
        this.errorSummary = truncateError(rawErrorSummary);
        this.finishedAt = clampFinishedAt(finishedAt);
    }

    public UUID getId() {
        return id;
    }

    public UUID getUserId() {
        return userId;
    }

    public AiOperation getOperation() {
        return operation;
    }

    public String getAction() {
        return action;
    }

    public String getUsageMonth() {
        return usageMonth;
    }

    public PlanType getPlanType() {
        return planType;
    }

    public String getModelName() {
        return modelName;
    }

    public AiUsageStatus getStatus() {
        return status;
    }

    public Integer getInputTokens() {
        return inputTokens;
    }

    public Integer getOutputTokens() {
        return outputTokens;
    }

    public Integer getTotalTokens() {
        return totalTokens;
    }

    public String getErrorSummary() {
        return errorSummary;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getFinishedAt() {
        return finishedAt;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof AiUsageLog other)) {
            return false;
        }
        return id != null && Objects.equals(id, other.id);
    }

    @Override
    public int hashCode() {
        return id != null ? id.hashCode() : getClass().hashCode();
    }

    private Instant clampFinishedAt(Instant rawFinishedAt) {
        Instant required = Objects.requireNonNull(rawFinishedAt, "finishedAt é obrigatório.");
        return required.isBefore(this.createdAt) ? this.createdAt : required;
    }

    private static String requireBounded(String raw, int maxLength, String fieldName) {
        if (raw == null || raw.isBlank()) {
            throw new IllegalArgumentException(fieldName + " é obrigatório.");
        }
        String trimmed = raw.trim();
        if (trimmed.length() > maxLength) {
            throw new IllegalArgumentException(
                    fieldName + " excede o limite de " + maxLength + " caracteres.");
        }
        return trimmed;
    }

    private static Integer sanitizeNonNegative(Integer value) {
        if (value == null || value < 0) {
            return null;
        }
        return value;
    }

    private static String truncateError(String raw) {
        if (raw == null || raw.isBlank()) {
            return "Falha na chamada ao provedor de IA.";
        }
        String singleLine = raw.replace('\r', ' ').replace('\n', ' ').trim();
        return singleLine.length() > MAX_ERROR_SUMMARY_LENGTH
                ? singleLine.substring(0, MAX_ERROR_SUMMARY_LENGTH)
                : singleLine;
    }
}
