package com.aprovaflow.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.aprovaflow.plan.StudyPlanRepository;
import com.aprovaflow.ratelimit.RateLimitProperties;
import com.aprovaflow.study.StudySessionRepository;
import com.aprovaflow.study.TopicErrorNoteRepository;
import com.aprovaflow.user.PlanType;
import com.aprovaflow.user.User;
import com.aprovaflow.user.UserRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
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
    "AI_ENABLED=true",
    "aprovaflow.security.rate-limit.ai.capacity=25"
})
class AiCopilotAndCriticalSummaryIntegrationTest {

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
    private StudyPlanRepository studyPlanRepository;

    @Autowired
    private StudySessionRepository studySessionRepository;

    @Autowired
    private TopicErrorNoteRepository topicErrorNoteRepository;

    @Autowired
    private AiUsageLogRepository usageLogRepository;

    @Autowired
    private RateLimitProperties rateLimitProperties;

    @Autowired
    private StubAnalysisAiClient stubAiClient;

    @BeforeEach
    void cleanDatabase() {
        stubAiClient.reset();
        usageLogRepository.deleteAll();
        topicErrorNoteRepository.deleteAll();
        studySessionRepository.deleteAll();
        studyPlanRepository.deleteAll();
        userRepository.deleteAll();
    }

    @Test
    void enforcesAuthIsolationQuotasAndExecutesTacticalPlanAndCriticalTopicSummaryEndToEnd()
            throws Exception {
        mockMvc.perform(post("/api/v1/ai/tactical-plan"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        mockMvc.perform(post("/api/v1/ai/critical-topics/" + UUID.randomUUID() + "/summary"))
                .andExpect(status().isUnauthorized());

        Session marina = registerAndLogin("Marina", "marina-copilot@example.com", "SenhaMarina!2026");
        Session bruno = registerAndLogin("Bruno", "bruno-copilot@example.com", "SenhaBruno!2026");

        // E-mail não verificado bloqueado antes de acionar provedor
        mockMvc.perform(post("/api/v1/ai/tactical-plan")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + marina.accessToken()))
                .andExpect(status().isUnprocessableEntity());

        User verifiedMarina = userRepository.findById(marina.userId()).orElseThrow();
        verifiedMarina.markEmailVerified(Instant.now());
        userRepository.saveAndFlush(verifiedMarina);

        // Sem sessões registradas -> 422 antes de consumir cota
        mockMvc.perform(post("/api/v1/ai/tactical-plan")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + marina.accessToken()))
                .andExpect(status().isUnprocessableEntity());
        assertThat(stubAiClient.calls()).isZero();

        // Cria edital via template e registra 1 sessão CRITICAL (25%) e 1 sessão MASTERED (90%)
        String planJson = mockMvc.perform(post("/api/v1/plans/templates/POLICIAL")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + marina.accessToken()))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        String planId = objectMapper.readTree(planJson).path("id").asText();

        String subjectsJson = mockMvc.perform(get("/api/v1/plans/" + planId + "/subjects")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + marina.accessToken()))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        String subjectId = objectMapper.readTree(subjectsJson).get(0).path("id").asText();

        String topicsJson = mockMvc.perform(get("/api/v1/subjects/" + subjectId + "/topics")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + marina.accessToken()))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        JsonNode topicArray = objectMapper.readTree(topicsJson);
        String criticalTopicId = topicArray.get(0).path("id").asText();
        String masteredTopicId = topicArray.get(1).path("id").asText();

        recordSession(marina.accessToken(), criticalTopicId, 1800, 20, 5);
        recordSession(marina.accessToken(), masteredTopicId, 1800, 20, 18);

        // Cria edital + sessão para Bruno (não verificado) e valida bloqueio 422 por e-mail mesmo com sessões
        String brunoPlanJson = mockMvc.perform(post("/api/v1/plans/templates/ADMINISTRATIVO")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + bruno.accessToken()))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        String brunoPlanId = objectMapper.readTree(brunoPlanJson).path("id").asText();
        String brunoSubjectsJson = mockMvc.perform(get("/api/v1/plans/" + brunoPlanId + "/subjects")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + bruno.accessToken()))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        String brunoSubjectId = objectMapper.readTree(brunoSubjectsJson).get(0).path("id").asText();
        String brunoTopicsJson = mockMvc.perform(get("/api/v1/subjects/" + brunoSubjectId + "/topics")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + bruno.accessToken()))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        String brunoTopicId = objectMapper.readTree(brunoTopicsJson).get(0).path("id").asText();
        recordSession(bruno.accessToken(), brunoTopicId, 1200, 10, 4);

        mockMvc.perform(post("/api/v1/ai/tactical-plan?range=week")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + bruno.accessToken()))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("e-mail")));

        // Tópico de outro estudante -> 404 anti-enumeração (ADR-0002)
        mockMvc.perform(post("/api/v1/ai/critical-topics/" + criticalTopicId + "/summary")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + bruno.accessToken()))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        // Tópico MASTERED não permite resumo de tópico crítico (422 sem gastar cota)
        mockMvc.perform(post("/api/v1/ai/critical-topics/" + masteredTopicId + "/summary")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + marina.accessToken()))
                .andExpect(status().isUnprocessableEntity());

        // Range Pro (month) bloqueado no Free antes de chamar IA
        mockMvc.perform(post("/api/v1/ai/tactical-plan?range=month")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + marina.accessToken()))
                .andExpect(status().isUnprocessableEntity());
        assertThat(stubAiClient.calls()).isZero();

        // 1ª análise Free: Plano Tático Semanal
        stubAiClient.setNextResponse(sampleTacticalPlanJson());
        mockMvc.perform(post("/api/v1/ai/tactical-plan?range=week")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + marina.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.modelTier").value("ECONOMIC"))
                .andExpect(jsonPath("$.modelName").value("gemini-3.5-flash-lite"))
                .andExpect(jsonPath("$.range").value("WEEK"))
                .andExpect(jsonPath("$.headline").value("Ataque o tópico crítico de Língua Portuguesa"))
                .andExpect(jsonPath("$.priorities.length()").value(1))
                .andExpect(jsonPath("$.weeklyActions.length()").value(2))
                .andExpect(jsonPath("$.metricsSnapshot.criticalTopicsCount").value(1));

        // 2ª análise Free: Checklist Rápido para Tópico Crítico
        stubAiClient.setNextResponse(sampleChecklistJson());
        mockMvc.perform(post("/api/v1/ai/critical-topics/" + criticalTopicId + "/summary")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + marina.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.modelTier").value("ECONOMIC"))
                .andExpect(jsonPath("$.modelName").value("gemini-3.5-flash-lite"))
                .andExpect(jsonPath("$.topicId").value(criticalTopicId))
                .andExpect(jsonPath("$.reviewChecklist.length()").value(2))
                .andExpect(jsonPath("$.memoryTraps.length()").value(1));

        // 3ª análise Free fecha cota 3/3; 4ª é bloqueada com 422
        stubAiClient.setNextResponse(sampleTacticalPlanJson());
        mockMvc.perform(post("/api/v1/ai/tactical-plan?range=week")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + marina.accessToken()))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/ai/critical-topics/" + criticalTopicId + "/summary")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + marina.accessToken()))
                .andExpect(status().isUnprocessableEntity());

        mockMvc.perform(get("/api/v1/ai/quota")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + marina.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.analysis.used").value(3))
                .andExpect(jsonPath("$.analysis.limit").value(3))
                .andExpect(jsonPath("$.analysis.remaining").value(0));

        // Upgrade para PRO libera range=month, cota 60 e modelo STANDARD
        User proMarina = userRepository.findById(marina.userId()).orElseThrow();
        proMarina.updatePlanType(PlanType.PRO, Instant.now());
        userRepository.saveAndFlush(proMarina);

        stubAiClient.setNextResponse(sampleTacticalPlanJson());
        mockMvc.perform(post("/api/v1/ai/tactical-plan?range=month")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + marina.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.modelTier").value("STANDARD"))
                .andExpect(jsonPath("$.modelName").value("gemini-3.8-flash"))
                .andExpect(jsonPath("$.range").value("MONTH"));
    }

    @Test
    void enforcesAiRateLimitBucketOnTacticalPlanEndpoint() throws Exception {
        Session user = registerAndLogin("Felipe", "felipe-rate@example.com", "SenhaFelipe!2026");
        long capacity = rateLimitProperties.ai().capacity();

        for (long i = 0; i < capacity; i++) {
            // Cada chamada (mesmo retornando 422 por falta de e-mail verificado) consome 1 token do balde "ai"
            mockMvc.perform(post("/api/v1/ai/tactical-plan")
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + user.accessToken()))
                    .andExpect(status().isUnprocessableEntity());
        }

        mockMvc.perform(post("/api/v1/ai/tactical-plan")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + user.accessToken()))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists(HttpHeaders.RETRY_AFTER))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
    }

    @Test
    void generatesFlashcardDraftsWithAiRespectingFreeClozeGateAndTopicOwnership() throws Exception {
        mockMvc.perform(post("/api/v1/ai/flashcards/generate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sourceText\":\"Texto com mais de quinze caracteres.\"}"))
                .andExpect(status().isUnauthorized());

        Session marina = registerAndLogin("Paula", "paula-fc@example.com", "SenhaPaula!2026");
        User verifiedPaula = userRepository.findById(marina.userId()).orElseThrow();
        verifiedPaula.markEmailVerified(Instant.now());
        userRepository.saveAndFlush(verifiedPaula);

        String planJson = mockMvc.perform(post("/api/v1/plans/templates/POLICIAL")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + marina.accessToken()))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        String planId = objectMapper.readTree(planJson).path("id").asText();

        String subjectsJson = mockMvc.perform(get("/api/v1/plans/" + planId + "/subjects")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + marina.accessToken()))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        String firstSubjectId = objectMapper.readTree(subjectsJson).get(0).path("id").asText();

        String topicsJson = mockMvc.perform(get("/api/v1/subjects/" + firstSubjectId + "/topics")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + marina.accessToken()))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        String topicId = objectMapper.readTree(topicsJson).get(0).path("id").asText();

        // Free bloqueado ao solicitar Lacuna (Cloze) antes de chamar provedor
        mockMvc.perform(post("/api/v1/ai/flashcards/generate")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + marina.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "topicId": "%s",
                                  "sourceText": "O prazo decadencial do mandado de segurança é de 120 dias.",
                                  "preferredType": "CLOZE",
                                  "maxCards": 3
                                }
                                """.formatted(topicId)))
                .andExpect(status().isUnprocessableEntity());
        assertThat(stubAiClient.calls()).isZero();

        // Upgrade para PRO libera modelo STANDARD e Cloze
        verifiedPaula.updatePlanType(PlanType.PRO, Instant.now());
        userRepository.saveAndFlush(verifiedPaula);

        stubAiClient.setNextResponse("""
                {
                  "cards": [
                    {
                      "summary": "O prazo do mandado de segurança é de {{120 dias}}.",
                      "answer": "120 dias",
                      "details": "Lei 12.016/2009, art. 23.",
                      "cardType": "CLOZE"
                    }
                  ]
                }
                """);

        mockMvc.perform(post("/api/v1/ai/flashcards/generate")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + marina.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "topicId": "%s",
                                  "sourceText": "O prazo decadencial do mandado de segurança é de 120 dias.",
                                  "preferredType": "CLOZE",
                                  "maxCards": 3
                                }
                                """.formatted(topicId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.modelTier").value("STANDARD"))
                .andExpect(jsonPath("$.cards.length()").value(1))
                .andExpect(jsonPath("$.cards[0].cardType").value("CLOZE"))
                .andExpect(jsonPath("$.cards[0].answer").value("120 dias"));
    }

    @Test
    void enforcesProGateAndGeneratesMiniMockExamAndMultimodalFlashcardsEndToEnd()
            throws Exception {
        mockMvc.perform(post("/api/v1/ai/mini-mock-exam/generate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"boardStyle\":\"CEBRASPE\",\"questionCount\":3}"))
                .andExpect(status().isUnauthorized());

        Session student = registerAndLogin("Renata", "renata-sim@example.com", "SenhaRenata!2026");
        User verified = userRepository.findById(student.userId()).orElseThrow();
        verified.markEmailVerified(Instant.now());
        userRepository.saveAndFlush(verified);

        String samplePng =
                "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=";

        // Free bloqueado tanto para print multimodal quanto para mini-simulado inédito sem chamar IA
        mockMvc.perform(post("/api/v1/ai/flashcards/generate")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + student.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "sourceText": "",
                                  "imageBase64": "%s",
                                  "imageMimeType": "image/png"
                                }
                                """.formatted(samplePng)))
                .andExpect(status().isUnprocessableEntity());

        mockMvc.perform(post("/api/v1/ai/mini-mock-exam/generate")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + student.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"boardStyle\":\"CEBRASPE\",\"questionCount\":3}"))
                .andExpect(status().isUnprocessableEntity());
        assertThat(stubAiClient.calls()).isZero();

        // Cria edital e cadastra erro no tópico
        String planJson = mockMvc.perform(post("/api/v1/plans/templates/POLICIAL")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + student.accessToken()))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        String planId = objectMapper.readTree(planJson).path("id").asText();

        String subjectId = objectMapper.readTree(
                        mockMvc.perform(get("/api/v1/plans/" + planId + "/subjects")
                                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + student.accessToken()))
                                .andExpect(status().isOk())
                                .andReturn()
                                .getResponse()
                                .getContentAsString())
                .get(0)
                .path("id")
                .asText();

        String topicId = objectMapper.readTree(
                        mockMvc.perform(get("/api/v1/subjects/" + subjectId + "/topics")
                                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + student.accessToken()))
                                .andExpect(status().isOk())
                                .andReturn()
                                .getResponse()
                                .getContentAsString())
                .get(0)
                .path("id")
                .asText();

        mockMvc.perform(post("/api/v1/topics/" + topicId + "/error-notes")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + student.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "summary": "Crase é facultativa antes de pronome possessivo feminino singular.",
                                  "details": "Atenção quando o substantivo estiver subentendido."
                                }
                                """))
                .andExpect(status().isCreated());

        // Upgrade para PRO libera mini-simulado inédito e print multimodal
        verified.updatePlanType(PlanType.PRO, Instant.now());
        userRepository.saveAndFlush(verified);

        stubAiClient.setNextResponse("""
                {
                  "questions": [
                    {
                      "topicIndex": 1,
                      "statement": "Julgue: diante de pronome possessivo feminino no singular, o emprego do acento indicativo de crase é proibido.",
                      "options": ["Certo", "Errado"],
                      "correctOptionIndex": 1,
                      "explanation": "Errado. O emprego do sinal indicativo de crase diante de possessivo feminino singular é facultativo.",
                      "trapHighlight": "Facultativo no singular, não proibido."
                    }
                  ]
                }
                """);

        mockMvc.perform(post("/api/v1/ai/mini-mock-exam/generate")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + student.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"boardStyle\":\"CEBRASPE\",\"questionCount\":3}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.modelTier").value("STANDARD"))
                .andExpect(jsonPath("$.boardStyle").value("CEBRASPE"))
                .andExpect(jsonPath("$.questions.length()").value(1))
                .andExpect(jsonPath("$.questions[0].topicId").value(topicId))
                .andExpect(jsonPath("$.questions[0].options[0]").value("Certo"))
                .andExpect(jsonPath("$.questions[0].options[1]").value("Errado"))
                .andExpect(jsonPath("$.questions[0].correctOptionIndex").value(1));
    }

    private void recordSession(
            String token, String topicId, int durationSeconds, int attempted, int correct) throws Exception {
        mockMvc.perform(post("/api/v1/sessions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "topicId": "%s",
                                  "studyType": "QUESTIONS",
                                  "durationSeconds": %d,
                                  "questionsAttempted": %d,
                                  "questionsCorrect": %d
                                }
                                """.formatted(topicId, durationSeconds, attempted, correct)))
                .andExpect(status().isCreated());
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
        return new Session(created.getId(), root.path("accessToken").asText());
    }

    private static String sampleTacticalPlanJson() {
        return """
                {
                  "headline": "Ataque o tópico crítico de Língua Portuguesa",
                  "summary": "Seu rendimento em questões pede reforço direcionado no tópico crítico com pausas estratégicas.",
                  "priorities": [
                    {
                      "subjectName": "Língua Portuguesa",
                      "action": "Revisar teoria e refazer questões comentadas",
                      "reason": "Acerto de 25% no tópico inicial",
                      "suggestedHoursPercentage": 60
                    }
                  ],
                  "weeklyActions": [
                    "Separar 2 blocos de 45 min para revisar erros de Português.",
                    "Refazer as 15 questões erradas ao final da revisão."
                  ],
                  "fatigueGuidance": "Mantenha ciclos de 50/10 para preservar acurácia."
                }
                """;
    }

    private static String sampleChecklistJson() {
        return """
                {
                  "diagnosis": "Taxa de 25% mostra lacuna na base teórica do tópico.",
                  "reviewChecklist": [
                    "Rever regras centrais e exceções cobradas pela banca.",
                    "Resolver 10 questões fáceis antes de subir o nível."
                  ],
                  "memoryTraps": [
                    "Atenção às palavras restritivas no enunciado."
                  ],
                  "practiceFocus": "Aplicar bateria imediata de 15 questões comentadas."
                }
                """;
    }

    private record Session(UUID userId, String accessToken) {}

    @TestConfiguration
    static class StubAnalysisAiConfig {
        @Bean
        @Primary
        StubAnalysisAiClient stubAnalysisAiClient() {
            return new StubAnalysisAiClient();
        }
    }

    static final class StubAnalysisAiClient implements AiClient {
        private final AtomicInteger count = new AtomicInteger();
        private final AtomicReference<String> nextResponse = new AtomicReference<>("{}");

        void reset() {
            count.set(0);
            nextResponse.set("{}");
        }

        void setNextResponse(String json) {
            nextResponse.set(json);
        }

        int calls() {
            return count.get();
        }

        @Override
        public boolean isConfigured() {
            return true;
        }

        @Override
        public AiGenerationResult generate(String modelName, AiGenerationRequest request) {
            count.incrementAndGet();
            return new AiGenerationResult(nextResponse.get(), 280, 110, 390);
        }
    }
}
