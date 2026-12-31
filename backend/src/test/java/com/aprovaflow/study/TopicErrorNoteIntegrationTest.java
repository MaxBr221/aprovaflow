package com.aprovaflow.study;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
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
class TopicErrorNoteIntegrationTest {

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
    void enforcesCrudMultiTenantIsolationFree10LimitAndProUnlock() throws Exception {
        mockMvc.perform(get("/api/v1/error-notes"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        Session studentA = registerAndLogin("Ana", "ana@example.com", "SenhaAna!2026");
        Session studentB = registerAndLogin("Bruno", "bruno@example.com", "SenhaBruno!2026");

        UUID planId = createPlan(studentA.accessToken(), "PF");
        UUID subjectId = createSubject(studentA.accessToken(), planId, "Português", "#2563EB", 3);
        UUID topicId = createTopic(studentA.accessToken(), subjectId, "Crase");

        // 1. Cria 1ª anotação
        String createdBody = mockMvc.perform(post("/api/v1/topics/" + topicId + "/error-notes")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentA.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "summary": "Crase antes de palavras masculinas",
                                  "details": "Exceção apenas quando subentendido 'à moda de'.",
                                  "questionUrl": "https://www.tecconcursos.com.br/questoes/10"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.summary").value("Crase antes de palavras masculinas"))
                .andExpect(jsonPath("$.resolved").value(false))
                .andReturn()
                .getResponse()
                .getContentAsString();

        UUID noteId = UUID.fromString(objectMapper.readTree(createdBody).get("id").asText());

        // 2. Edita, marca como resolvida e valida overview
        mockMvc.perform(put("/api/v1/error-notes/" + noteId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentA.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "summary": "Crase antes de palavra masculina (à moda de)",
                                  "details": "Regra revisada.",
                                  "questionUrl": null
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.summary").value("Crase antes de palavra masculina (à moda de)"))
                .andExpect(jsonPath("$.questionUrl").value(nullValue()));

        mockMvc.perform(patch("/api/v1/error-notes/" + noteId + "/toggle-resolved")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentA.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.resolved").value(true))
                .andExpect(jsonPath("$.resolvedAt").isNotEmpty());

        mockMvc.perform(get("/api/v1/error-notes?resolved=true")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentA.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.totalCount").value(1))
                .andExpect(jsonPath("$.pendingCount").value(0))
                .andExpect(jsonPath("$.maxNotes").value(10))
                .andExpect(jsonPath("$.canCreateMore").value(true));

        // 3. Isolamento multi-tenant: Bruno não acessa tópico nem anotação de Ana
        mockMvc.perform(get("/api/v1/topics/" + topicId + "/error-notes")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentB.accessToken()))
                .andExpect(status().isNotFound());

        mockMvc.perform(patch("/api/v1/error-notes/" + noteId + "/toggle-resolved")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentB.accessToken()))
                .andExpect(status().isNotFound());

        mockMvc.perform(delete("/api/v1/error-notes/" + noteId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentB.accessToken()))
                .andExpect(status().isNotFound());

        // 4. Preenche até 10 anotações no plano Free -> 11ª é bloqueada com 422
        for (int i = 2; i <= 10; i++) {
            mockMvc.perform(post("/api/v1/topics/" + topicId + "/error-notes")
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentA.accessToken())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {
                                      "summary": "Anotação #%d"
                                    }
                                    """.formatted(i)))
                    .andExpect(status().isCreated());
        }

        mockMvc.perform(post("/api/v1/topics/" + topicId + "/error-notes")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentA.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "summary": "11ª anotação bloqueada"
                                }
                                """))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail", containsString("Pro")));

        mockMvc.perform(get("/api/v1/error-notes")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentA.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalCount").value(10))
                .andExpect(jsonPath("$.canCreateMore").value(false));

        // 5. Upgrade para PRO libera a 11ª anotação e exclui item
        User ana = userRepository.findById(studentA.userId()).orElseThrow();
        ana.updatePlanType(PlanType.PRO, Instant.now());
        userRepository.saveAndFlush(ana);

        mockMvc.perform(post("/api/v1/topics/" + topicId + "/error-notes")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentA.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "summary": "11ª anotação liberada no Pro"
                                }
                                """))
                .andExpect(status().isCreated());

        mockMvc.perform(delete("/api/v1/error-notes/" + noteId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentA.accessToken()))
                .andExpect(status().isNoContent());
    }

    @Test
    void enforcesClozeProGateAndPersistsSm2SchedulingAcrossReviews() throws Exception {
        Session student = registerAndLogin("Lucas", "lucas-anki@example.com", "SenhaLucas!2026");
        UUID planId = createPlan(student.accessToken(), "PF");
        UUID subjectId = createSubject(student.accessToken(), planId, "Constitucional", "#059669", 3);
        UUID topicId = createTopic(student.accessToken(), subjectId, "Remédios Constitucionais");

        // Free bloqueado ao tentar criar flashcard com Lacuna (Cloze)
        mockMvc.perform(post("/api/v1/topics/" + topicId + "/error-notes")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + student.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "summary": "Prazo do MS é {{120 dias}}.",
                                  "cardType": "CLOZE"
                                }
                                """))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail", containsString("Pro")));

        // Free cria flashcard básico com gabarito curto
        String basicBody = mockMvc.perform(post("/api/v1/topics/" + topicId + "/error-notes")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + student.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "summary": "Cabe HC contra punição disciplinar militar (mérito)?",
                                  "details": "CF art. 142, §2º.",
                                  "cardType": "BASIC",
                                  "answer": "Não cabe quanto ao mérito administrativo"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.cardType").value("BASIC"))
                .andExpect(jsonPath("$.answer").value("Não cabe quanto ao mérito administrativo"))
                .andExpect(jsonPath("$.dueToday").value(true))
                .andReturn()
                .getResponse()
                .getContentAsString();
        UUID basicId = UUID.fromString(objectMapper.readTree(basicBody).get("id").asText());

        // Avalia como GOOD -> avança intervalo para 1 dia e sai de dueOnly=true
        mockMvc.perform(post("/api/v1/error-notes/" + basicId + "/review")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + student.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "rating": "GOOD"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.repetitions").value(1))
                .andExpect(jsonPath("$.intervalDays").value(1))
                .andExpect(jsonPath("$.dueToday").value(false));

        mockMvc.perform(get("/api/v1/error-notes?dueOnly=true")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + student.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(0)))
                .andExpect(jsonPath("$.dueCount").value(0));

        // Avalia como AGAIN -> volta imediatamente para dueOnly=true e soma 1 lapso
        mockMvc.perform(post("/api/v1/error-notes/" + basicId + "/review")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + student.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "rating": "AGAIN"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.repetitions").value(0))
                .andExpect(jsonPath("$.lapses").value(1))
                .andExpect(jsonPath("$.intervalDays").value(0))
                .andExpect(jsonPath("$.dueToday").value(true));

        // Avalia como DONE ("Acertei") -> conclui o card para não acumular na fila
        mockMvc.perform(post("/api/v1/error-notes/" + basicId + "/review")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + student.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "rating": "DONE"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.resolved").value(true))
                .andExpect(jsonPath("$.dueToday").value(false));

        mockMvc.perform(get("/api/v1/error-notes?dueOnly=true")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + student.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(0)))
                .andExpect(jsonPath("$.pendingCount").value(0));

        // Upgrade para PRO libera criação de Lacuna (Cloze)
        User lucas = userRepository.findById(student.userId()).orElseThrow();
        lucas.updatePlanType(PlanType.PRO, Instant.now());
        userRepository.saveAndFlush(lucas);

        mockMvc.perform(post("/api/v1/topics/" + topicId + "/error-notes")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + student.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "summary": "Prazo do MS é de {{120 dias}}.",
                                  "details": "Lei 12.016/2009.",
                                  "cardType": "CLOZE"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.cardType").value("CLOZE"))
                .andExpect(jsonPath("$.dueToday").value(true));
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
