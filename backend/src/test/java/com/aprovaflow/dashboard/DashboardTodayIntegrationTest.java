package com.aprovaflow.dashboard;

import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.aprovaflow.user.UserRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.TemporalAdjusters;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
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
    "JWT_SECRET=test-jwt-secret-with-at-least-32-bytes-length!"
})
class DashboardTodayIntegrationTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine")
            .withDatabaseName("aprovaflow_test")
            .withUsername("aprovaflow")
            .withPassword("aprovaflow");

    @DynamicPropertySource
    static void configureDatasource(DynamicPropertyRegistry registry) {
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

    @BeforeEach
    void cleanDatabase() {
        userRepository.deleteAll();
    }

    @Test
    void returnsConsolidatedTodayDashboardWithCycleRotationReviewsWeeklyGoalAndIsolation()
            throws Exception {
        mockMvc.perform(get("/api/v1/dashboard/today"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        Session studentA = registerAndLogin("Ana", "ana@example.com", "SenhaAna!2026");
        Session studentB = registerAndLogin("Bruno", "bruno@example.com", "SenhaBruno!2026");

        // Ajusta meta semanal de Ana para 300 min
        mockMvc.perform(patch("/api/v1/users/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentA.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "weeklyGoalMinutes": 300
                                }
                                """))
                .andExpect(status().isOk());

        UUID planId = createPlan(studentA.accessToken(), "Polícia Federal");
        UUID sub0 = createSubject(studentA.accessToken(), planId, "Português", "#2563EB", 3);
        UUID sub1 = createSubject(studentA.accessToken(), planId, "Constitucional", "#7C3AED", 3);
        UUID sub2 = createSubject(studentA.accessToken(), planId, "Direito Penal", "#DC2626", 3);

        UUID top0 = createTopic(studentA.accessToken(), sub0, "Crase", "https://www.tecconcursos.com.br/s/Q1");
        UUID top1 = createTopic(studentA.accessToken(), sub1, "Direitos Fundamentais", null);
        UUID top2 = createTopic(studentA.accessToken(), sub2, "Teoria do Crime", "https://www.qconcursos.com/q/2");

        // 1. Estado inicial sem sessões -> próximo da fila é top0 (Português)
        mockMvc.perform(get("/api/v1/dashboard/today")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentA.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.hasActivePlan").value(true))
                .andExpect(jsonPath("$.activePlanId").value(planId.toString()))
                .andExpect(jsonPath("$.activePlanName").value("Polícia Federal"))
                .andExpect(jsonPath("$.nextTopic.topicId").value(top0.toString()))
                .andExpect(jsonPath("$.nextTopic.externalQuestionsUrl")
                        .value("https://www.tecconcursos.com.br/s/Q1"))
                .andExpect(jsonPath("$.dueReviewsCount").value(0))
                .andExpect(jsonPath("$.weeklyStudiedMinutes").value(0))
                .andExpect(jsonPath("$.weeklyGoalMinutes").value(300))
                .andExpect(jsonPath("$.currentStreakDays").value(0));

        LocalDate todayUtc = LocalDate.now(ZoneOffset.UTC);
        LocalDate mondayUtc = todayUtc.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));

        // 2. Sessão na semana anterior (5 dias antes da segunda atual) com 40% em top2:
        // NÃO soma em weeklyStudiedMinutes desta semana, mas gera revisão CRITICAL vencida!
        Instant previousWeekFinish = mondayUtc.minusDays(5).atTime(14, 0).toInstant(ZoneOffset.UTC);
        recordSession(studentA.accessToken(), top2, 3600, 10, 4, previousWeekFinish);

        // Sessão hoje em top0 por 1800s (30 min) com 90% (MASTERED -> +30d)
        Instant todayNoon = todayUtc.atTime(12, 0).toInstant(ZoneOffset.UTC);
        recordSession(studentA.accessToken(), top0, 1800, 10, 9, todayNoon);

        // Como a última sessão foi em sub0 (Português), o próximo tópico da fila é top1 (Constitucional)
        mockMvc.perform(get("/api/v1/dashboard/today")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentA.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nextTopic.topicId").value(top1.toString()))
                .andExpect(jsonPath("$.nextTopic.subjectName").value("Constitucional"))
                .andExpect(jsonPath("$.dueReviewsCount").value(1))
                .andExpect(jsonPath("$.weeklyStudiedMinutes").value(30))
                .andExpect(jsonPath("$.weeklyGoalMinutes").value(300))
                .andExpect(jsonPath("$.currentStreakDays").value(1));

        // 3. Conclui top1 -> ciclo pula sub1 (sem tópicos pendentes) e recomenda top2 (Direito Penal)
        mockMvc.perform(patch("/api/v1/subjects/" + sub1 + "/topics/" + top1 + "/toggle-complete")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentA.accessToken()))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/dashboard/today")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentA.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nextTopic.topicId").value(top2.toString()))
                .andExpect(jsonPath("$.nextTopic.subjectName").value("Direito Penal"))
                .andExpect(jsonPath("$.nextTopic.externalQuestionsUrl")
                        .value("https://www.qconcursos.com/q/2"))
                .andExpect(jsonPath("$.examProjection.totalTopicsCount").value(3))
                .andExpect(jsonPath("$.examProjection.completedTopicsCount").value(1))
                .andExpect(jsonPath("$.examProjection.pendingTopicsCount").value(2))
                .andExpect(jsonPath("$.examProjection.completionPercentage").value(33))
                .andExpect(jsonPath("$.examProjection.paceStatus").value("NO_EXAM_DATE"));

        // 4. Isolamento: Bruno sem edital ativo recebe métricas zeradas e não vê nada de Ana
        mockMvc.perform(get("/api/v1/dashboard/today")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentB.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.hasActivePlan").value(false))
                .andExpect(jsonPath("$.nextTopic").value(nullValue()))
                .andExpect(jsonPath("$.dueReviewsCount").value(0))
                .andExpect(jsonPath("$.weeklyStudiedMinutes").value(0))
                .andExpect(jsonPath("$.weeklyGoalMinutes").value(600))
                .andExpect(jsonPath("$.currentStreakDays").value(0));
    }

    private void recordSession(
            String accessToken, UUID topicId, int durationSeconds, int attempted, int correct, Instant finishedAt)
            throws Exception {
        mockMvc.perform(post("/api/v1/sessions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "topicId": "%s",
                                  "studyType": "QUESTIONS",
                                  "durationSeconds": %d,
                                  "questionsAttempted": %d,
                                  "questionsCorrect": %d,
                                  "startedAt": "%s",
                                  "finishedAt": "%s"
                                }
                                """.formatted(
                                topicId,
                                durationSeconds,
                                attempted,
                                correct,
                                finishedAt.minusSeconds(durationSeconds),
                                finishedAt)))
                .andExpect(status().isCreated());
    }

    private UUID createPlan(String accessToken, String name) throws Exception {
        String body = mockMvc.perform(post("/api/v1/plans")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "%s"
                                }
                                """.formatted(name)))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return UUID.fromString(objectMapper.readTree(body).get("id").asText());
    }

    private UUID createSubject(
            String accessToken, UUID planId, String name, String colorHex, int weight) throws Exception {
        String body = mockMvc.perform(post("/api/v1/plans/" + planId + "/subjects")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "%s",
                                  "colorHex": "%s",
                                  "weight": %d
                                }
                                """.formatted(name, colorHex, weight)))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return UUID.fromString(objectMapper.readTree(body).get("id").asText());
    }

    private UUID createTopic(
            String accessToken, UUID subjectId, String name, String externalQuestionsUrl)
            throws Exception {
        String urlJson = externalQuestionsUrl == null
                ? "null"
                : "\"" + externalQuestionsUrl + "\"";
        String body = mockMvc.perform(post("/api/v1/subjects/" + subjectId + "/topics")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "%s",
                                  "externalQuestionsUrl": %s
                                }
                                """.formatted(name, urlJson)))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return UUID.fromString(objectMapper.readTree(body).get("id").asText());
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

        JsonNode node = objectMapper.readTree(loginBody);
        return new Session(
                UUID.fromString(node.get("user").get("id").asText()),
                node.get("accessToken").asText());
    }

    private record Session(UUID userId, String accessToken) {}
}
