package com.aprovaflow.ai;

import com.aprovaflow.common.exception.BusinessRuleException;
import com.aprovaflow.common.exception.ServiceUnavailableException;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import org.springframework.stereotype.Service;

/**
 * Orquestra o uso de IA garantindo política fail-closed, reserva em duas fases e auditoria sem queimar cota em falhas externas.
 */
@Service
public class AiGatewayService {

    private final AiQuotaReservationService reservationService;
    private final AiClient aiClient;
    private final AiProperties aiProperties;

    public AiGatewayService(
            AiQuotaReservationService reservationService,
            AiClient aiClient,
            AiProperties aiProperties) {
        this.reservationService = reservationService;
        this.aiClient = aiClient;
        this.aiProperties = aiProperties;
    }

    public AiExecutionResult execute(
            UUID userId,
            AiOperation operation,
            String action,
            AiGenerationRequest request) {
        return executeAndParse(userId, operation, action, request, Function.identity()).execution();
    }

    public <T> ParsedExecution<T> executeAndParse(
            UUID userId,
            AiOperation operation,
            String action,
            AiGenerationRequest request,
            Function<AiGenerationResult, T> responseParser) {
        Objects.requireNonNull(responseParser, "responseParser é obrigatório.");
        if (!aiProperties.enabled() || !aiClient.isConfigured()) {
            throw new ServiceUnavailableException(
                    "Os recursos de IA estão indisponíveis ou não configurados no momento.");
        }

        AiQuotaReservationService.AiReservation reservation =
                reservationService.reserveSlot(userId, operation, action);

        AiGenerationResult generation = invokeProvider(reservation, request);
        T parsed = parseOrFail(reservation.logId(), generation, responseParser);
        reservationService.markCompleted(reservation.logId(), generation);

        AiExecutionResult execution = new AiExecutionResult(
                reservation.logId(),
                reservation.planType(),
                reservation.model(),
                reservation.usageMonth(),
                generation);
        return new ParsedExecution<>(execution, parsed);
    }

    private AiGenerationResult invokeProvider(
            AiQuotaReservationService.AiReservation reservation,
            AiGenerationRequest request) {
        try {
            return aiClient.generate(reservation.model().modelName(), request);
        } catch (ServiceUnavailableException ex) {
            markFailedSafely(reservation.logId(), ex);
            String sanitizedMessage = aiProperties.redactSecret(ex.getMessage());
            if (!sanitizedMessage.equals(ex.getMessage())) {
                throw new ServiceUnavailableException(sanitizedMessage);
            }
            throw ex;
        } catch (RuntimeException ex) {
            markFailedSafely(reservation.logId(), ex);
            throw new ServiceUnavailableException(
                    "O provedor de IA falhou ao processar a solicitação. Sua cota mensal não foi consumida.");
        }
    }

    private <T> T parseOrFail(
            UUID logId,
            AiGenerationResult generation,
            Function<AiGenerationResult, T> responseParser) {
        try {
            return responseParser.apply(generation);
        } catch (BusinessRuleException | ServiceUnavailableException ex) {
            markFailedSafely(logId, ex);
            throw ex;
        } catch (RuntimeException ex) {
            markFailedSafely(logId, ex);
            throw new ServiceUnavailableException(
                    "A resposta da IA não pôde ser estruturada. Sua cota mensal não foi consumida.");
        }
    }

    private void markFailedSafely(UUID logId, RuntimeException failure) {
        String safeSummary = failure.getMessage();
        if (safeSummary == null || safeSummary.isBlank()) {
            safeSummary = failure.getClass().getSimpleName();
        }
        try {
            reservationService.markFailed(logId, safeSummary);
        } catch (RuntimeException ignored) {
            // Não mascara a exceção original de disponibilidade/validação.
        }
    }

    public record ParsedExecution<T>(AiExecutionResult execution, T payload) {}
}
