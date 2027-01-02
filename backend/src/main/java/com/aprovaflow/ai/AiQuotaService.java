package com.aprovaflow.ai;

import com.aprovaflow.auth.UserOwnedResources;
import com.aprovaflow.user.PlanType;
import com.aprovaflow.user.User;
import com.aprovaflow.user.UserRepository;
import java.time.Clock;
import java.util.EnumMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AiQuotaService {

    private static final String USER_NOT_FOUND = "Estudante não encontrado.";

    private final UserRepository userRepository;
    private final AiUsageLogRepository usageLogRepository;
    private final AiClient aiClient;
    private final AiProperties aiProperties;
    private final Clock clock;

    public AiQuotaService(
            UserRepository userRepository,
            AiUsageLogRepository usageLogRepository,
            AiClient aiClient,
            AiProperties aiProperties,
            Clock clock) {
        this.userRepository = userRepository;
        this.usageLogRepository = usageLogRepository;
        this.aiClient = aiClient;
        this.aiProperties = aiProperties;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public AiQuotaResponse getQuotaSummary(UUID userId) {
        User student = UserOwnedResources.requireOwned(
                userRepository.findById(userId),
                USER_NOT_FOUND);

        AiQuotaWindow window = AiQuotaWindow.current(clock, aiProperties.pendingReservationTtl());

        Map<AiOperation, Long> counts = new EnumMap<>(AiOperation.class);
        for (AiUsageLogRepository.OperationUsageProjection projection :
                usageLogRepository.countActiveUsageByMonth(
                        userId,
                        window.usageMonth(),
                        window.pendingCutoff())) {
            counts.put(projection.getOperation(), projection.getActiveCount());
        }

        PlanType planType = student.effectivePlanType(clock.instant());
        AiModelSelection model = aiProperties.modelSelectionFor(planType);
        return new AiQuotaResponse(
                planType,
                student.isEmailVerified(),
                aiProperties.enabled() && aiClient.isConfigured(),
                window.usageMonth(),
                window.resetsAt(),
                model.tier(),
                model.modelName(),
                buildOperationQuota(planType, AiOperation.EDITAL_EXTRACTION, counts),
                buildOperationQuota(planType, AiOperation.ANALYSIS, counts));
    }

    private AiQuotaResponse.OperationQuota buildOperationQuota(
            PlanType planType,
            AiOperation operation,
            Map<AiOperation, Long> counts) {
        long used = counts.getOrDefault(operation, 0L);
        int limit = aiProperties.monthlyLimitFor(planType, operation);
        int remaining = (int) Math.max(0L, limit - used);
        return new AiQuotaResponse.OperationQuota(used, limit, remaining);
    }
}
