package com.aprovaflow.study;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.aprovaflow.user.User;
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
class StudySessionIntegrationTest {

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

    @Autowired
    private StudySessionRepository studySessionRepository;

    @Autowired
    private ReviewScheduleRepository reviewScheduleRepository;

    @BeforeEach
    void cleanDatabase() {
        userRepository.deleteAll();
    }

    @Test
    void recordsSessionsUpdatingReviewScheduleAndStreakInSingleTransactionAndListsChronologically()
            throws Exception {
        Session student = registerAndLogin("Ana", "ana@example.com", "SenhaAna!2026");
        UUID planId = createPlan(student.accessToken(), "Polícia Federal");
        UUID subjectId = createSubject(student.accessToken(), planId, "Direito Penal", "#DC2626", 3);
        UUID topicId = createTopic(student.accessToken(), subjectId, "Teoria do Crime");

        // 1. Primeira sessão em 2026-12-20 com 50% -> CRITICAL (+2d), streak = 1
        mockMvc.perform(post("/api/v1/sessions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + student.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "topicId": "%s",
                                  "studyType": "QUESTIONS",
                                  "durationSeconds": 1800,
                                  "questionsAttempted": 10,
                                  "questionsCorrect": 5,
                                  "startedAt": "2026-12-20T14:00:00Z",
                                  "finishedAt": "2026-12-20T14:30:00Z"
                                }
                                """.formatted(topicId)))
                .andExpect(status().isCreated())
                .andExpect(header().string(HttpHeaders.LOCATION, containsString("/api/v1/sessions/")))
                .andExpect(jsonPath("$.session.topicId").value(topicId.toString()))
                .andExpect(jsonPath("$.session.accuracyRate").value(50.0))
                .andExpect(jsonPath("$.session.userId").doesNotExist())
                .andExpect(jsonPath("$.reviewSchedule.status").value("CRITICAL"))
                .andExpect(jsonPath("$.reviewSchedule.nextReviewDate").value("2026-12-22"))
                .andExpect(jsonPath("$.currentStreakDays").value(1))
                .andExpect(jsonPath("$.lastStudyDate").value("2026-12-20"));

        // 2. Dia consecutivo (2026-12-21) sem questões -> ATTENTION (+7d, preserva 50%), streak = 2
        mockMvc.perform(post("/api/v1/sessions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + student.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "topicId": "%s",
                                  "studyType": "THEORY",
                                  "durationSeconds": 2400,
                                  "questionsAttempted": 0,
                                  "questionsCorrect": 0,
                                  "finishedAt": "2026-12-21T10:00:00Z"
                                }
                                """.formatted(topicId)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.session.startedAt").value("2026-12-21T09:20:00Z"))
                .andExpect(jsonPath("$.reviewSchedule.status").value("ATTENTION"))
                .andExpect(jsonPath("$.reviewSchedule.accuracyRate").value(50.0))
                .andExpect(jsonPath("$.reviewSchedule.nextReviewDate").value("2026-12-28"))
                .andExpect(jsonPath("$.currentStreakDays").value(2))
                .andExpect(jsonPath("$.lastStudyDate").value("2026-12-21"));

        // 3. Mesmo dia (2026-12-21) com 90% -> MASTERED (+30d), mantém streak = 2
        mockMvc.perform(post("/api/v1/sessions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + student.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "topicId": "%s",
                                  "studyType": "REVIEW",
                                  "durationSeconds": 1200,
                                  "questionsAttempted": 10,
                                  "questionsCorrect": 9,
                                  "startedAt": "2026-12-21T19:00:00Z",
                                  "finishedAt": "2026-12-21T19:20:00Z"
                                }
                                """.formatted(topicId)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.reviewSchedule.status").value("MASTERED"))
                .andExpect(jsonPath("$.reviewSchedule.nextReviewDate").value("2027-01-20"))
                .andExpect(jsonPath("$.currentStreakDays").value(2));

        // Apenas uma agenda única por tópico persistida em review_schedules
        assertThat(reviewScheduleRepository.count()).isEqualTo(1L);
        assertThat(studySessionRepository.count()).isEqualTo(3L);

        // GET /api/v1/auth/me reflete ofensiva persistida no usuário; upgrade para PRO libera histórico completo (> 7d)
        User persistedUser = userRepository.findById(student.userId()).orElseThrow();
        assertThat(persistedUser.getCurrentStreakDays()).isEqualTo(2);
        assertThat(persistedUser.getLastStudyDate()).hasToString("2026-12-21");
        persistedUser.updatePlanType(PlanType.PRO, Instant.now());
        userRepository.saveAndFlush(persistedUser);

        // GET /api/v1/sessions retorna sessões ordenadas da mais recente para a mais antiga
        mockMvc.perform(get("/api/v1/sessions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + student.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[0].studyType").value("REVIEW"))
                .andExpect(jsonPath("$[1].studyType").value("THEORY"))
                .andExpect(jsonPath("$[2].studyType").value("QUESTIONS"))
                .andExpect(jsonPath("$[0].userId").doesNotExist());
    }

    @Test
    void enforcesAuthValidationAnd404IsolationWithoutPartialSideEffects() throws Exception {
        mockMvc.perform(get("/api/v1/sessions"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        Session studentA = registerAndLogin("Ana", "ana@example.com", "SenhaAna!2026");
        Session studentB = registerAndLogin("Bruno", "bruno@example.com", "SenhaBruno!2026");

        UUID planA = createPlan(studentA.accessToken(), "Edital A");
        UUID subjectA = createSubject(studentA.accessToken(), planA, "Constitucional", "#7C3AED", 3);
        UUID topicA = createTopic(studentA.accessToken(), subjectA, "Controle Concentrado");

        // Bean Validation -> 400
        mockMvc.perform(post("/api/v1/sessions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentA.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "topicId": "%s",
                                  "studyType": "QUESTIONS",
                                  "durationSeconds": 0,
                                  "questionsAttempted": 10,
                                  "questionsCorrect": 5
                                }
                                """.formatted(topicA)))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.errors.durationSeconds").isNotEmpty());

        // Regra de negócio (acertos > resolvidas) -> 422 sem persistir nada
        mockMvc.perform(post("/api/v1/sessions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentA.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "topicId": "%s",
                                  "studyType": "QUESTIONS",
                                  "durationSeconds": 900,
                                  "questionsAttempted": 5,
                                  "questionsCorrect": 6
                                }
                                """.formatted(topicA)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        // Bruno tentando registrar sessão em tópico da Ana -> 404 anti-enumeração
        mockMvc.perform(post("/api/v1/sessions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentB.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "topicId": "%s",
                                  "studyType": "THEORY",
                                  "durationSeconds": 900,
                                  "questionsAttempted": 0,
                                  "questionsCorrect": 0
                                }
                                """.formatted(topicA)))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        assertThat(studySessionRepository.count()).isZero();
        assertThat(reviewScheduleRepository.count()).isZero();
    }

    @Test
    void emitsImmediateFatigueAlertWhenContinuousStudyBlockCrossesThresholdWithAccuracyDrop()
            throws Exception {
        Session student = registerAndLogin("Ana", "ana-fadiga@example.com", "SenhaAna!2026");
        UUID planId = createPlan(student.accessToken(), "Polícia Federal");
        UUID subjectId = createSubject(student.accessToken(), planId, "Direito Penal", "#DC2626", 3);
        UUID topicId = createTopic(student.accessToken(), subjectId, "Teoria do Crime");

        LocalDate yesterday = LocalDate.now(ZoneOffset.UTC).minusDays(1);
        Instant s1Start = yesterday.atTime(13, 0).toInstant(ZoneOffset.UTC);
        Instant s1End = yesterday.atTime(13, 35).toInstant(ZoneOffset.UTC);
        Instant s2Start = yesterday.atTime(13, 45).toInstant(ZoneOffset.UTC);
        Instant s2End = yesterday.atTime(14, 20).toInstant(ZoneOffset.UTC);

        String firstResponse = mockMvc.perform(post("/api/v1/sessions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + student.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "topicId": "%s",
                                  "studyType": "QUESTIONS",
                                  "durationSeconds": 2100,
                                  "questionsAttempted": 20,
                                  "questionsCorrect": 18,
                                  "startedAt": "%s",
                                  "finishedAt": "%s"
                                }
                                """.formatted(topicId, s1Start, s1End)))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertThat(objectMapper.readTree(firstResponse).get("fatigueAlert").isNull()).isTrue();

        mockMvc.perform(post("/api/v1/sessions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + student.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "topicId": "%s",
                                  "studyType": "QUESTIONS",
                                  "durationSeconds": 2100,
                                  "questionsAttempted": 15,
                                  "questionsCorrect": 9,
                                  "startedAt": "%s",
                                  "finishedAt": "%s"
                                }
                                """.formatted(topicId, s2Start, s2End)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.fatigueAlert.level").value("HIGH_FATIGUE"))
                .andExpect(jsonPath("$.fatigueAlert.continuousMinutes").value(70))
                .andExpect(jsonPath("$.fatigueAlert.baselineAccuracyRate").value(90.0))
                .andExpect(jsonPath("$.fatigueAlert.currentAccuracyRate").value(60.0))
                .andExpect(jsonPath("$.fatigueAlert.accuracyDropPoints").value(30.0))
                .andExpect(jsonPath("$.fatigueAlert.message").isNotEmpty());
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
