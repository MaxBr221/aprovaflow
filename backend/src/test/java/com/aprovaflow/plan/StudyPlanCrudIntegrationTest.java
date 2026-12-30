package com.aprovaflow.plan;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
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
class StudyPlanCrudIntegrationTest {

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
    private StudyPlanRepository studyPlanRepository;

    @Autowired
    private SubjectRepository subjectRepository;

    @Autowired
    private TopicRepository topicRepository;

    @BeforeEach
    void cleanDatabase() {
        userRepository.deleteAll();
    }

    @Test
    void executesFullLifecycleCrudActivationAndCascadingDelete() throws Exception {
        Session student = registerAndLogin("Ana", "ana@example.com", "SenhaAna!2026");
        User ana = userRepository.findById(student.userId()).orElseThrow();
        ana.updatePlanType(PlanType.PRO, Instant.now());
        userRepository.saveAndFlush(ana);

        // 1. Primeiro edital nasce ativo automaticamente (201 + Location)
        String firstBody = mockMvc.perform(post("/api/v1/plans")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + student.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "  Polícia Federal  ",
                                  "description": "Agente de Polícia Federal",
                                  "examDate": "2027-06-20"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(header().string(HttpHeaders.LOCATION, containsString("/api/v1/plans/")))
                .andExpect(jsonPath("$.name").value("Polícia Federal"))
                .andExpect(jsonPath("$.description").value("Agente de Polícia Federal"))
                .andExpect(jsonPath("$.examDate").value("2027-06-20"))
                .andExpect(jsonPath("$.active").value(true))
                .andExpect(jsonPath("$.userId").doesNotExist())
                .andReturn()
                .getResponse()
                .getContentAsString();

        UUID plan1Id = UUID.fromString(objectMapper.readTree(firstBody).get("id").asText());

        // 2. Segundo edital nasce inativo porque já existe ativo
        String secondBody = mockMvc.perform(post("/api/v1/plans")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + student.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "PRF - Policial Rodoviário"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.active").value(false))
                .andReturn()
                .getResponse()
                .getContentAsString();

        UUID plan2Id = UUID.fromString(objectMapper.readTree(secondBody).get("id").asText());

        // 3. PATCH /{id}/activate troca o edital ativo sem violar uq_study_plans_active_per_user
        mockMvc.perform(patch("/api/v1/plans/" + plan2Id + "/activate")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + student.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(plan2Id.toString()))
                .andExpect(jsonPath("$.active").value(true));

        // 4. GET /api/v1/plans retorna o ativo primeiro
        mockMvc.perform(get("/api/v1/plans")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + student.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].id").value(plan2Id.toString()))
                .andExpect(jsonPath("$[0].active").value(true))
                .andExpect(jsonPath("$[1].id").value(plan1Id.toString()))
                .andExpect(jsonPath("$[1].active").value(false));

        // 5. PUT /{id} atualiza dados preservando active = true
        mockMvc.perform(put("/api/v1/plans/" + plan2Id)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + student.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "PRF 2027",
                                  "description": "Edital atualizado",
                                  "examDate": "2027-09-12"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("PRF 2027"))
                .andExpect(jsonPath("$.description").value("Edital atualizado"))
                .andExpect(jsonPath("$.examDate").value("2027-09-12"))
                .andExpect(jsonPath("$.active").value(true));

        // 6. GET /{id} retorna detalhes atualizados
        mockMvc.perform(get("/api/v1/plans/" + plan2Id)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + student.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("PRF 2027"));

        // Anexa matéria e tópico ao plan2 para provar cascata no DELETE /{id}
        Subject subject = subjectRepository.saveAndFlush(
                Subject.create(plan2Id, student.userId(), "Trânsito", "#2563EB", 3, 0, Instant.now()));
        topicRepository.saveAndFlush(
                Topic.create(subject.getId(), student.userId(), "CTB", null, 0, Instant.now()));

        // 7. DELETE /{id} do edital ativo remove em cascata e NÃO ativa plan1 automaticamente
        mockMvc.perform(delete("/api/v1/plans/" + plan2Id)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + student.accessToken()))
                .andExpect(status().isNoContent());

        assertThat(subjectRepository.count()).isZero();
        assertThat(topicRepository.count()).isZero();

        StudyPlan remaining = studyPlanRepository.findById(plan1Id).orElseThrow();
        assertThat(remaining.isActive()).isFalse();
    }

    @Test
    void enforcesStrict404IsolationBetweenStudentsAcrossAllPlanOperations() throws Exception {
        Session studentA = registerAndLogin("Ana", "ana@example.com", "SenhaAna!2026");
        Session studentB = registerAndLogin("Bruno", "bruno@example.com", "SenhaBruno!2026");

        String createdA = mockMvc.perform(post("/api/v1/plans")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentA.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Edital Privado da Ana"
                                }
                                """))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();

        String planAId = objectMapper.readTree(createdA).get("id").asText();

        // Listagem de Bruno não enxerga editais de Ana
        mockMvc.perform(get("/api/v1/plans")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentB.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0))
                .andExpect(content().string(not(containsString("Edital Privado da Ana"))));

        // GET / PUT / PATCH activate / DELETE por Bruno sobre planAId retornam 404 anti-enumeração
        mockMvc.perform(get("/api/v1/plans/" + planAId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentB.accessToken()))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        mockMvc.perform(put("/api/v1/plans/" + planAId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentB.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Tentativa de Edição"
                                }
                                """))
                .andExpect(status().isNotFound());

        mockMvc.perform(patch("/api/v1/plans/" + planAId + "/activate")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentB.accessToken()))
                .andExpect(status().isNotFound());

        mockMvc.perform(delete("/api/v1/plans/" + planAId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentB.accessToken()))
                .andExpect(status().isNotFound());

        // Confirma no banco que o edital de Ana segue intacto e ativo
        StudyPlan anaPlan = studyPlanRepository.findById(UUID.fromString(planAId)).orElseThrow();
        assertThat(anaPlan.getName()).isEqualTo("Edital Privado da Ana");
        assertThat(anaPlan.isActive()).isTrue();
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
