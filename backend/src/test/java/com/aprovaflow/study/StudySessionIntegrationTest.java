package com.aprovaflow.study;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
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
import java.time.DayOfWeek;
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

    @Test
    void editsAndDeletesSessionsRecalculatingReviewsStreakAndEnforcingFreeVsProWindow()
            throws Exception {
        Session studentA = registerAndLogin("Ana", "ana-evl03@example.com", "SenhaAna!2026");
        Session studentB = registerAndLogin("Bruno", "bruno-evl03@example.com", "SenhaBruno!2026");

        UUID planId = createPlan(studentA.accessToken(), "Polícia Federal");
        UUID subjectId = createSubject(studentA.accessToken(), planId, "Direito Penal", "#DC2626", 3);
        UUID topic1 = createTopic(studentA.accessToken(), subjectId, "Teoria do Crime");
        UUID topic2 = createTopic(studentA.accessToken(), subjectId, "Penas");

        Instant now = Instant.now().truncatedTo(java.time.temporal.ChronoUnit.SECONDS);
        Instant oldFinished = now.minusSeconds(10L * 86400L);
        Instant yesterdayFinished = now.minusSeconds(86400L);
        Instant todayFinished = now.minusSeconds(1800L);

        String oldJson = mockMvc.perform(post("/api/v1/sessions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentA.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "topicId": "%s",
                                  "studyType": "THEORY",
                                  "durationSeconds": 1200,
                                  "questionsAttempted": 0,
                                  "questionsCorrect": 0,
                                  "startedAt": "%s",
                                  "finishedAt": "%s"
                                }
                                """.formatted(topic2, oldFinished.minusSeconds(1200), oldFinished)))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        UUID oldSessionId = UUID.fromString(objectMapper.readTree(oldJson).get("session").get("id").asText());

        String s1Json = mockMvc.perform(post("/api/v1/sessions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentA.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "topicId": "%s",
                                  "studyType": "QUESTIONS",
                                  "durationSeconds": 1800,
                                  "questionsAttempted": 10,
                                  "questionsCorrect": 9,
                                  "startedAt": "%s",
                                  "finishedAt": "%s"
                                }
                                """.formatted(topic1, yesterdayFinished.minusSeconds(1800), yesterdayFinished)))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        UUID s1Id = UUID.fromString(objectMapper.readTree(s1Json).get("session").get("id").asText());

        String s2Json = mockMvc.perform(post("/api/v1/sessions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentA.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "topicId": "%s",
                                  "studyType": "QUESTIONS",
                                  "durationSeconds": 900,
                                  "questionsAttempted": 10,
                                  "questionsCorrect": 4,
                                  "startedAt": "%s",
                                  "finishedAt": "%s"
                                }
                                """.formatted(topic1, todayFinished.minusSeconds(900), todayFinished)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.currentStreakDays").value(2))
                .andExpect(jsonPath("$.reviewSchedule.status").value("CRITICAL"))
                .andReturn()
                .getResponse()
                .getContentAsString();
        UUID s2Id = UUID.fromString(objectMapper.readTree(s2Json).get("session").get("id").asText());

        // GET /api/v1/sessions no plano Free lista apenas os últimos 7 dias e já traz tópico/matéria/edital
        mockMvc.perform(get("/api/v1/sessions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentA.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].topicName").value("Teoria do Crime"))
                .andExpect(jsonPath("$[0].subjectName").value("Direito Penal"))
                .andExpect(jsonPath("$[0].subjectColorHex").value("#DC2626"))
                .andExpect(jsonPath("$[0].planName").value("Polícia Federal"));

        // Isolamento 404 anti-enumeração para outro estudante
        mockMvc.perform(patch("/api/v1/sessions/" + s2Id)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentB.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"questionsAttempted\":10,\"questionsCorrect\":8}"))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
        mockMvc.perform(delete("/api/v1/sessions/" + s2Id)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentB.accessToken()))
                .andExpect(status().isNotFound());

        // Free bloqueia editar/excluir sessão antiga (> 7 dias) com 422
        mockMvc.perform(patch("/api/v1/sessions/" + oldSessionId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentA.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"durationSeconds\":1500}"))
                .andExpect(status().isUnprocessableEntity());
        mockMvc.perform(delete("/api/v1/sessions/" + oldSessionId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentA.accessToken()))
                .andExpect(status().isUnprocessableEntity());

        // PATCH de sessão recente recalcula revisão (CRITICAL 40% -> MASTERED 90%) mantendo streak = 2
        // e reajusta startedAt proporcionalmente quando apenas durationSeconds é alterado
        mockMvc.perform(patch("/api/v1/sessions/" + s2Id)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentA.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "questionsAttempted": 10,
                                  "questionsCorrect": 9,
                                  "durationSeconds": 1200
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.session.durationSeconds").value(1200))
                .andExpect(jsonPath("$.session.startedAt").value(todayFinished.minusSeconds(1200).toString()))
                .andExpect(jsonPath("$.session.finishedAt").value(todayFinished.toString()))
                .andExpect(jsonPath("$.session.topicName").value("Teoria do Crime"))
                .andExpect(jsonPath("$.reviewSchedule.status").value("MASTERED"))
                .andExpect(jsonPath("$.reviewSchedule.accuracyRate").value(90.0))
                .andExpect(jsonPath("$.currentStreakDays").value(2));

        mockMvc.perform(get("/api/v1/reviews")
                        .param("status", "MASTERED")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentA.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].topicId").value(topic1.toString()))
                .andExpect(jsonPath("$.items[0].status").value("MASTERED"))
                .andExpect(jsonPath("$.items[0].accuracyRate").value(90.0))
                .andExpect(jsonPath("$.counts.mastered").value(1))
                .andExpect(jsonPath("$.counts.critical").value(0));

        mockMvc.perform(get("/api/v1/reviews")
                        .param("status", "CRITICAL")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentA.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(0))
                .andExpect(jsonPath("$.counts.critical").value(0));

        // DELETE de s2 faz topic1 regredir para s1 (90%) e reduz streak para 1
        mockMvc.perform(delete("/api/v1/sessions/" + s2Id)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentA.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.deletedSessionId").value(s2Id.toString()))
                .andExpect(jsonPath("$.currentStreakDays").value(1))
                .andExpect(jsonPath("$.lastStudyDate").value(LocalDate.ofInstant(yesterdayFinished, ZoneOffset.UTC).toString()));

        // DELETE de s1 remove a última sessão do topic1 -> review_schedule de topic1 é apagado
        mockMvc.perform(delete("/api/v1/sessions/" + s1Id)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentA.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.currentStreakDays").value(1));
        assertThat(reviewScheduleRepository.findByTopicIdAndUserId(topic1, studentA.userId())).isEmpty();

        mockMvc.perform(get("/api/v1/reviews")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentA.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].topicId").value(topic2.toString()))
                .andExpect(jsonPath("$.counts.mastered").value(0))
                .andExpect(jsonPath("$.counts.attention").value(1));

        // Upgrade para PRO libera edição e exclusão da sessão de 10 dias atrás (e ao excluir zera ofensiva e reviews)
        User proStudent = userRepository.findById(studentA.userId()).orElseThrow();
        proStudent.updatePlanType(PlanType.PRO, Instant.now());
        userRepository.saveAndFlush(proStudent);

        mockMvc.perform(get("/api/v1/sessions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentA.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));

        mockMvc.perform(patch("/api/v1/sessions/" + oldSessionId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentA.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"durationSeconds\":1500}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.session.durationSeconds").value(1500));

        mockMvc.perform(delete("/api/v1/sessions/" + oldSessionId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentA.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.currentStreakDays").value(0))
                .andExpect(jsonPath("$.lastStudyDate").isEmpty());

        assertThat(reviewScheduleRepository.findByTopicIdAndUserId(topic2, studentA.userId())).isEmpty();

        mockMvc.perform(get("/api/v1/reviews")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentA.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(0))
                .andExpect(jsonPath("$.counts.critical").value(0))
                .andExpect(jsonPath("$.counts.attention").value(0))
                .andExpect(jsonPath("$.counts.mastered").value(0));
    }

    @Test
    void preservesStreakAcrossConfiguredRestWeekdaysUpToTwoAndResetsWhenSkippedDayIsNotRest()
            throws Exception {
        Session student = registerAndLogin("Lucas", "lucas-folga@example.com", "SenhaLucas!2026");
        UUID planId = createPlan(student.accessToken(), "TRTs");
        UUID subjectId = createSubject(student.accessToken(), planId, "Trabalho", "#0EA5E9", 3);
        UUID topicId = createTopic(student.accessToken(), subjectId, "Jornada");

        // Mais de 2 dias de folga -> Bean Validation 400
        mockMvc.perform(patch("/api/v1/users/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + student.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"restWeekdays\":[\"FRIDAY\",\"SATURDAY\",\"SUNDAY\"]}"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(patch("/api/v1/users/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + student.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"restWeekdays\":[\"SUNDAY\",\"SATURDAY\"]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.restWeekdays.length()").value(2))
                .andExpect(jsonPath("$.restWeekdays[0]").value("SATURDAY"))
                .andExpect(jsonPath("$.restWeekdays[1]").value("SUNDAY"));

        // Sexta 2026-12-25 -> streak 1
        mockMvc.perform(post("/api/v1/sessions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + student.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "topicId": "%s",
                                  "studyType": "THEORY",
                                  "durationSeconds": 1800,
                                  "questionsAttempted": 0,
                                  "questionsCorrect": 0,
                                  "startedAt": "2026-12-25T10:00:00Z",
                                  "finishedAt": "2026-12-25T10:30:00Z"
                                }
                                """.formatted(topicId)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.currentStreakDays").value(1));

        // Pula sábado e domingo (2 folgas planejadas) e estuda na segunda 2026-12-28 -> ofensiva sobe para 2
        mockMvc.perform(post("/api/v1/sessions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + student.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "topicId": "%s",
                                  "studyType": "THEORY",
                                  "durationSeconds": 1800,
                                  "questionsAttempted": 0,
                                  "questionsCorrect": 0,
                                  "startedAt": "2026-12-28T10:00:00Z",
                                  "finishedAt": "2026-12-28T10:30:00Z"
                                }
                                """.formatted(topicId)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.currentStreakDays").value(2));

        // Pula terça (não é folga) até quarta 2026-12-30 -> ofensiva reinicia para 1
        mockMvc.perform(post("/api/v1/sessions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + student.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "topicId": "%s",
                                  "studyType": "THEORY",
                                  "durationSeconds": 1800,
                                  "questionsAttempted": 0,
                                  "questionsCorrect": 0,
                                  "startedAt": "2026-12-30T10:00:00Z",
                                  "finishedAt": "2026-12-30T10:30:00Z"
                                }
                                """.formatted(topicId)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.currentStreakDays").value(1));

        // Remover folgas volta restWeekdays para lista vazia
        mockMvc.perform(patch("/api/v1/users/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + student.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"restWeekdays\":[]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.restWeekdays.length()").value(0));

        User persisted = userRepository.findById(student.userId()).orElseThrow();
        assertThat(persisted.getRestWeekdays()).isEmpty();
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
