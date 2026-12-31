package com.aprovaflow.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.aprovaflow.common.exception.BusinessRuleException;
import com.aprovaflow.common.exception.ServiceUnavailableException;
import com.aprovaflow.ratelimit.RateLimitProperties;
import com.aprovaflow.user.PlanType;
import com.aprovaflow.user.User;
import com.aprovaflow.user.UserRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@Tag("integration")
@Testcontainers
@AutoConfigureMockMvc
@SpringBootTest(properties = {
    "APROVAFLOW_DOTENV_IMPORT=optional:classpath:non-existent.properties",
    "JWT_SECRET=test-jwt-secret-with-at-least-32-bytes-length!",
    "AI_ENABLED=true"
})
class AiQuotaAndAuditIntegrationTest {

    private static final Instant INITIAL_NOW = Instant.parse("2026-12-30T15:00:00Z");

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine")
            .withDatabaseName("aprovaflow_test")
            .withUsername("aprovaflow")
            .withPassword("aprovaflow");

    @DynamicPropertySource
    static void configureProperties(DynamicPropertyRegistry registry) {
        registry.add("DB_URL", POSTGRES::getJdbcUrl);
        registry.add("DB_USERNAME", POSTGRES::getUsername);
        registry.add("DB_PASSWORD", POSTGRES::getPassword);
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private AiUsageLogRepository usageLogRepository;

    @Autowired
    private AiGatewayService aiGatewayService;

    @Autowired
    private RateLimitProperties rateLimitProperties;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private AiTestFixtures.MutableTestClock testClock;

    @Autowired
    private StubAiClient stubAiClient;

    @BeforeEach
    void resetState() {
        testClock.setInstant(INITIAL_NOW);
        stubAiClient.reset();
        usageLogRepository.deleteAll();
        userRepository.deleteAll();
    }

    @Test
    void requiresAuthEnforcesEmailGateHandlesConcurrencyAndResetsOnNewUtcMonth() throws Exception {
        mockMvc.perform(get("/api/v1/ai/quota"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        Session student = registerAndLogin("Lucas", "lucas@example.com", "SenhaLucas!2026");

        mockMvc.perform(get("/api/v1/ai/quota")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + student.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.planType").value("FREE"))
                .andExpect(jsonPath("$.emailVerified").value(false))
                .andExpect(jsonPath("$.aiConfigured").value(true))
                .andExpect(jsonPath("$.usageMonth").value("2026-12"))
                .andExpect(jsonPath("$.resetsAt").value("2027-01-01T00:00:00Z"))
                .andExpect(jsonPath("$.modelTier").value("ECONOMIC"))
                .andExpect(jsonPath("$.modelName").value("gemini-3.5-flash-lite"))
                .andExpect(jsonPath("$.editalExtraction.used").value(0))
                .andExpect(jsonPath("$.editalExtraction.limit").value(1))
                .andExpect(jsonPath("$.editalExtraction.remaining").value(1))
                .andExpect(jsonPath("$.analysis.used").value(0))
                .andExpect(jsonPath("$.analysis.limit").value(3))
                .andExpect(jsonPath("$.analysis.remaining").value(3));

        assertThatThrownBy(() -> aiGatewayService.execute(
                student.userId(),
                AiOperation.EDITAL_EXTRACTION,
                "EDITAL_EXTRACTION",
                new AiGenerationRequest("edital", null, null)))
                .isInstanceOf(BusinessRuleException.class);

        User verifiedUser = userRepository.findById(student.userId()).orElseThrow();
        verifiedUser.markEmailVerified(testClock.instant());
        userRepository.saveAndFlush(verifiedUser);

        CountDownLatch enteredProvider = new CountDownLatch(1);
        CountDownLatch releaseProvider = new CountDownLatch(1);
        stubAiClient.pauseNextCall(enteredProvider, releaseProvider);

        CompletableFuture<AiExecutionResult> firstCall = CompletableFuture.supplyAsync(() -> aiGatewayService.execute(
                student.userId(),
                AiOperation.EDITAL_EXTRACTION,
                "EDITAL_EXTRACTION",
                new AiGenerationRequest("edital concorrente 1", null, null)));

        assertThat(enteredProvider.await(5, TimeUnit.SECONDS)).isTrue();

        Integer pendingCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM ai_usage_logs WHERE user_id = ? AND status = 'PENDING'",
                Integer.class,
                student.userId());
        assertThat(pendingCount).isEqualTo(1);

        assertThatThrownBy(() -> aiGatewayService.execute(
                student.userId(),
                AiOperation.EDITAL_EXTRACTION,
                "EDITAL_EXTRACTION",
                new AiGenerationRequest("edital concorrente 2", null, null)))
                .isInstanceOf(BusinessRuleException.class);

        releaseProvider.countDown();
        AiExecutionResult completed = firstCall.get(5, TimeUnit.SECONDS);
        assertThat(completed.modelName()).isEqualTo("gemini-3.5-flash-lite");

        List<AiUsageLog> logs = usageLogRepository.findAll();
        assertThat(logs).hasSize(1);
        assertThat(logs.getFirst().getStatus()).isEqualTo(AiUsageStatus.COMPLETED);
        assertThat(logs.getFirst().getTotalTokens()).isEqualTo(250);

        stubAiClient.setNextFailure(new IllegalStateException("Erro simulado de provedor"));
        assertThatThrownBy(() -> aiGatewayService.execute(
                student.userId(),
                AiOperation.ANALYSIS,
                "TACTICAL_PLAN",
                new AiGenerationRequest("analise", null, null)))
                .isInstanceOf(ServiceUnavailableException.class);

        mockMvc.perform(get("/api/v1/ai/quota")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + student.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.emailVerified").value(true))
                .andExpect(jsonPath("$.editalExtraction.used").value(1))
                .andExpect(jsonPath("$.editalExtraction.remaining").value(0))
                .andExpect(jsonPath("$.analysis.used").value(0))
                .andExpect(jsonPath("$.analysis.remaining").value(3));

        stubAiClient.setConfigured(false);
        mockMvc.perform(get("/api/v1/ai/quota")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + student.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.aiConfigured").value(false));
        assertThatThrownBy(() -> aiGatewayService.execute(
                student.userId(),
                AiOperation.ANALYSIS,
                "TACTICAL_PLAN",
                new AiGenerationRequest("sem configuracao", null, null)))
                .isInstanceOf(ServiceUnavailableException.class);
        stubAiClient.setConfigured(true);

        User proUser = userRepository.findById(student.userId()).orElseThrow();
        proUser.updatePlanType(PlanType.PRO, testClock.instant());
        userRepository.saveAndFlush(proUser);

        AiExecutionResult proResult = aiGatewayService.execute(
                student.userId(),
                AiOperation.ANALYSIS,
                "CRITICAL_TOPIC_SUMMARY",
                new AiGenerationRequest("resumo", null, null));
        assertThat(proResult.modelTier()).isEqualTo(AiModelTier.STANDARD);
        assertThat(proResult.modelName()).isEqualTo("gemini-3.8-flash");

        mockMvc.perform(get("/api/v1/ai/quota")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + student.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.planType").value("PRO"))
                .andExpect(jsonPath("$.modelTier").value("STANDARD"))
                .andExpect(jsonPath("$.modelName").value("gemini-3.8-flash"))
                .andExpect(jsonPath("$.editalExtraction.used").value(1))
                .andExpect(jsonPath("$.editalExtraction.limit").value(20))
                .andExpect(jsonPath("$.editalExtraction.remaining").value(19))
                .andExpect(jsonPath("$.analysis.used").value(1))
                .andExpect(jsonPath("$.analysis.limit").value(60))
                .andExpect(jsonPath("$.analysis.remaining").value(59));

        testClock.setInstant(Instant.parse("2027-01-01T00:00:05Z"));
        String januaryToken = login("lucas@example.com", "SenhaLucas!2026");

        mockMvc.perform(get("/api/v1/ai/quota")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + januaryToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.usageMonth").value("2027-01"))
                .andExpect(jsonPath("$.resetsAt").value("2027-02-01T00:00:00Z"))
                .andExpect(jsonPath("$.editalExtraction.used").value(0))
                .andExpect(jsonPath("$.editalExtraction.remaining").value(20))
                .andExpect(jsonPath("$.analysis.used").value(0))
                .andExpect(jsonPath("$.analysis.remaining").value(60));
    }

    @Test
    void enforcesAiRateLimitBucketOnQuotaEndpoint() throws Exception {
        Session student = registerAndLogin("Carla", "carla-rate@example.com", "SenhaCarla!2026");
        long aiCapacity = rateLimitProperties.ai().capacity();

        for (long i = 0; i < aiCapacity; i++) {
            mockMvc.perform(get("/api/v1/ai/quota")
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + student.accessToken()))
                    .andExpect(status().isOk());
        }

        mockMvc.perform(get("/api/v1/ai/quota")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + student.accessToken()))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists(HttpHeaders.RETRY_AFTER))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
    }

    private Session registerAndLogin(String name, String email, String password) throws Exception {
        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "%s",
                                  "email": "%s",
                                  "password": "%s"
                                }
                                """.formatted(name, email, password)))
                .andExpect(status().isCreated());

        User created = userRepository.findByEmailIgnoreCase(email).orElseThrow();
        return new Session(created.getId(), login(email, password));
    }

    private String login(String email, String password) throws Exception {
        String loginBody = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "email": "%s",
                                  "password": "%s"
                                }
                                """.formatted(email, password)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        JsonNode root = objectMapper.readTree(loginBody);
        return root.path("accessToken").asText();
    }

    private record Session(UUID userId, String accessToken) {}

    @TestConfiguration
    static class AiIntegrationTestConfig {
        @Bean
        @Primary
        AiTestFixtures.MutableTestClock mutableTestClock() {
            return new AiTestFixtures.MutableTestClock(INITIAL_NOW);
        }

        @Bean
        @Primary
        StubAiClient stubAiClient() {
            return new StubAiClient();
        }
    }

    static final class StubAiClient implements AiClient {
        private final AtomicBoolean configured = new AtomicBoolean(true);
        private final AtomicReference<RuntimeException> nextFailure = new AtomicReference<>();
        private final AtomicReference<CountDownLatch[]> pauseLatches = new AtomicReference<>();
        private final List<String> invokedModels = new CopyOnWriteArrayList<>();

        void reset() {
            configured.set(true);
            nextFailure.set(null);
            pauseLatches.set(null);
            invokedModels.clear();
        }

        void setConfigured(boolean value) {
            configured.set(value);
        }

        void setNextFailure(RuntimeException failure) {
            nextFailure.set(failure);
        }

        void pauseNextCall(CountDownLatch entered, CountDownLatch release) {
            pauseLatches.set(new CountDownLatch[] { entered, release });
        }

        @Override
        public boolean isConfigured() {
            return configured.get();
        }

        @Override
        public AiGenerationResult generate(String modelName, AiGenerationRequest request) {
            invokedModels.add(modelName);
            CountDownLatch[] latches = pauseLatches.getAndSet(null);
            if (latches != null) {
                latches[0].countDown();
                try {
                    if (!latches[1].await(10, TimeUnit.SECONDS)) {
                        throw new IllegalStateException("Timeout aguardando liberação do teste concorrente.");
                    }
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException(ex);
                }
            }
            RuntimeException failure = nextFailure.getAndSet(null);
            if (failure != null) {
                throw failure;
            }
            return new AiGenerationResult("{\"ok\":true}", 200, 50, 250);
        }
    }
}
