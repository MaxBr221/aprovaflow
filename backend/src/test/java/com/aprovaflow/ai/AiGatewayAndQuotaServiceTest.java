package com.aprovaflow.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.aprovaflow.common.exception.BusinessRuleException;
import com.aprovaflow.common.exception.ResourceNotFoundException;
import com.aprovaflow.common.exception.ServiceUnavailableException;
import com.aprovaflow.user.PlanType;
import com.aprovaflow.user.User;
import com.aprovaflow.user.UserRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

@Tag("unit")
class AiGatewayAndQuotaServiceTest {

    private static final String BCRYPT_HASH =
            "$2a$10$N9qo8uLOickgx2ZMRZoMyeIjZAgcfl7p92ldGxad68LJZdL17lhWy";
    private static final Instant INITIAL_NOW = Instant.parse("2026-12-30T15:00:00Z");

    private UserRepository userRepository;
    private AiUsageLogRepository usageLogRepository;
    private List<AiUsageLog> storedLogs;
    private Map<UUID, User> storedUsers;
    private AiTestFixtures.MutableTestClock clock;
    private RecordingAiClient aiClient;

    @BeforeEach
    void setUp() {
        clock = new AiTestFixtures.MutableTestClock(INITIAL_NOW);
        storedLogs = new ArrayList<>();
        storedUsers = new java.util.HashMap<>();
        userRepository = mock(UserRepository.class);
        usageLogRepository = mock(AiUsageLogRepository.class);
        aiClient = new RecordingAiClient();

        when(userRepository.findById(any()))
                .thenAnswer(inv -> Optional.ofNullable(storedUsers.get(inv.getArgument(0))));
        when(userRepository.findByIdForUpdate(any()))
                .thenAnswer(inv -> Optional.ofNullable(storedUsers.get(inv.getArgument(0))));

        when(usageLogRepository.saveAndFlush(any(AiUsageLog.class))).thenAnswer(inv -> {
            AiUsageLog log = inv.getArgument(0);
            if (log.getId() == null) {
                ReflectionTestUtils.setField(log, "id", UUID.randomUUID());
            }
            storedLogs.removeIf(existing -> existing.getId().equals(log.getId()));
            storedLogs.add(log);
            return log;
        });

        when(usageLogRepository.findById(any())).thenAnswer(inv -> {
            UUID id = inv.getArgument(0);
            return storedLogs.stream().filter(l -> l.getId().equals(id)).findFirst();
        });

        when(usageLogRepository.countActiveUsage(any(), anyString(), any(), any())).thenAnswer(inv -> {
            UUID userId = inv.getArgument(0);
            String usageMonth = inv.getArgument(1);
            AiOperation operation = inv.getArgument(2);
            Instant cutoff = inv.getArgument(3);
            return storedLogs.stream()
                    .filter(l -> l.getUserId().equals(userId))
                    .filter(l -> l.getUsageMonth().equals(usageMonth))
                    .filter(l -> l.getOperation() == operation)
                    .filter(l -> isActiveLog(l, cutoff))
                    .count();
        });

        when(usageLogRepository.countActiveUsageByMonth(any(), anyString(), any())).thenAnswer(inv -> {
            UUID userId = inv.getArgument(0);
            String usageMonth = inv.getArgument(1);
            Instant cutoff = inv.getArgument(2);
            java.util.EnumMap<AiOperation, Long> counts = new java.util.EnumMap<>(AiOperation.class);
            for (AiUsageLog log : storedLogs) {
                if (log.getUserId().equals(userId)
                        && log.getUsageMonth().equals(usageMonth)
                        && isActiveLog(log, cutoff)) {
                    counts.merge(log.getOperation(), 1L, Long::sum);
                }
            }
            return counts.entrySet().stream()
                    .<AiUsageLogRepository.OperationUsageProjection>map(entry ->
                            new StubProjection(entry.getKey(), entry.getValue()))
                    .toList();
        });
    }

    @Test
    void rejectsFailClosedWith503WhenAiIsDisabledOrClientUnconfigured() {
        User user = createStudent(PlanType.FREE, true);

        AiProperties disabledProps = AiTestFixtures.defaultProperties(false, "secret-key");
        AiGatewayService disabledGateway = buildGateway(disabledProps);

        assertThatThrownBy(() -> disabledGateway.execute(
                user.getId(),
                AiOperation.EDITAL_EXTRACTION,
                "EDITAL_EXTRACTION",
                new AiGenerationRequest("prompt", null, null)))
                .isInstanceOf(ServiceUnavailableException.class);

        aiClient.setConfigured(false);
        AiProperties enabledProps = AiTestFixtures.defaultProperties(true, "secret-key");
        AiGatewayService unconfiguredClientGateway = buildGateway(enabledProps);

        assertThatThrownBy(() -> unconfiguredClientGateway.execute(
                user.getId(),
                AiOperation.ANALYSIS,
                "TACTICAL_PLAN",
                new AiGenerationRequest("prompt", null, null)))
                .isInstanceOf(ServiceUnavailableException.class);

        assertThat(aiClient.recordedModels()).isEmpty();
        assertThat(storedLogs).isEmpty();
    }

    @Test
    void rejectsPendingTtlShorterThanTimeout() {
        assertThatThrownBy(() -> new AiProperties(
                true,
                "secret-key",
                "https://generativelanguage.googleapis.com",
                "2026-05-20",
                "gemini-3.5-flash-lite",
                "gemini-3.8-flash",
                "",
                Duration.ofSeconds(45),
                Duration.ofSeconds(20),
                1,
                3,
                20,
                60))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("pendingReservationTtl");
    }

    @Test
    void blocksUnverifiedEmailAndUnknownStudentWithoutCallingProvider() {
        AiProperties props = AiTestFixtures.defaultProperties(true, "secret-key");
        AiGatewayService gateway = buildGateway(props);
        AiQuotaService quotaService = buildQuotaService(props);

        User unverified = createStudent(PlanType.FREE, false);

        assertThatThrownBy(() -> gateway.execute(
                unverified.getId(),
                AiOperation.EDITAL_EXTRACTION,
                "EDITAL_EXTRACTION",
                new AiGenerationRequest("prompt", null, null)))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("Confirme seu e-mail");

        AiQuotaResponse quota = quotaService.getQuotaSummary(unverified.getId());
        assertThat(quota.emailVerified()).isFalse();
        assertThat(quota.aiConfigured()).isTrue();
        assertThat(quota.editalExtraction().used()).isZero();
        assertThat(quota.editalExtraction().limit()).isEqualTo(1);

        UUID missingId = UUID.randomUUID();
        assertThatThrownBy(() -> quotaService.getQuotaSummary(missingId))
                .isInstanceOf(ResourceNotFoundException.class);

        assertThat(aiClient.recordedModels()).isEmpty();
        assertThat(storedLogs).isEmpty();
    }

    @Test
    void enforcesFreeQuotasRoutesEconomicModelAndResetsAtNextUtcMonth() {
        AiProperties props = AiTestFixtures.defaultProperties(true, "secret-key");
        AiGatewayService gateway = buildGateway(props);
        AiQuotaService quotaService = buildQuotaService(props);
        User freeStudent = createStudent(PlanType.FREE, true);

        AiExecutionResult firstExtraction = gateway.execute(
                freeStudent.getId(),
                AiOperation.EDITAL_EXTRACTION,
                "EDITAL_EXTRACTION",
                new AiGenerationRequest("edital pdf text", null, null));

        assertThat(firstExtraction.modelTier()).isEqualTo(AiModelTier.ECONOMIC);
        assertThat(firstExtraction.modelName()).isEqualTo("gemini-3.5-flash-lite");
        assertThat(firstExtraction.usageMonth()).isEqualTo("2026-12");

        assertThatThrownBy(() -> gateway.execute(
                freeStudent.getId(),
                AiOperation.EDITAL_EXTRACTION,
                "EDITAL_EXTRACTION",
                new AiGenerationRequest("second edital", null, null)))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("Free");

        for (int i = 0; i < 3; i++) {
            gateway.execute(
                    freeStudent.getId(),
                    AiOperation.ANALYSIS,
                    "TACTICAL_PLAN",
                    new AiGenerationRequest("analysis " + i, null, null));
        }

        assertThatThrownBy(() -> gateway.execute(
                freeStudent.getId(),
                AiOperation.ANALYSIS,
                "CRITICAL_TOPIC_SUMMARY",
                new AiGenerationRequest("fourth analysis", null, null)))
                .isInstanceOf(BusinessRuleException.class);

        AiQuotaResponse decemberQuota = quotaService.getQuotaSummary(freeStudent.getId());
        assertThat(decemberQuota.usageMonth()).isEqualTo("2026-12");
        assertThat(decemberQuota.resetsAt()).isEqualTo(Instant.parse("2027-01-01T00:00:00Z"));
        assertThat(decemberQuota.editalExtraction()).isEqualTo(new AiQuotaResponse.OperationQuota(1, 1, 0));
        assertThat(decemberQuota.analysis()).isEqualTo(new AiQuotaResponse.OperationQuota(3, 3, 0));

        clock.setInstant(Instant.parse("2027-01-01T00:00:01Z"));
        AiQuotaResponse januaryQuota = quotaService.getQuotaSummary(freeStudent.getId());
        assertThat(januaryQuota.usageMonth()).isEqualTo("2027-01");
        assertThat(januaryQuota.resetsAt()).isEqualTo(Instant.parse("2027-02-01T00:00:00Z"));
        assertThat(januaryQuota.editalExtraction()).isEqualTo(new AiQuotaResponse.OperationQuota(0, 1, 1));
        assertThat(januaryQuota.analysis()).isEqualTo(new AiQuotaResponse.OperationQuota(0, 3, 3));

        AiExecutionResult januaryCall = gateway.execute(
                freeStudent.getId(),
                AiOperation.EDITAL_EXTRACTION,
                "EDITAL_EXTRACTION",
                new AiGenerationRequest("edital jan", null, null));
        assertThat(januaryCall.usageMonth()).isEqualTo("2027-01");
    }

    @Test
    void proStudentRoutesToStandardModelWithExtendedMonthlyLimits() {
        AiProperties props = AiTestFixtures.defaultProperties(true, "secret-key");
        AiGatewayService gateway = buildGateway(props);
        AiQuotaService quotaService = buildQuotaService(props);
        User proStudent = createStudent(PlanType.PRO, true);

        AiExecutionResult result = gateway.execute(
                proStudent.getId(),
                AiOperation.ANALYSIS,
                "TACTICAL_PLAN",
                new AiGenerationRequest("desempenho", null, null));

        assertThat(result.planType()).isEqualTo(PlanType.PRO);
        assertThat(result.modelTier()).isEqualTo(AiModelTier.STANDARD);
        assertThat(result.modelName()).isEqualTo("gemini-3.8-flash");

        AiQuotaResponse quota = quotaService.getQuotaSummary(proStudent.getId());
        assertThat(quota.modelTier()).isEqualTo(AiModelTier.STANDARD);
        assertThat(quota.modelName()).isEqualTo("gemini-3.8-flash");
        assertThat(quota.editalExtraction()).isEqualTo(new AiQuotaResponse.OperationQuota(0, 20, 20));
        assertThat(quota.analysis()).isEqualTo(new AiQuotaResponse.OperationQuota(1, 60, 59));
    }

    @Test
    void failedProviderCallRedactsSecretsPreservesQuotaAndDoesNotRunOnTx2CompletionFailure() {
        String apiKey = "top-secret-gemini-key";
        AiProperties props = AiTestFixtures.defaultProperties(true, apiKey);
        AiGatewayService gateway = buildGateway(props);
        AiQuotaService quotaService = buildQuotaService(props);
        User freeStudent = createStudent(PlanType.FREE, true);

        aiClient.setNextFailure(
                new ServiceUnavailableException("Timeout com chave " + apiKey + " no provedor"));

        assertThatThrownBy(() -> gateway.execute(
                freeStudent.getId(),
                AiOperation.EDITAL_EXTRACTION,
                "EDITAL_EXTRACTION",
                new AiGenerationRequest("pdf", null, null)))
                .isInstanceOf(ServiceUnavailableException.class)
                .satisfies(ex -> {
                    assertThat(ex.getMessage()).doesNotContain(apiKey);
                    assertThat(ex.getMessage()).contains("[REDACTED]");
                });

        assertThat(storedLogs).hasSize(1);
        assertThat(storedLogs.getFirst().getStatus()).isEqualTo(AiUsageStatus.FAILED);
        assertThat(storedLogs.getFirst().getErrorSummary()).doesNotContain(apiKey);
        assertThat(storedLogs.getFirst().getErrorSummary()).contains("[REDACTED]");

        AiQuotaResponse afterFailure = quotaService.getQuotaSummary(freeStudent.getId());
        assertThat(afterFailure.editalExtraction()).isEqualTo(new AiQuotaResponse.OperationQuota(0, 1, 1));

        // Simula reserva PENDING antiga presa além do TTL de 2 minutos
        AiUsageLog stalePending = AiUsageLog.startPending(
                freeStudent.getId(),
                AiOperation.EDITAL_EXTRACTION,
                "EDITAL_EXTRACTION",
                "2026-12",
                PlanType.FREE,
                "gemini-3.5-flash-lite",
                INITIAL_NOW.minus(Duration.ofMinutes(3)));
        ReflectionTestUtils.setField(stalePending, "id", UUID.randomUUID());
        storedLogs.add(stalePending);

        aiClient.setNextFailure(null);
        AiExecutionResult recovered = gateway.execute(
                freeStudent.getId(),
                AiOperation.EDITAL_EXTRACTION,
                "EDITAL_EXTRACTION",
                new AiGenerationRequest("pdf válido", null, null));

        assertThat(recovered.generation().text()).isEqualTo("{\"ok\":true}");
        assertThat(quotaService.getQuotaSummary(freeStudent.getId()).editalExtraction())
                .isEqualTo(new AiQuotaResponse.OperationQuota(1, 1, 0));

        // Falha de persistência na TX2 (markCompleted) não deve entrar no catch do provedor nem marcar FAILED
        User proStudent = createStudent(PlanType.PRO, true);
        when(usageLogRepository.saveAndFlush(any(AiUsageLog.class)))
                .thenAnswer(inv -> {
                    AiUsageLog log = inv.getArgument(0);
                    if (log.getStatus() == AiUsageStatus.COMPLETED) {
                        throw new IllegalStateException("Erro simulado ao concluir TX2");
                    }
                    if (log.getId() == null) {
                        ReflectionTestUtils.setField(log, "id", UUID.randomUUID());
                    }
                    storedLogs.removeIf(existing -> existing.getId().equals(log.getId()));
                    storedLogs.add(log);
                    return log;
                });

        assertThatThrownBy(() -> gateway.execute(
                proStudent.getId(),
                AiOperation.ANALYSIS,
                "TACTICAL_PLAN",
                new AiGenerationRequest("tx2 failure", null, null)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("TX2");
        assertThat(storedLogs)
                .filteredOn(l -> l.getUserId().equals(proStudent.getId()))
                .singleElement()
                .satisfies(l -> assertThat(l.getStatus()).isNotEqualTo(AiUsageStatus.FAILED));
    }

    private AiGatewayService buildGateway(AiProperties props) {
        AiQuotaReservationService reservationService =
                new AiQuotaReservationService(userRepository, usageLogRepository, props, clock);
        return new AiGatewayService(reservationService, aiClient, props);
    }

    private AiQuotaService buildQuotaService(AiProperties props) {
        return new AiQuotaService(userRepository, usageLogRepository, aiClient, props, clock);
    }

    private User createStudent(PlanType planType, boolean emailVerified) {
        User user = User.createLocal("Estudante", UUID.randomUUID() + "@example.com", BCRYPT_HASH, INITIAL_NOW);
        ReflectionTestUtils.setField(user, "id", UUID.randomUUID());
        if (planType == PlanType.PRO) {
            user.updatePlanType(PlanType.PRO, INITIAL_NOW);
        }
        if (emailVerified) {
            user.markEmailVerified(INITIAL_NOW);
        }
        storedUsers.put(user.getId(), user);
        return user;
    }

    private static boolean isActiveLog(AiUsageLog log, Instant cutoff) {
        return log.getStatus() == AiUsageStatus.COMPLETED
                || (log.getStatus() == AiUsageStatus.PENDING && !log.getCreatedAt().isBefore(cutoff));
    }

    private record StubProjection(AiOperation getOperation, long getActiveCount)
            implements AiUsageLogRepository.OperationUsageProjection {}

    private static final class RecordingAiClient implements AiClient {
        private final AtomicBoolean configured = new AtomicBoolean(true);
        private final AtomicReference<RuntimeException> nextFailure = new AtomicReference<>();
        private final List<String> models = new ArrayList<>();

        @Override
        public boolean isConfigured() {
            return configured.get();
        }

        void setConfigured(boolean value) {
            configured.set(value);
        }

        void setNextFailure(RuntimeException failure) {
            nextFailure.set(failure);
        }

        List<String> recordedModels() {
            return List.copyOf(models);
        }

        @Override
        public AiGenerationResult generate(String modelName, AiGenerationRequest request) {
            models.add(modelName);
            RuntimeException failure = nextFailure.getAndSet(null);
            if (failure != null) {
                throw failure;
            }
            return new AiGenerationResult("{\"ok\":true}", 120, 45, 165);
        }
    }
}
