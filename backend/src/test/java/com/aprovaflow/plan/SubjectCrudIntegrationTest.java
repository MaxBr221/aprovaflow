package com.aprovaflow.plan;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.aprovaflow.user.PlanType;
import com.aprovaflow.user.User;
import com.aprovaflow.user.UserRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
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
class SubjectCrudIntegrationTest {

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
    private TopicRepository topicRepository;

    @BeforeEach
    void cleanDatabase() {
        userRepository.deleteAll();
    }

    @Test
    void executesFullSubjectCrudCycleReorderCascadingDeleteAndCompaction() throws Exception {
        Session student = registerAndLogin("Ana", "ana@example.com", "SenhaAna!2026");
        UUID planId = createPlan(student.accessToken(), "Polícia Federal");

        // 1. POST cria matérias anexando cycleOrder 0, 1, 2 e normalizando nome/cor
        UUID s0Id = createSubject(student.accessToken(), planId, "  Língua Portuguesa  ", "#2563eb", 3, 0);
        UUID s1Id = createSubject(student.accessToken(), planId, "Direito Constitucional", "#7C3AED", 3, 1);
        UUID s2Id = createSubject(student.accessToken(), planId, "Informática", "#10B981", 1, 2);

        // 2. GET /subjects lista ordenado por cycleOrder
        mockMvc.perform(get("/api/v1/plans/" + planId + "/subjects")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + student.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[0].id").value(s0Id.toString()))
                .andExpect(jsonPath("$[0].name").value("Língua Portuguesa"))
                .andExpect(jsonPath("$[0].colorHex").value("#2563EB"))
                .andExpect(jsonPath("$[0].cycleOrder").value(0))
                .andExpect(jsonPath("$[1].id").value(s1Id.toString()))
                .andExpect(jsonPath("$[1].cycleOrder").value(1))
                .andExpect(jsonPath("$[2].id").value(s2Id.toString()))
                .andExpect(jsonPath("$[2].cycleOrder").value(2));

        // 3. GET /{subjectId} retorna detalhes sem userId
        mockMvc.perform(get("/api/v1/plans/" + planId + "/subjects/" + s1Id)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + student.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(s1Id.toString()))
                .andExpect(jsonPath("$.planId").value(planId.toString()))
                .andExpect(jsonPath("$.name").value("Direito Constitucional"))
                .andExpect(jsonPath("$.userId").doesNotExist());

        // 4. PUT /{subjectId} edita nome, cor e peso preservando cycleOrder
        mockMvc.perform(put("/api/v1/plans/" + planId + "/subjects/" + s2Id)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + student.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Informática e RLM",
                                  "colorHex": "#0ea5e9",
                                  "weight": 2
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Informática e RLM"))
                .andExpect(jsonPath("$.colorHex").value("#0EA5E9"))
                .andExpect(jsonPath("$.weight").value(2))
                .andExpect(jsonPath("$.cycleOrder").value(2));

        // 5. PATCH /reorder reordena cycleOrder 0..N-1
        mockMvc.perform(patch("/api/v1/plans/" + planId + "/subjects/reorder")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + student.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "subjectIds": ["%s", "%s", "%s"]
                                }
                                """.formatted(s2Id, s0Id, s1Id)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[0].id").value(s2Id.toString()))
                .andExpect(jsonPath("$[0].cycleOrder").value(0))
                .andExpect(jsonPath("$[1].id").value(s0Id.toString()))
                .andExpect(jsonPath("$[1].cycleOrder").value(1))
                .andExpect(jsonPath("$[2].id").value(s1Id.toString()))
                .andExpect(jsonPath("$[2].cycleOrder").value(2));

        // 6. Anexa tópico em s0Id e executa DELETE /{subjectId}: cascata em topics + compactação 0..1
        topicRepository.saveAndFlush(Topic.create(s0Id, student.userId(), "Crase", null, 0, Instant.now()));

        mockMvc.perform(delete("/api/v1/plans/" + planId + "/subjects/" + s0Id)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + student.accessToken()))
                .andExpect(status().isNoContent());

        assertThat(topicRepository.count()).isZero();

        mockMvc.perform(get("/api/v1/plans/" + planId + "/subjects")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + student.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].id").value(s2Id.toString()))
                .andExpect(jsonPath("$[0].cycleOrder").value(0))
                .andExpect(jsonPath("$[1].id").value(s1Id.toString()))
                .andExpect(jsonPath("$[1].cycleOrder").value(1));

        // 7. Nova matéria após exclusão entra em cycleOrder = 2 sem buracos
        createSubject(student.accessToken(), planId, "Direito Penal", "#DC2626", 3, 2);
    }

    @Test
    void enforcesAuthBeanValidationReorderInvariantsAnd404Isolation() throws Exception {
        // 1. Sem JWT -> 401 ProblemDetail
        mockMvc.perform(get("/api/v1/plans/" + UUID.randomUUID() + "/subjects"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        Session studentA = registerAndLogin("Ana", "ana@example.com", "SenhaAna!2026");
        Session studentB = registerAndLogin("Bruno", "bruno@example.com", "SenhaBruno!2026");
        User ana = userRepository.findById(studentA.userId()).orElseThrow();
        ana.updatePlanType(PlanType.PRO, Instant.now());
        userRepository.saveAndFlush(ana);

        UUID planA1 = createPlan(studentA.accessToken(), "Edital A1");
        UUID planA2 = createPlan(studentA.accessToken(), "Edital A2");
        UUID planB1 = createPlan(studentB.accessToken(), "Edital B1");

        UUID subjectA = createSubject(studentA.accessToken(), planA1, "Penal", "#DC2626", 3, 0);

        // 2. Bean Validation -> 400 ProblemDetail com mapa errors
        mockMvc.perform(post("/api/v1/plans/" + planA1 + "/subjects")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentA.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "   ",
                                  "colorHex": "azul",
                                  "weight": 5
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.errors.name").isNotEmpty())
                .andExpect(jsonPath("$.errors.colorHex").isNotEmpty())
                .andExpect(jsonPath("$.errors.weight").isNotEmpty());

        // 3. Reordenação com permutação incompleta ou duplicada -> 422 ProblemDetail
        mockMvc.perform(patch("/api/v1/plans/" + planA1 + "/subjects/reorder")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentA.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "subjectIds": []
                                }
                                """))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(422));

        // 4. Cross-plan da mesma estudante -> 404
        mockMvc.perform(get("/api/v1/plans/" + planA2 + "/subjects/" + subjectA)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentA.accessToken()))
                .andExpect(status().isNotFound());

        mockMvc.perform(put("/api/v1/plans/" + planA2 + "/subjects/" + subjectA)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentA.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Tentativa",
                                  "colorHex": "#111111",
                                  "weight": 1
                                }
                                """))
                .andExpect(status().isNotFound());

        mockMvc.perform(delete("/api/v1/plans/" + planA2 + "/subjects/" + subjectA)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentA.accessToken()))
                .andExpect(status().isNotFound());

        // 5. Isolamento 404 anti-enumeração entre estudantes (Bruno sobre recursos de Ana)
        mockMvc.perform(get("/api/v1/plans/" + planA1 + "/subjects")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentB.accessToken()))
                .andExpect(status().isNotFound());

        mockMvc.perform(post("/api/v1/plans/" + planA1 + "/subjects")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentB.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Invasão",
                                  "colorHex": "#222222",
                                  "weight": 2
                                }
                                """))
                .andExpect(status().isNotFound());

        mockMvc.perform(patch("/api/v1/plans/" + planA1 + "/subjects/reorder")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentB.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "subjectIds": ["%s"]
                                }
                                """.formatted(subjectA)))
                .andExpect(status().isNotFound());

        mockMvc.perform(delete("/api/v1/plans/" + planB1 + "/subjects/" + subjectA)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentB.accessToken()))
                .andExpect(status().isNotFound());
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
            String accessToken,
            UUID planId,
            String name,
            String colorHex,
            int weight,
            int expectedCycleOrder) throws Exception {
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
                .andExpect(header().string(
                        HttpHeaders.LOCATION,
                        containsString("/api/v1/plans/" + planId + "/subjects/")))
                .andExpect(jsonPath("$.planId").value(planId.toString()))
                .andExpect(jsonPath("$.cycleOrder").value(expectedCycleOrder))
                .andExpect(jsonPath("$.userId").doesNotExist())
                .andReturn()
                .getResponse()
                .getContentAsString();

        UUID subjectId = UUID.fromString(objectMapper.readTree(body).get("id").asText());
        mockMvc.perform(get("/api/v1/plans/" + planId + "/subjects/" + subjectId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken))
                .andExpect(status().isOk());
        return subjectId;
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
