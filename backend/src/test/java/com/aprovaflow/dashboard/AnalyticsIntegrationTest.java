package com.aprovaflow.dashboard;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.aprovaflow.user.PlanType;
import com.aprovaflow.user.User;
import com.aprovaflow.user.UserRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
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
class AnalyticsIntegrationTest {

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
    void returnsWeekAndMonthAnalyticsWithIsolationAndValidation() throws Exception {
        mockMvc.perform(get("/api/v1/analytics"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        Session studentA = registerAndLogin("Ana", "ana@example.com", "SenhaAna!2026");
        Session studentB = registerAndLogin("Bruno", "bruno@example.com", "SenhaBruno!2026");

        UUID planId = createPlan(studentA.accessToken(), "Polícia Federal");
        UUID portId = createSubject(studentA.accessToken(), planId, "Português", "#2563EB", 3);
        UUID penalId = createSubject(studentA.accessToken(), planId, "Direito Penal", "#DC2626", 3);
        UUID constId = createSubject(studentA.accessToken(), planId, "Constitucional", "#7C3AED", 2);
        UUID atualId = createSubject(studentA.accessToken(), planId, "Atualidades", "#F59E0B", 1);

        UUID portTopic = createTopic(studentA.accessToken(), portId, "Crase");
        UUID penalTopic = createTopic(studentA.accessToken(), penalId, "Teoria do Crime");
        UUID constTopic = createTopic(studentA.accessToken(), constId, "Direitos Fundamentais");
        UUID atualTopic = createTopic(studentA.accessToken(), atualId, "Geopolítica");

        LocalDate todayUtc = LocalDate.now(ZoneOffset.UTC);

        // 10 dias atrás: fora da janela week (7d), dentro da janela month (30d)
        recordSession(
                studentA.accessToken(),
                constTopic,
                3600,
                20,
                5,
                todayUtc.minusDays(10).atTime(14, 0).toInstant(ZoneOffset.UTC));

        // 2 dias atrás: Penal (50.00%, QUESTIONS) + Atualidades (0 questões - apenas THEORY)
        recordSession(
                studentA.accessToken(),
                penalTopic,
                3600,
                20,
                10,
                todayUtc.minusDays(2).atTime(10, 0).toInstant(ZoneOffset.UTC));
        recordSession(
                studentA.accessToken(),
                atualTopic,
                "THEORY",
                1800,
                0,
                0,
                todayUtc.minusDays(2).atTime(16, 0).toInstant(ZoneOffset.UTC));

        // 1 dia atrás: Português (90.00%)
        recordSession(
                studentA.accessToken(),
                portTopic,
                3600,
                40,
                36,
                todayUtc.minusDays(1).atTime(11, 0).toInstant(ZoneOffset.UTC));

        // 1. range=week (7 dias): exclui sessão de 10 dias atrás e exclui Atualidades (0 questões) do ranking
        mockMvc.perform(get("/api/v1/analytics?range=week")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentA.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").doesNotExist())
                .andExpect(jsonPath("$.range").value("WEEK"))
                .andExpect(jsonPath("$.startDate").value(todayUtc.minusDays(6).toString()))
                .andExpect(jsonPath("$.endDate").value(todayUtc.toString()))
                .andExpect(jsonPath("$.totalDurationSeconds").value(9000))
                .andExpect(jsonPath("$.totalHours").value(2.5))
                .andExpect(jsonPath("$.totalQuestionsAttempted").value(60))
                .andExpect(jsonPath("$.totalQuestionsCorrect").value(46))
                .andExpect(jsonPath("$.averageQuestionsPerHour").value(24.0))
                .andExpect(jsonPath("$.dailyHours", hasSize(7)))
                .andExpect(jsonPath("$.dailyHours[0].date").value(todayUtc.minusDays(6).toString()))
                .andExpect(jsonPath("$.dailyHours[0].totalMinutes").value(0))
                .andExpect(jsonPath("$.dailyHours[0].hours").value(0.0))
                .andExpect(jsonPath("$.dailyHours[4].date").value(todayUtc.minusDays(2).toString()))
                .andExpect(jsonPath("$.dailyHours[4].totalMinutes").value(90))
                .andExpect(jsonPath("$.dailyHours[4].hours").value(1.5))
                .andExpect(jsonPath("$.dailyHours[5].date").value(todayUtc.minusDays(1).toString()))
                .andExpect(jsonPath("$.dailyHours[5].totalMinutes").value(60))
                .andExpect(jsonPath("$.dailyHours[5].hours").value(1.0))
                .andExpect(jsonPath("$.subjectAccuracy", hasSize(2)))
                .andExpect(jsonPath("$.subjectAccuracy[0].subjectName").value("Direito Penal"))
                .andExpect(jsonPath("$.subjectAccuracy[0].accuracyRate").value(50.0))
                .andExpect(jsonPath("$.subjectAccuracy[1].subjectName").value("Português"))
                .andExpect(jsonPath("$.subjectAccuracy[1].accuracyRate").value(90.0))
                .andExpect(jsonPath("$.hoursBySubject", hasSize(3)))
                .andExpect(jsonPath("$.hoursBySubject[2].subjectName").value("Atualidades"))
                .andExpect(jsonPath("$.hoursBySubject[2].percentage").value(20.0))
                .andExpect(jsonPath("$.hoursByStudyType", hasSize(4)))
                .andExpect(jsonPath("$.hoursByStudyType[0].studyType").value("QUESTIONS"))
                .andExpect(jsonPath("$.hoursByStudyType[0].percentage").value(80.0))
                .andExpect(jsonPath("$.hoursByStudyType[1].studyType").value("THEORY"))
                .andExpect(jsonPath("$.hoursByStudyType[1].percentage").value(20.0))
                .andExpect(jsonPath("$.durationHistogram", hasSize(4)))
                .andExpect(jsonPath("$.durationHistogram[1].key").value("FROM_25_TO_44"))
                .andExpect(jsonPath("$.durationHistogram[1].sessionCount").value(1))
                .andExpect(jsonPath("$.durationHistogram[3].key").value("AT_LEAST_60"))
                .andExpect(jsonPath("$.durationHistogram[3].sessionCount").value(2));

        // 2. range=month (30 dias, plano PRO): inclui Constitucional (25.00%) de 10 dias atrás como mais fraca
        User ana = userRepository.findById(studentA.userId()).orElseThrow();
        ana.updatePlanType(PlanType.PRO, Instant.now());
        userRepository.saveAndFlush(ana);

        mockMvc.perform(get("/api/v1/analytics?range=month")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentA.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.range").value("MONTH"))
                .andExpect(jsonPath("$.startDate").value(todayUtc.minusDays(29).toString()))
                .andExpect(jsonPath("$.endDate").value(todayUtc.toString()))
                .andExpect(jsonPath("$.totalDurationSeconds").value(12600))
                .andExpect(jsonPath("$.totalHours").value(3.5))
                .andExpect(jsonPath("$.totalQuestionsAttempted").value(80))
                .andExpect(jsonPath("$.totalQuestionsCorrect").value(51))
                .andExpect(jsonPath("$.averageQuestionsPerHour").value(22.86))
                .andExpect(jsonPath("$.dailyHours", hasSize(30)))
                .andExpect(jsonPath("$.dailyHours[19].date").value(todayUtc.minusDays(10).toString()))
                .andExpect(jsonPath("$.dailyHours[19].totalMinutes").value(60))
                .andExpect(jsonPath("$.dailyHours[19].hours").value(1.0))
                .andExpect(jsonPath("$.subjectAccuracy", hasSize(3)))
                .andExpect(jsonPath("$.subjectAccuracy[0].subjectName").value("Constitucional"))
                .andExpect(jsonPath("$.subjectAccuracy[0].accuracyRate").value(25.0))
                .andExpect(jsonPath("$.subjectAccuracy[1].subjectName").value("Direito Penal"))
                .andExpect(jsonPath("$.subjectAccuracy[1].accuracyRate").value(50.0))
                .andExpect(jsonPath("$.subjectAccuracy[2].subjectName").value("Português"))
                .andExpect(jsonPath("$.subjectAccuracy[2].accuracyRate").value(90.0));

        // 3. range inválido -> 400 ProblemDetail
        mockMvc.perform(get("/api/v1/analytics?range=decade")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentA.accessToken()))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.detail", containsString("Intervalo inválido")));

        // 4. Isolamento: Bruno sem sessões recebe métricas zeradas e ranking vazio
        mockMvc.perform(get("/api/v1/analytics")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentB.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.range").value("WEEK"))
                .andExpect(jsonPath("$.totalDurationSeconds").value(0))
                .andExpect(jsonPath("$.totalHours").value(0.0))
                .andExpect(jsonPath("$.averageQuestionsPerHour").value(0.0))
                .andExpect(jsonPath("$.dailyHours", hasSize(7)))
                .andExpect(jsonPath("$.subjectAccuracy", hasSize(0)))
                .andExpect(jsonPath("$.fatigueThermometer.level").value("INSUFFICIENT_DATA"))
                .andExpect(jsonPath("$.fatigueThermometer.alertTriggered").value(false));
    }

    @Test
    void exposesFatigueThermometerMetricsAcrossContinuousBlocks() throws Exception {
        Session student = registerAndLogin("Clara", "clara-fadiga@example.com", "SenhaClara!2026");
        UUID planId = createPlan(student.accessToken(), "TRF");
        UUID subjectId = createSubject(student.accessToken(), planId, "Direito Administrativo", "#2563EB", 3);
        UUID topicId = createTopic(student.accessToken(), subjectId, "Licitações");

        LocalDate yesterday = LocalDate.now(ZoneOffset.UTC).minusDays(1);
        recordSession(student.accessToken(), topicId, 2100, 20, 18, yesterday.atTime(10, 35).toInstant(ZoneOffset.UTC));
        recordSession(student.accessToken(), topicId, 2100, 15, 10, yesterday.atTime(11, 20).toInstant(ZoneOffset.UTC));

        mockMvc.perform(get("/api/v1/analytics?range=week")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + student.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fatigueThermometer.level").value("HIGH_FATIGUE"))
                .andExpect(jsonPath("$.fatigueThermometer.alertTriggered").value(true))
                .andExpect(jsonPath("$.fatigueThermometer.thresholdMinutes").value(60))
                .andExpect(jsonPath("$.fatigueThermometer.maxContinuousMinutes").value(70))
                .andExpect(jsonPath("$.fatigueThermometer.baselineAccuracyRate").value(90.0))
                .andExpect(jsonPath("$.fatigueThermometer.prolongedAccuracyRate").value(66.67))
                .andExpect(jsonPath("$.fatigueThermometer.accuracyDropPoints").value(23.33));
    }

    @Test
    void exposes12WeekAnd12MonthEvolutionEvenForFreeStudent() throws Exception {
        Session freeStudent = registerAndLogin("Eva", "eva-evolucao@example.com", "SenhaEva!2026");
        UUID planId = createPlan(freeStudent.accessToken(), "Polícia Civil");
        UUID subjectId = createSubject(freeStudent.accessToken(), planId, "Português", "#2563EB", 3);
        UUID topicId = createTopic(freeStudent.accessToken(), subjectId, "Interpretação");

        LocalDate todayUtc = LocalDate.now(ZoneOffset.UTC);
        // 2 meses atrás -> fora do week/month detalhado, visível em monthlyEvolution
        recordSession(
                freeStudent.accessToken(),
                topicId,
                3600,
                20,
                10,
                todayUtc.minusMonths(2).withDayOfMonth(10).atTime(14, 0).toInstant(ZoneOffset.UTC));
        // 2 semanas atrás -> fora do week (7d), visível em weeklyEvolution
        recordSession(
                freeStudent.accessToken(),
                topicId,
                5400,
                30,
                21,
                todayUtc.minusWeeks(2).atTime(15, 0).toInstant(ZoneOffset.UTC));
        // Ontem -> visível em dailyHours (7d), weeklyEvolution e monthlyEvolution
        recordSession(
                freeStudent.accessToken(),
                topicId,
                1800,
                10,
                9,
                todayUtc.minusDays(1).atTime(12, 0).toInstant(ZoneOffset.UTC));

        mockMvc.perform(get("/api/v1/analytics?range=week")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + freeStudent.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.dailyHours", hasSize(7)))
                .andExpect(jsonPath("$.dailyHours[5].hours").value(0.5))
                .andExpect(jsonPath("$.dailyHours[5].accuracyRate").value(90.0))
                .andExpect(jsonPath("$.weeklyEvolution", hasSize(12)))
                .andExpect(jsonPath("$.weeklyEvolution[9].hours").value(1.5))
                .andExpect(jsonPath("$.weeklyEvolution[9].accuracyRate").value(70.0))
                .andExpect(jsonPath("$.monthlyEvolution", hasSize(12)))
                .andExpect(jsonPath("$.monthlyEvolution[9].hours").value(1.0))
                .andExpect(jsonPath("$.monthlyEvolution[9].accuracyRate").value(50.0));
    }

    @Test
    void supportsAllAndCustomRangesWithStackedTimelineAndTopicBreakdownForProAndBlocksFree()
            throws Exception {
        Session student = registerAndLogin("Diego", "diego-total@example.com", "SenhaDiego!2026");
        UUID planId = createPlan(student.accessToken(), "Receita Federal");
        UUID tributarioId = createSubject(student.accessToken(), planId, "Direito Tributário", "#059669", 3);
        UUID penalId = createSubject(student.accessToken(), planId, "Direito Penal", "#DC2626", 2);
        UUID icmsTopicId = createTopic(student.accessToken(), tributarioId, "ICMS e IPI");
        UUID crimeTopicId = createTopic(student.accessToken(), penalId, "Teoria do Crime");

        LocalDate todayUtc = LocalDate.now(ZoneOffset.UTC);
        LocalDate historicalDate = todayUtc.minusDays(45);
        LocalDate recentDate = todayUtc.minusDays(2);

        recordSession(
                student.accessToken(),
                icmsTopicId,
                3600,
                20,
                16,
                historicalDate.atTime(10, 0).toInstant(ZoneOffset.UTC));
        recordSession(
                student.accessToken(),
                crimeTopicId,
                1800,
                10,
                5,
                recentDate.atTime(15, 0).toInstant(ZoneOffset.UTC));

        // Free bloqueado em all e custom
        mockMvc.perform(get("/api/v1/analytics?range=all")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + student.accessToken()))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        mockMvc.perform(get("/api/v1/analytics?range=custom&startDate="
                        + historicalDate
                        + "&endDate="
                        + todayUtc)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + student.accessToken()))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        // Upgrade para PRO habilita all, custom, stackedTimeline e hoursByTopic
        User diego = userRepository.findById(student.userId()).orElseThrow();
        diego.updatePlanType(PlanType.PRO, Instant.now());
        userRepository.saveAndFlush(diego);

        mockMvc.perform(get("/api/v1/analytics?range=all")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + student.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.range").value("ALL"))
                .andExpect(jsonPath("$.totalDurationSeconds").value(5400))
                .andExpect(jsonPath("$.totalHours").value(1.5))
                .andExpect(jsonPath("$.stackedTimeline").isArray())
                .andExpect(jsonPath("$.hoursByTopic", hasSize(2)))
                .andExpect(jsonPath("$.hoursByTopic[0].topicName").value("ICMS e IPI"))
                .andExpect(jsonPath("$.hoursByTopic[0].accuracyRate").value(80.0));

        mockMvc.perform(get("/api/v1/analytics?range=custom&startDate="
                        + todayUtc.minusDays(5)
                        + "&endDate="
                        + todayUtc
                        + "&subjectId="
                        + penalId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + student.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.range").value("CUSTOM"))
                .andExpect(jsonPath("$.totalDurationSeconds").value(1800))
                .andExpect(jsonPath("$.hoursByTopic", hasSize(1)))
                .andExpect(jsonPath("$.hoursByTopic[0].topicName").value("Teoria do Crime"))
                .andExpect(jsonPath("$.hoursByTopic[0].accuracyRate").value(50.0));
    }

    private void recordSession(
            String accessToken, UUID topicId, int durationSeconds, int attempted, int correct, Instant finishedAt)
            throws Exception {
        recordSession(accessToken, topicId, "QUESTIONS", durationSeconds, attempted, correct, finishedAt);
    }

    private void recordSession(
            String accessToken,
            UUID topicId,
            String studyType,
            int durationSeconds,
            int attempted,
            int correct,
            Instant finishedAt)
            throws Exception {
        mockMvc.perform(post("/api/v1/sessions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "topicId": "%s",
                                  "studyType": "%s",
                                  "durationSeconds": %d,
                                  "questionsAttempted": %d,
                                  "questionsCorrect": %d,
                                  "startedAt": "%s",
                                  "finishedAt": "%s"
                                }
                                """.formatted(
                                topicId,
                                studyType,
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

    private UUID createTopic(String accessToken, UUID subjectId, String name) throws Exception {
        String body = mockMvc.perform(post("/api/v1/subjects/" + subjectId + "/topics")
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
