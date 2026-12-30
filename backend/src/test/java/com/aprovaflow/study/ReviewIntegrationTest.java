package com.aprovaflow.study;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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
class ReviewIntegrationTest {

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
    void returnsGroupedReviewsCountsAggregatedQuestionsStatusFilterAndDueToday() throws Exception {
        Session studentA = registerAndLogin("Ana", "ana@example.com", "SenhaAna!2026");
        Session studentB = registerAndLogin("Bruno", "bruno@example.com", "SenhaBruno!2026");

        UUID planId = createPlan(studentA.accessToken(), "Polícia Federal");
        UUID subjectId = createSubject(studentA.accessToken(), planId, "Direito Penal", "#DC2626", 3);

        UUID topicCritical = createTopic(
                studentA.accessToken(), subjectId, "Teoria do Crime", "https://www.tecconcursos.com.br/s/Q1");
        UUID topicAttention = createTopic(
                studentA.accessToken(), subjectId, "Inquérito Policial", null);
        UUID topicMastered = createTopic(
                studentA.accessToken(), subjectId, "Aplicação da Lei Penal", null);

        LocalDate todayUtc = LocalDate.now(ZoneOffset.UTC);

        // TopicCritical: 2 sessões (10 + 10 = 20 questões), última há 4 dias com 40% -> CRITICAL (+2d = hoje - 2d -> vencida!)
        Instant fiveDaysAgo = todayUtc.minusDays(5).atTime(12, 0).toInstant(ZoneOffset.UTC);
        Instant fourDaysAgo = todayUtc.minusDays(4).atTime(12, 0).toInstant(ZoneOffset.UTC);
        recordSession(studentA.accessToken(), topicCritical, 10, 6, fiveDaysAgo);
        recordSession(studentA.accessToken(), topicCritical, 10, 4, fourDaysAgo);

        // TopicAttention: há 7 dias com 70% -> ATTENTION (+7d = hoje -> dueToday = true, overdue = false)
        Instant sevenDaysAgo = todayUtc.minusDays(7).atTime(12, 0).toInstant(ZoneOffset.UTC);
        recordSession(studentA.accessToken(), topicAttention, 10, 7, sevenDaysAgo);

        // TopicMastered: hoje com 90% -> MASTERED (+30d -> dueToday = false)
        Instant todayNoon = todayUtc.atTime(12, 0).toInstant(ZoneOffset.UTC);
        recordSession(studentA.accessToken(), topicMastered, 10, 9, todayNoon);

        // 1. GET /api/v1/reviews sem filtros retorna todos os grupos, contadores e totais de questões
        mockMvc.perform(get("/api/v1/reviews")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentA.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.counts.critical").value(1))
                .andExpect(jsonPath("$.counts.attention").value(1))
                .andExpect(jsonPath("$.counts.mastered").value(1))
                .andExpect(jsonPath("$.counts.dueToday").value(2))
                .andExpect(jsonPath("$.items.length()").value(3))
                .andExpect(jsonPath("$.grouped.CRITICAL[0].topicName").value("Teoria do Crime"))
                .andExpect(jsonPath("$.grouped.CRITICAL[0].externalQuestionsUrl")
                        .value("https://www.tecconcursos.com.br/s/Q1"))
                .andExpect(jsonPath("$.grouped.CRITICAL[0].totalQuestionsAttempted").value(20))
                .andExpect(jsonPath("$.grouped.CRITICAL[0].totalQuestionsCorrect").value(10))
                .andExpect(jsonPath("$.grouped.CRITICAL[0].overdue").value(true))
                .andExpect(jsonPath("$.grouped.CRITICAL[0].dueToday").value(true))
                .andExpect(jsonPath("$.grouped.ATTENTION[0].topicName").value("Inquérito Policial"))
                .andExpect(jsonPath("$.grouped.ATTENTION[0].overdue").value(false))
                .andExpect(jsonPath("$.grouped.ATTENTION[0].dueToday").value(true))
                .andExpect(jsonPath("$.grouped.MASTERED[0].topicName").value("Aplicação da Lei Penal"))
                .andExpect(jsonPath("$.grouped.MASTERED[0].dueToday").value(false));

        // 2. ?dueToday=true inclui vencidas + de hoje e exclui futuras
        mockMvc.perform(get("/api/v1/reviews?dueToday=true")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentA.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.counts.mastered").value(0))
                .andExpect(jsonPath("$.grouped.MASTERED.length()").value(0));

        // 3. ?status=ATTENTION filtra os itens mantendo os contadores das abas
        mockMvc.perform(get("/api/v1/reviews?status=ATTENTION")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentA.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].topicName").value("Inquérito Policial"))
                .andExpect(jsonPath("$.counts.critical").value(1))
                .andExpect(jsonPath("$.counts.attention").value(1))
                .andExpect(jsonPath("$.counts.mastered").value(1));

        // 4. Isolamento entre estudantes: Bruno não vê nada de Ana
        mockMvc.perform(get("/api/v1/reviews")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentB.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(0))
                .andExpect(jsonPath("$.counts.dueToday").value(0));
    }

    @Test
    void returns401UnauthenticatedAnd400ForInvalidStatusQueryParam() throws Exception {
        mockMvc.perform(get("/api/v1/reviews"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        Session student = registerAndLogin("Ana", "ana@example.com", "SenhaAna!2026");

        mockMvc.perform(get("/api/v1/reviews?status=DESCONHECIDO")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + student.accessToken()))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.timestamp").isNotEmpty());
    }

    @Test
    void schedulesAndReschedulesManualReviewWithIsolationAndDateValidation() throws Exception {
        Session studentA = registerAndLogin("Ana", "ana-manual@example.com", "SenhaAna!2026");
        Session studentB = registerAndLogin("Bruno", "bruno-manual@example.com", "SenhaBruno!2026");

        UUID planId = createPlan(studentA.accessToken(), "PF");
        UUID subjectId = createSubject(studentA.accessToken(), planId, "Constitucional", "#7C3AED", 3);
        UUID topicId = createTopic(studentA.accessToken(), subjectId, "Direitos Fundamentais", null);

        LocalDate todayUtc = LocalDate.now(ZoneOffset.UTC);

        mockMvc.perform(post("/api/v1/reviews")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentA.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "topicId": "%s",
                                  "nextReviewDate": "%s",
                                  "status": "CRITICAL"
                                }
                                """.formatted(topicId, todayUtc)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.topicId").value(topicId.toString()))
                .andExpect(jsonPath("$.status").value("CRITICAL"))
                .andExpect(jsonPath("$.nextReviewDate").value(todayUtc.toString()));

        mockMvc.perform(get("/api/v1/reviews")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentA.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.counts.critical").value(1))
                .andExpect(jsonPath("$.counts.dueToday").value(1))
                .andExpect(jsonPath("$.grouped.CRITICAL[0].topicName").value("Direitos Fundamentais"));

        // Data no passado -> 422
        mockMvc.perform(post("/api/v1/reviews")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentA.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "topicId": "%s",
                                  "nextReviewDate": "%s",
                                  "status": "ATTENTION"
                                }
                                """.formatted(topicId, todayUtc.minusDays(1))))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        // Tópico de outro estudante -> 404 anti-enumeração
        mockMvc.perform(post("/api/v1/reviews")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentB.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "topicId": "%s",
                                  "nextReviewDate": "%s",
                                  "status": "ATTENTION"
                                }
                                """.formatted(topicId, todayUtc)))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
    }

    private void recordSession(
            String accessToken, UUID topicId, int attempted, int correct, Instant finishedAt)
            throws Exception {
        mockMvc.perform(post("/api/v1/sessions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "topicId": "%s",
                                  "studyType": "QUESTIONS",
                                  "durationSeconds": 1800,
                                  "questionsAttempted": %d,
                                  "questionsCorrect": %d,
                                  "startedAt": "%s",
                                  "finishedAt": "%s"
                                }
                                """.formatted(
                                topicId,
                                attempted,
                                correct,
                                finishedAt.minusSeconds(1800),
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
