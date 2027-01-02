package com.aprovaflow.user;

import com.aprovaflow.auth.UserOwnedResources;
import com.aprovaflow.common.exception.BusinessRuleException;
import com.aprovaflow.dashboard.AnalyticsRange;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;

@Service
public class PlanLimitsPolicy {

    public static final int FREE_MAX_PLANS = 1;
    public static final int FREE_SESSION_HISTORY_DAYS = 7;
    public static final int FREE_MAX_ERROR_NOTES = 10;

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
        return student.effectivePlanType(clock.instant());
    }

    public void requirePlanCreationAllowed(UUID userId, long currentPlansCount) {
        if (resolvePlanType(userId) == PlanType.FREE && currentPlansCount >= FREE_MAX_PLANS) {
            throw new BusinessRuleException(
                    "O plano Free permite até 1 edital. Faça upgrade para o plano Pro para gerenciar múltiplos editais.");
        }
    }

    public void requireErrorNoteCreationAllowed(UUID userId, long currentErrorNotesCount) {
        if (resolvePlanType(userId) == PlanType.FREE && currentErrorNotesCount >= FREE_MAX_ERROR_NOTES) {
            throw new BusinessRuleException(
                    "O plano Free permite até "
                            + FREE_MAX_ERROR_NOTES
                            + " anotações no Caderno de Erros. Faça upgrade para o plano Pro para registrar anotações ilimitadas.");
        }
    }

    public Integer maxErrorNotesFor(UUID userId) {
        return resolvePlanType(userId) == PlanType.PRO ? null : FREE_MAX_ERROR_NOTES;
    }

    public void requireErrorNoteCardTypeAllowed(
            UUID userId, com.aprovaflow.study.FlashcardType cardType) {
        if (cardType == com.aprovaflow.study.FlashcardType.CLOZE
                && resolvePlanType(userId) == PlanType.FREE) {
            throw new BusinessRuleException(
                    "Flashcards com Lacuna (Cloze) para Lei Seca são exclusivos do plano Pro. Use o formato Pergunta/Resposta ou faça upgrade para o Pro.");
        }
    }

    public void requireMultimodalFlashcardsAllowed(UUID userId) {
        if (resolvePlanType(userId) != PlanType.PRO) {
            throw new BusinessRuleException(
                    "Gerar flashcards a partir de print/foto de questão é exclusivo do plano Pro. Cole o texto manualmente ou faça upgrade para o Pro.");
        }
    }

    public void requireMiniMockExamAiAllowed(UUID userId) {
        if (resolvePlanType(userId) != PlanType.PRO) {
            throw new BusinessRuleException(
                    "O Mini-simulado inédito com IA a partir dos seus erros é exclusivo do plano Pro.");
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

    public void requireAnalyticsWindowAllowed(
            UUID userId,
            AnalyticsRange range,
            LocalDate startDate,
            LocalDate endDate,
            LocalDate todayUtc) {
        if (resolvePlanType(userId) != PlanType.FREE) {
            return;
        }
        if (range == AnalyticsRange.ALL || range == AnalyticsRange.CUSTOM) {
            throw new BusinessRuleException(
                    "O histórico estendido ("
                            + range.name().toLowerCase(Locale.ROOT)
                            + ") é exclusivo do plano Pro.");
        }
        long windowDays = ChronoUnit.DAYS.between(startDate, endDate) + 1L;
        LocalDate earliestFreeDate = todayUtc.minusDays(FREE_SESSION_HISTORY_DAYS - 1L);
        if (windowDays > FREE_SESSION_HISTORY_DAYS || startDate.isBefore(earliestFreeDate)) {
            throw new BusinessRuleException(
                    "No plano Free você acompanha apenas os últimos "
                            + FREE_SESSION_HISTORY_DAYS
                            + " dias. Faça upgrade para o plano Pro para navegar em todo o histórico.");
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
