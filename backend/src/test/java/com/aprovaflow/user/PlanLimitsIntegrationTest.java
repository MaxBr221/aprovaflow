package com.aprovaflow.user;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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
class PlanLimitsIntegrationTest {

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
    void enforcesFreePlanLimitsAndUnlocksProEntitlementsAcrossPlansSessionsAndAnalytics()
            throws Exception {
        mockMvc.perform(get("/api/v1/users/me/entitlements"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        Session student = registerAndLogin("Ana", "ana@example.com", "SenhaAna!2026");

        // 1. Estado inicial FREE: 0 editais, maxPlans=1, sessionHistoryDays=7, analytics=["week"]
        mockMvc.perform(get("/api/v1/users/me/entitlements")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + student.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.planType").value("FREE"))
                .andExpect(jsonPath("$.maxPlans").value(1))
                .andExpect(jsonPath("$.currentPlansCount").value(0))
                .andExpect(jsonPath("$.canCreateMorePlans").value(true))
                .andExpect(jsonPath("$.sessionHistoryDays").value(7))
                .andExpect(jsonPath("$.allowedAnalyticsRanges", hasSize(1)))
                .andExpect(jsonPath("$.allowedAnalyticsRanges[0]").value("week"));

        // 2. Cria 1º edital (201), depois 2º edital via POST e template são bloqueados (422)
        UUID plan1Id = createPlan(student.accessToken(), "PF Agente");

        mockMvc.perform(get("/api/v1/users/me/entitlements")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + student.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.currentPlansCount").value(1))
                .andExpect(jsonPath("$.canCreateMorePlans").value(false));

        mockMvc.perform(post("/api/v1/plans")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + student.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "PRF"
                                }
                                """))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail", containsString("Pro")));

        mockMvc.perform(post("/api/v1/plans/templates/TRIBUNAIS")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + student.accessToken()))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        // 3. Registra 1 sessão antiga (15 dias atrás) e 1 sessão recente (1 dia atrás)
        UUID subjectId = createSubject(student.accessToken(), plan1Id, "Português", "#2563EB", 3);
        UUID topicId = createTopic(student.accessToken(), subjectId, "Crase");
        LocalDate todayUtc = LocalDate.now(ZoneOffset.UTC);

        recordSession(
                student.accessToken(),
                topicId,
                3600,
                20,
                10,
                todayUtc.minusDays(15).atTime(10, 0).toInstant(ZoneOffset.UTC));
        recordSession(
                student.accessToken(),
                topicId,
                1800,
                10,
                8,
                todayUtc.minusDays(1).atTime(11, 0).toInstant(ZoneOffset.UTC));

        // FREE vê apenas sessões dos últimos 7 dias e apenas range=week em analytics
        mockMvc.perform(get("/api/v1/sessions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + student.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].durationSeconds").value(1800));

        mockMvc.perform(get("/api/v1/analytics?range=week")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + student.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalDurationSeconds").value(1800));

        mockMvc.perform(get("/api/v1/analytics?range=month")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + student.accessToken()))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail", containsString("Pro")));

        // 4. Upgrade para PRO libera múltiplos editais, histórico completo e ranges month/quarter/year
        User ana = userRepository.findById(student.userId()).orElseThrow();
        ana.updatePlanType(PlanType.PRO, Instant.now());
        userRepository.saveAndFlush(ana);

        mockMvc.perform(get("/api/v1/users/me/entitlements")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + student.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.planType").value("PRO"))
                .andExpect(jsonPath("$.maxPlans").value(nullValue()))
                .andExpect(jsonPath("$.canCreateMorePlans").value(true))
                .andExpect(jsonPath("$.sessionHistoryDays").value(nullValue()))
                .andExpect(jsonPath("$.allowedAnalyticsRanges", hasSize(4)));

        UUID plan2Id = createPlan(student.accessToken(), "PRF Policial");

        mockMvc.perform(post("/api/v1/plans/merge")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + student.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "sourcePlanIds": ["%s", "%s"],
                                  "name": "PF + PRF PRO",
                                  "activate": false
                                }
                                """.formatted(plan1Id, plan2Id)))
                .andExpect(status().isCreated());

        mockMvc.perform(get("/api/v1/sessions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + student.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)));

        mockMvc.perform(get("/api/v1/analytics?range=month")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + student.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.range").value("MONTH"))
                .andExpect(jsonPath("$.dailyHours", hasSize(30)))
                .andExpect(jsonPath("$.totalDurationSeconds").value(5400));

        mockMvc.perform(get("/api/v1/analytics?range=quarter")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + student.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.range").value("QUARTER"))
                .andExpect(jsonPath("$.dailyHours", hasSize(90)));

        mockMvc.perform(get("/api/v1/analytics?range=year")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + student.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.range").value("YEAR"))
                .andExpect(jsonPath("$.dailyHours", hasSize(365)));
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
