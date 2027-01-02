package com.aprovaflow.ai;

import com.aprovaflow.auth.UserOwnedResources;
import com.aprovaflow.common.exception.BusinessRuleException;
import com.aprovaflow.user.PlanType;
import com.aprovaflow.user.User;
import com.aprovaflow.user.UserRepository;
import java.time.Clock;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Executa reserva atômica em duas fases para impedir estouro de cota por concorrência sem manter locks de banco durante chamadas HTTP.
 */
@Service
public class AiQuotaReservationService {

    private static final String USER_NOT_FOUND = "Estudante não encontrado.";

    private final UserRepository userRepository;
    private final AiUsageLogRepository usageLogRepository;
    private final AiProperties aiProperties;
    private final Clock clock;

    public AiQuotaReservationService(
            UserRepository userRepository,
            AiUsageLogRepository usageLogRepository,
            AiProperties aiProperties,
            Clock clock) {
        this.userRepository = userRepository;
        this.usageLogRepository = usageLogRepository;
        this.aiProperties = aiProperties;
        this.clock = clock;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public AiReservation reserveSlot(UUID userId, AiOperation operation, String action) {
        if (operation == null) {
            throw new IllegalArgumentException("operation é obrigatória.");
        }
        User student = UserOwnedResources.requireOwned(
                userRepository.findByIdForUpdate(userId),
                USER_NOT_FOUND);

        if (!student.isEmailVerified()) {
            throw new BusinessRuleException(
                    "Confirme seu e-mail para utilizar os recursos de IA do AprovaFlow.");
        }

        AiQuotaWindow window = AiQuotaWindow.current(clock, aiProperties.pendingReservationTtl());
        PlanType planType = student.effectivePlanType(clock.instant());
        int limit = aiProperties.monthlyLimitFor(planType, operation);
        long activeUsed = usageLogRepository.countActiveUsage(
                userId,
                window.usageMonth(),
                operation,
                window.pendingCutoff());
        if (activeUsed >= limit) {
            throw new BusinessRuleException(buildQuotaExceededMessage(planType, operation, limit));
        }

        AiModelSelection model = aiProperties.modelSelectionFor(planType);
        AiUsageLog pending = AiUsageLog.startPending(
                userId,
                operation,
                action,
                window.usageMonth(),
                planType,
                model.modelName(),
                window.now());
        AiUsageLog saved = usageLogRepository.saveAndFlush(pending);

        return new AiReservation(saved.getId(), planType, model, window.usageMonth());
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void markCompleted(UUID logId, AiGenerationResult result) {
        AiUsageLog log = findRequiredLog(logId);
        log.markCompleted(
                result.inputTokens(),
                result.outputTokens(),
                result.totalTokens(),
                clock.instant());
        usageLogRepository.saveAndFlush(log);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void markFailed(UUID logId, String rawErrorSummary) {
        AiUsageLog log = findRequiredLog(logId);
        log.markFailed(aiProperties.redactSecret(rawErrorSummary), clock.instant());
        usageLogRepository.saveAndFlush(log);
    }

    private AiUsageLog findRequiredLog(UUID logId) {
        return usageLogRepository.findById(logId)
                .orElseThrow(() -> new IllegalStateException("Registro de uso de IA não encontrado: " + logId));
    }

    private static String buildQuotaExceededMessage(PlanType planType, AiOperation operation, int limit) {
        String featureLabel = operation.featureLabel();
        return switch (planType) {
            case FREE -> "Você atingiu o limite mensal de " + limit + " " + featureLabel
                    + " do plano Free. Faça upgrade para o plano Pro para ampliar sua cota.";
            case PRO -> "Você atingiu o limite mensal de " + limit + " " + featureLabel
                    + " do plano Pro para este mês UTC.";
        };
    }

    public record AiReservation(
            UUID logId,
            PlanType planType,
            AiModelSelection model,
            String usageMonth) {}
}
