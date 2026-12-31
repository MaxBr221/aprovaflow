package com.aprovaflow.mockexam;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.aprovaflow.user.UserRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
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
    "JWT_SECRET=test-jwt-secret-with-at-least-32-bytes-length!"
})
class MockExamIntegrationTest {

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
    private MockExamRepository mockExamRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void cleanDatabase() {
        userRepository.deleteAll();
    }

    @Test
    void returns401UnauthenticatedOnMockExamsRoutes() throws Exception {
        UUID randomId = UUID.randomUUID();
        mockMvc.perform(get("/api/v1/mock-exams"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
        mockMvc.perform(post("/api/v1/mock-exams")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
        mockMvc.perform(put("/api/v1/mock-exams/" + randomId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(delete("/api/v1/mock-exams/" + randomId))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void executesFullLifecycleCrudCountdownUserIsolationAndCascadeDelete() throws Exception {
        Session studentA = registerAndLogin("Ana", "ana-evl05@example.com", "SenhaAna!2026");
        Session studentB = registerAndLogin("Bruno", "bruno-evl05@example.com", "SenhaBruno!2026");

        LocalDate todayUtc = LocalDate.now(ZoneOffset.UTC);
        LocalDate targetExamDate = todayUtc.plusDays(45);

        UUID activePlanId = createPlan(studentA.accessToken(), "Polícia Federal", targetExamDate);
        // Cria segundo edital com outro estudante (verificando isolamento entre editais/estudantes)
        UUID bPlanId = createPlan(studentB.accessToken(), "Receita Federal", null);

        // Visão inicial vazia já traz contagem regressiva do edital ativo (45 dias) no plano Free
        mockMvc.perform(get("/api/v1/mock-exams")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentA.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.planId").value(activePlanId.toString()))
                .andExpect(jsonPath("$.planName").value("Polícia Federal"))
                .andExpect(jsonPath("$.planExamDate").value(targetExamDate.toString()))
                .andExpect(jsonPath("$.daysUntilExam").value(45))
                .andExpect(jsonPath("$.totalMockExams").value(0))
                .andExpect(jsonPath("$.items.length()").value(0));

        // Validações 400 (Bean Validation) e 422 (regra de negócio: soma != total / CUSTOM sem penalidade)
        mockMvc.perform(post("/api/v1/mock-exams")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentA.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "planId": "%s",
                                  "title": "  ",
                                  "takenOn": "2026-12-10",
                                  "scoringMode": "CEBRASPE",
                                  "totalQuestions": 100,
                                  "correctAnswers": 50,
                                  "wrongAnswers": 30,
                                  "blankAnswers": 20
                                }
                                """.formatted(activePlanId)))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        mockMvc.perform(post("/api/v1/mock-exams")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentA.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "planId": "%s",
                                  "title": "Soma errada",
                                  "takenOn": "2026-12-10",
                                  "scoringMode": "CEBRASPE",
                                  "totalQuestions": 120,
                                  "correctAnswers": 70,
                                  "wrongAnswers": 20,
                                  "blankAnswers": 10
                                }
                                """.formatted(activePlanId)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        mockMvc.perform(post("/api/v1/mock-exams")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentA.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "planId": "%s",
                                  "title": "Custom sem penalidade",
                                  "takenOn": "2026-12-10",
                                  "scoringMode": "CUSTOM",
                                  "totalQuestions": 100,
                                  "correctAnswers": 60,
                                  "wrongAnswers": 30,
                                  "blankAnswers": 10
                                }
                                """.formatted(activePlanId)))
                .andExpect(status().isUnprocessableEntity());

        // Criação 1: Cebraspe (120 questões, 80 acertos, 25 erros, 15 em branco -> bruta 80.00, líquida 55.00, 45.83%)
        String created1Json = mockMvc.perform(post("/api/v1/mock-exams")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentA.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "planId": "%s",
                                  "title": "Simulado PF #01 - Cebraspe",
                                  "takenOn": "2026-12-10",
                                  "scoringMode": "CEBRASPE",
                                  "totalQuestions": 120,
                                  "correctAnswers": 80,
                                  "wrongAnswers": 25,
                                  "blankAnswers": 15,
                                  "durationMinutes": 240,
                                  "notes": "Bom controle de tempo"
                                }
                                """.formatted(activePlanId)))
                .andExpect(status().isCreated())
                .andExpect(header().exists(HttpHeaders.LOCATION))
                .andExpect(jsonPath("$.rawScore").value(80.0))
                .andExpect(jsonPath("$.netScore").value(55.0))
                .andExpect(jsonPath("$.netPercentage").value(45.83))
                .andReturn()
                .getResponse()
                .getContentAsString();
        UUID exam1Id = UUID.fromString(objectMapper.readTree(created1Json).get("id").asText());

        // Criação 2: Custom com penalidade 0.25 (100 questões, 80 acertos, 12 erros, 8 em branco -> bruta 80.00, líquida 77.00, 77.00%)
        String created2Json = mockMvc.perform(post("/api/v1/mock-exams")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentA.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "planId": "%s",
                                  "title": "Simulado PF #02 - Custom 0.25",
                                  "takenOn": "2026-12-20",
                                  "scoringMode": "CUSTOM",
                                  "wrongPenalty": 0.25,
                                  "totalQuestions": 100,
                                  "correctAnswers": 80,
                                  "wrongAnswers": 12,
                                  "blankAnswers": 8,
                                  "durationMinutes": 210
                                }
                                """.formatted(activePlanId)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.wrongPenalty").value(0.25))
                .andExpect(jsonPath("$.rawScore").value(80.0))
                .andExpect(jsonPath("$.netScore").value(77.0))
                .andExpect(jsonPath("$.netPercentage").value(77.0))
                .andReturn()
                .getResponse()
                .getContentAsString();
        UUID exam2Id = UUID.fromString(objectMapper.readTree(created2Json).get("id").asText());

        // GET ?planId= consolidado com KPIs e ordenação cronológica
        mockMvc.perform(get("/api/v1/mock-exams")
                        .param("planId", activePlanId.toString())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentA.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalMockExams").value(2))
                .andExpect(jsonPath("$.latestNetScore").value(77.0))
                .andExpect(jsonPath("$.bestNetScore").value(77.0))
                .andExpect(jsonPath("$.averageNetPercentage").value(61.42))
                .andExpect(jsonPath("$.scoreDeltaSinceFirst").value(22.0))
                .andExpect(jsonPath("$.items[0].id").value(exam1Id.toString()))
                .andExpect(jsonPath("$.items[1].id").value(exam2Id.toString()));

        // Isolamento 404 anti-enumeração entre estudantes
        mockMvc.perform(get("/api/v1/mock-exams")
                        .param("planId", activePlanId.toString())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentB.accessToken()))
                .andExpect(status().isNotFound());
        mockMvc.perform(put("/api/v1/mock-exams/" + exam1Id)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentB.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "planId": "%s",
                                  "title": "Tentativa",
                                  "takenOn": "2026-12-10",
                                  "scoringMode": "MULTIPLE_CHOICE",
                                  "totalQuestions": 50,
                                  "correctAnswers": 30,
                                  "wrongAnswers": 20,
                                  "blankAnswers": 0
                                }
                                """.formatted(bPlanId)))
                .andExpect(status().isNotFound());
        mockMvc.perform(delete("/api/v1/mock-exams/" + exam1Id)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentB.accessToken()))
                .andExpect(status().isNotFound());

        // Edição pelo proprietário para Múltipla Escolha recalcula nota líquida sem desconto
        mockMvc.perform(put("/api/v1/mock-exams/" + exam1Id)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentA.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "planId": "%s",
                                  "title": "Simulado PF #01 - Corrigido",
                                  "takenOn": "2026-12-10",
                                  "scoringMode": "MULTIPLE_CHOICE",
                                  "totalQuestions": 120,
                                  "correctAnswers": 80,
                                  "wrongAnswers": 25,
                                  "blankAnswers": 15,
                                  "durationMinutes": 240
                                }
                                """.formatted(activePlanId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Simulado PF #01 - Corrigido"))
                .andExpect(jsonPath("$.wrongPenalty").value(0.0))
                .andExpect(jsonPath("$.netScore").value(80.0))
                .andExpect(jsonPath("$.netPercentage").value(66.67));

        // Exclusão -> 204 e overview reflete apenas 1 simulado
        mockMvc.perform(delete("/api/v1/mock-exams/" + exam1Id)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentA.accessToken()))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/v1/mock-exams")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentA.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalMockExams").value(1))
                .andExpect(jsonPath("$.items[0].id").value(exam2Id.toString()));

        // ON DELETE CASCADE ao excluir o edital remove os simulados vinculados
        mockMvc.perform(delete("/api/v1/plans/" + activePlanId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentA.accessToken()))
                .andExpect(status().isNoContent());
        assertThat(mockExamRepository.findByIdAndUserId(exam2Id, studentA.userId())).isEmpty();

        // Constraint CHECK da V7 rejeita soma incompatível diretamente no PostgreSQL
        assertThatThrownBy(() -> jdbcTemplate.update(
                """
                INSERT INTO mock_exams (
                    user_id, plan_id, title, taken_on, scoring_mode, wrong_penalty,
                    total_questions, correct_answers, wrong_answers, blank_answers,
                    raw_score, net_score, net_percentage, created_at, updated_at
                ) VALUES (?, ?, 'SQL inválido', DATE '2026-12-20', 'CEBRASPE', 1.0000,
                          100, 50, 10, 10, 50.00, 40.00, 40.00, NOW(), NOW())
                """,
                studentB.userId(),
                bPlanId))
                .hasMessageContaining("ck_mock_exams_counts_valid");
    }

    private UUID createPlan(String accessToken, String name, LocalDate examDate) throws Exception {
        String examDateJson = examDate != null ? "\"" + examDate + "\"" : "null";
        String body = mockMvc.perform(post("/api/v1/plans")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "%s",
                                  "examDate": %s
                                }
                                """.formatted(name, examDateJson)))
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
