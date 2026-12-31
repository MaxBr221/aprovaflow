package com.aprovaflow.user;

import com.aprovaflow.auth.UserOwnedResources;
import com.aprovaflow.common.exception.BusinessRuleException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;

@Service
public class PlanLimitsPolicy {

    public static final int FREE_MAX_PLANS = 1;
    public static final int FREE_SESSION_HISTORY_DAYS = 7;

    private static final List<String> FREE_ANALYTICS_RANGES = List.of("week");
    private static final List<String> PRO_ANALYTICS_RANGES =
            List.of("week", "month", "quarter", "year");
    private static final String USER_NOT_FOUND = "Estudante não encontrado.";

    private final UserRepository userRepository;
    private final Clock clock;

    public PlanLimitsPolicy(UserRepository userRepository, Clock clock) {
        this.userRepository = userRepository;
        this.clock = clock;
    }

    public PlanType resolvePlanType(UUID userId) {
        User student = UserOwnedResources.requireOwned(
                userRepository.findById(userId),
                USER_NOT_FOUND);
        return student.getPlanType();
    }

    public void requirePlanCreationAllowed(UUID userId, long currentPlansCount) {
        if (resolvePlanType(userId) == PlanType.FREE && currentPlansCount >= FREE_MAX_PLANS) {
            throw new BusinessRuleException(
                    "O plano Free permite até 1 edital. Faça upgrade para o plano Pro para gerenciar múltiplos editais.");
        }
    }

    public Optional<Instant> resolveSessionHistoryCutoff(UUID userId) {
        if (resolvePlanType(userId) == PlanType.PRO) {
            return Optional.empty();
        }
        LocalDate todayUtc = LocalDate.ofInstant(clock.instant(), ZoneOffset.UTC);
        Instant cutoff = todayUtc
                .minusDays(FREE_SESSION_HISTORY_DAYS - 1L)
                .atStartOfDay(ZoneOffset.UTC)
                .toInstant();
        return Optional.of(cutoff);
    }

    public void requireSessionMutationAllowed(UUID userId, Instant sessionFinishedAt) {
        resolveSessionHistoryCutoff(userId).ifPresent(cutoff -> {
            if (sessionFinishedAt.isBefore(cutoff)) {
                throw new BusinessRuleException(
                        "No plano Free, edição e exclusão de sessões ficam disponíveis apenas para os últimos "
                                + FREE_SESSION_HISTORY_DAYS
                                + " dias. Faça upgrade para o plano Pro para gerenciar todo o histórico.");
            }
        });
    }

    public void requireAnalyticsRangeAllowed(UUID userId, int rangeDays, String rangeLabel) {
        if (resolvePlanType(userId) == PlanType.FREE && rangeDays > FREE_SESSION_HISTORY_DAYS) {
            throw new BusinessRuleException(
                    "O histórico estendido (" + rangeLabel + ") é exclusivo do plano Pro.");
        }
    }

    public PlanEntitlementsResponse buildEntitlements(UUID userId, long currentPlansCount) {
        PlanType planType = resolvePlanType(userId);
        if (planType == PlanType.PRO) {
            return new PlanEntitlementsResponse(
                    PlanType.PRO,
                    null,
                    currentPlansCount,
                    true,
                    null,
                    PRO_ANALYTICS_RANGES);
        }
        return new PlanEntitlementsResponse(
                PlanType.FREE,
                FREE_MAX_PLANS,
                currentPlansCount,
                currentPlansCount < FREE_MAX_PLANS,
                FREE_SESSION_HISTORY_DAYS,
                FREE_ANALYTICS_RANGES);
    }
}
