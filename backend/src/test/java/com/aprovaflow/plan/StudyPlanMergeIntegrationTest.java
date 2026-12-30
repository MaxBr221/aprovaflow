package com.aprovaflow.plan;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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
class StudyPlanMergeIntegrationTest {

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
    void mergesPlansPreservingSourcesWithDeduplicationValidationAndIsolation() throws Exception {
        mockMvc.perform(post("/api/v1/plans/merge")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "sourcePlanIds": ["%s", "%s"],
                                  "name": "Sem Auth",
                                  "activate": false
                                }
                                """.formatted(UUID.randomUUID(), UUID.randomUUID())))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        Session studentA = registerAndLogin("Ana", "ana@example.com", "SenhaAna!2026");
        Session studentB = registerAndLogin("Bruno", "bruno@example.com", "SenhaBruno!2026");
        User ana = userRepository.findById(studentA.userId()).orElseThrow();
        ana.updatePlanType(PlanType.PRO, Instant.now());
        userRepository.saveAndFlush(ana);

        UUID pfId = createPlan(studentA.accessToken(), "PF Agente");
        UUID prfId = createPlan(studentA.accessToken(), "PRF Policial");

        UUID pfPort = createSubject(studentA.accessToken(), pfId, "Língua Portuguesa", "#2563EB", 2);
        UUID pfInfo = createSubject(studentA.accessToken(), pfId, "Informática", "#0EA5E9", 3);
        UUID prfPort = createSubject(studentA.accessToken(), prfId, "  lingua   portuguesa ", "#DC2626", 3);
        UUID prfTransito = createSubject(studentA.accessToken(), prfId, "Legislação de Trânsito", "#F59E0B", 3);

        UUID pfTopInterpretacao = createTopic(studentA.accessToken(), pfPort, "Interpretação de Texto", null);
        createTopic(studentA.accessToken(), pfInfo, "Redes de Computadores", null);
        UUID prfTopInterpretacao = createTopic(
                studentA.accessToken(),
                prfPort,
                "interpretacao de texto",
                "https://www.tecconcursos.com.br/s/Q99");
        createTopic(studentA.accessToken(), prfPort, "Concordância Verbal", null);
        createTopic(studentA.accessToken(), prfTransito, "CTB", null);

        // Conclui o tópico em PRF para verificar preservação de progresso na mesclagem
        mockMvc.perform(patch("/api/v1/subjects/" + prfPort + "/topics/" + prfTopInterpretacao + "/toggle-complete")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentA.accessToken()))
                .andExpect(status().isOk());

        // Executa mesclagem não destrutiva ativando o novo edital
        String mergeBody = mockMvc.perform(post("/api/v1/plans/merge")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentA.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "sourcePlanIds": ["%s", "%s"],
                                  "name": "PF + PRF Unificado",
                                  "description": "Ciclo combinado",
                                  "activate": true
                                }
                                """.formatted(pfId, prfId)))
                .andExpect(status().isCreated())
                .andExpect(header().exists(HttpHeaders.LOCATION))
                .andExpect(jsonPath("$.plan.name").value("PF + PRF Unificado"))
                .andExpect(jsonPath("$.plan.active").value(true))
                .andExpect(jsonPath("$.sourcePlansCount").value(2))
                .andExpect(jsonPath("$.mergedSubjectsCount").value(3))
                .andExpect(jsonPath("$.mergedTopicsCount").value(4))
                .andExpect(jsonPath("$.deduplicatedSubjectsCount").value(1))
                .andExpect(jsonPath("$.deduplicatedTopicsCount").value(1))
                .andReturn()
                .getResponse()
                .getContentAsString();

        UUID mergedPlanId = UUID.fromString(objectMapper.readTree(mergeBody).get("plan").get("id").asText());

        // Editais de origem continuam preservados (total 3 editais)
        mockMvc.perform(get("/api/v1/plans")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentA.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(3)));

        // Verifica matérias mescladas e peso máximo (3) + cor da primeira origem
        String subjectsBody = mockMvc.perform(get("/api/v1/plans/" + mergedPlanId + "/subjects")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentA.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(3)))
                .andExpect(jsonPath("$[0].name").value("Língua Portuguesa"))
                .andExpect(jsonPath("$[0].colorHex").value("#2563EB"))
                .andExpect(jsonPath("$[0].weight").value(3))
                .andExpect(jsonPath("$[1].name").value("Informática"))
                .andExpect(jsonPath("$[2].name").value("Legislação de Trânsito"))
                .andReturn()
                .getResponse()
                .getContentAsString();

        UUID mergedPortSubjectId = UUID.fromString(objectMapper.readTree(subjectsBody).get(0).get("id").asText());

        mockMvc.perform(get("/api/v1/subjects/" + mergedPortSubjectId + "/topics")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentA.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].name").value("Interpretação de Texto"))
                .andExpect(jsonPath("$[0].externalQuestionsUrl").value("https://www.tecconcursos.com.br/s/Q99"))
                .andExpect(jsonPath("$[0].completed").value(true))
                .andExpect(jsonPath("$[1].name").value("Concordância Verbal"))
                .andExpect(jsonPath("$[1].completed").value(false));

        // Tópico original de PF permanece não concluído (prova de cópia isolada sem mutação da origem)
        mockMvc.perform(get("/api/v1/subjects/" + pfPort + "/topics")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentA.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(pfTopInterpretacao.toString()))
                .andExpect(jsonPath("$[0].completed").value(false));

        // Validação: menos de 2 editais -> 400 ProblemDetail
        mockMvc.perform(post("/api/v1/plans/merge")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentA.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "sourcePlanIds": ["%s"],
                                  "name": "Inválido",
                                  "activate": false
                                }
                                """.formatted(pfId)))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.errors.sourcePlanIds").exists());

        // Validação de negócio: IDs duplicados -> 422 ProblemDetail
        mockMvc.perform(post("/api/v1/plans/merge")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentA.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "sourcePlanIds": ["%s", "%s"],
                                  "name": "Duplicado",
                                  "activate": false
                                }
                                """.formatted(pfId, pfId)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        // Isolamento: Bruno tentando mesclar editais de Ana -> 404 anti-enumeração
        UUID brunoPlanId = createPlan(studentB.accessToken(), "Bruno Plan");
        mockMvc.perform(post("/api/v1/plans/merge")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentB.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "sourcePlanIds": ["%s", "%s"],
                                  "name": "Tentativa Invasão",
                                  "activate": false
                                }
                                """.formatted(brunoPlanId, pfId)))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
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
        String urlJson = externalQuestionsUrl == null ? "null" : "\"" + externalQuestionsUrl + "\"";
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
