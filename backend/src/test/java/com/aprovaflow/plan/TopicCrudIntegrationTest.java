package com.aprovaflow.plan;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.aprovaflow.user.UserRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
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
class TopicCrudIntegrationTest {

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
    void executesFullTopicCrudBulkImportToggleCompletionAndCompaction() throws Exception {
        Session student = registerAndLogin("Ana", "ana@example.com", "SenhaAna!2026");
        UUID planId = createPlan(student.accessToken(), "Polícia Federal");
        UUID subjectId = createSubject(student.accessToken(), planId, "Direito Penal", "#DC2626", 3);

        // 1. POST individual cria tópico no índice 0 com URL normalizada
        String createdBody = mockMvc.perform(post("/api/v1/subjects/" + subjectId + "/topics")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + student.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "  Aplicação da Lei Penal  ",
                                  "externalQuestionsUrl": "  https://www.tecconcursos.com.br/s/Q12345  "
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(header().string(
                        HttpHeaders.LOCATION,
                        containsString("/api/v1/subjects/" + subjectId + "/topics/")))
                .andExpect(jsonPath("$.subjectId").value(subjectId.toString()))
                .andExpect(jsonPath("$.name").value("Aplicação da Lei Penal"))
                .andExpect(jsonPath("$.externalQuestionsUrl").value("https://www.tecconcursos.com.br/s/Q12345"))
                .andExpect(jsonPath("$.completed").value(false))
                .andExpect(jsonPath("$.sortOrder").value(0))
                .andExpect(jsonPath("$.userId").doesNotExist())
                .andReturn()
                .getResponse()
                .getContentAsString();

        UUID topic0Id = UUID.fromString(objectMapper.readTree(createdBody).get("id").asText());

        // 2. POST /bulk quebra texto colado por linha ignorando linhas em branco e anexa sortOrder 1, 2, 3
        String bulkBody = mockMvc.perform(post("/api/v1/subjects/" + subjectId + "/topics/bulk")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + student.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "rawText": "\\n  Teoria do Crime  \\r\\n\\nExcludentes de Ilicitude\\n   \\nCrimes contra a Administração Pública\\n"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[0].name").value("Teoria do Crime"))
                .andExpect(jsonPath("$[0].sortOrder").value(1))
                .andExpect(jsonPath("$[0].externalQuestionsUrl").value(nullValue()))
                .andExpect(jsonPath("$[1].name").value("Excludentes de Ilicitude"))
                .andExpect(jsonPath("$[1].sortOrder").value(2))
                .andExpect(jsonPath("$[2].name").value("Crimes contra a Administração Pública"))
                .andExpect(jsonPath("$[2].sortOrder").value(3))
                .andExpect(jsonPath("$[0].userId").doesNotExist())
                .andReturn()
                .getResponse()
                .getContentAsString();

        JsonNode bulkNodes = objectMapper.readTree(bulkBody);
        UUID topic1Id = UUID.fromString(bulkNodes.get(0).get("id").asText());
        UUID topic2Id = UUID.fromString(bulkNodes.get(1).get("id").asText());
        UUID topic3Id = UUID.fromString(bulkNodes.get(2).get("id").asText());

        // 3. GET lista em ordem sequencial e GET /{topicId} retorna detalhe individual
        mockMvc.perform(get("/api/v1/subjects/" + subjectId + "/topics")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + student.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(4))
                .andExpect(jsonPath("$[0].id").value(topic0Id.toString()))
                .andExpect(jsonPath("$[1].id").value(topic1Id.toString()))
                .andExpect(jsonPath("$[2].id").value(topic2Id.toString()))
                .andExpect(jsonPath("$[3].id").value(topic3Id.toString()));

        mockMvc.perform(get("/api/v1/subjects/" + subjectId + "/topics/" + topic1Id)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + student.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(topic1Id.toString()))
                .andExpect(jsonPath("$.name").value("Teoria do Crime"));

        // 4. PATCH /{topicId}/toggle-complete alterna conclusão sem body
        mockMvc.perform(patch("/api/v1/subjects/" + subjectId + "/topics/" + topic1Id + "/toggle-complete")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + student.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.completed").value(true))
                .andExpect(jsonPath("$.sortOrder").value(1));

        // 5. PUT /{topicId} atualiza nome e link do QC/Tec preservando completed e sortOrder
        mockMvc.perform(put("/api/v1/subjects/" + subjectId + "/topics/" + topic1Id)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + student.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Teoria Geral do Crime",
                                  "externalQuestionsUrl": "https://www.qconcursos.com/questoes-de-concursos/questoes/123"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Teoria Geral do Crime"))
                .andExpect(jsonPath("$.externalQuestionsUrl")
                        .value("https://www.qconcursos.com/questoes-de-concursos/questoes/123"))
                .andExpect(jsonPath("$.completed").value(true))
                .andExpect(jsonPath("$.sortOrder").value(1));

        // 6. DELETE /{topicId} remove tópico do meio e compacta sortOrder 0..2
        mockMvc.perform(delete("/api/v1/subjects/" + subjectId + "/topics/" + topic1Id)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + student.accessToken()))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/v1/subjects/" + subjectId + "/topics")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + student.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[0].id").value(topic0Id.toString()))
                .andExpect(jsonPath("$[0].sortOrder").value(0))
                .andExpect(jsonPath("$[1].id").value(topic2Id.toString()))
                .andExpect(jsonPath("$[1].sortOrder").value(1))
                .andExpect(jsonPath("$[2].id").value(topic3Id.toString()))
                .andExpect(jsonPath("$[2].sortOrder").value(2));

        // 7. Próximo POST entra no índice 3 sem lacunas
        mockMvc.perform(post("/api/v1/subjects/" + subjectId + "/topics")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + student.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Concurso de Pessoas"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.sortOrder").value(3));
    }

    @Test
    void enforcesAuthValidationAtomicBulkFailureAnd404Isolation() throws Exception {
        // 1. Sem JWT -> 401 ProblemDetail
        mockMvc.perform(get("/api/v1/subjects/" + UUID.randomUUID() + "/topics"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        Session studentA = registerAndLogin("Ana", "ana@example.com", "SenhaAna!2026");
        Session studentB = registerAndLogin("Bruno", "bruno@example.com", "SenhaBruno!2026");

        UUID planA = createPlan(studentA.accessToken(), "Edital A");
        UUID subjectA1 = createSubject(studentA.accessToken(), planA, "Penal", "#DC2626", 3);
        UUID subjectA2 = createSubject(studentA.accessToken(), planA, "Constitucional", "#7C3AED", 3);

        UUID topicA1 = createTopic(studentA.accessToken(), subjectA1, "Inquérito");

        // 2. Bean Validation (400) e regra de domínio (422 para URL perigosa e bulk atômico com linha > 300)
        mockMvc.perform(post("/api/v1/subjects/" + subjectA1 + "/topics")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentA.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "   "
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.errors.name").isNotEmpty());

        mockMvc.perform(post("/api/v1/subjects/" + subjectA1 + "/topics")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentA.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Link XSS",
                                  "externalQuestionsUrl": "javascript:alert(1)"
                                }
                                """))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        String overLimitLine = "X".repeat(Topic.MAX_NAME_LENGTH + 1);
        mockMvc.perform(post("/api/v1/subjects/" + subjectA1 + "/topics/bulk")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentA.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "rawText": "Linha válida\\n%s"
                                }
                                """.formatted(overLimitLine)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        assertThat(topicRepository.count()).isEqualTo(1L);

        // 3. Cross-subject da mesma estudante -> 404
        mockMvc.perform(get("/api/v1/subjects/" + subjectA2 + "/topics/" + topicA1)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentA.accessToken()))
                .andExpect(status().isNotFound());

        mockMvc.perform(patch("/api/v1/subjects/" + subjectA2 + "/topics/" + topicA1 + "/toggle-complete")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentA.accessToken()))
                .andExpect(status().isNotFound());

        mockMvc.perform(delete("/api/v1/subjects/" + subjectA2 + "/topics/" + topicA1)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentA.accessToken()))
                .andExpect(status().isNotFound());

        // 4. Isolamento 404 anti-enumeração entre estudantes
        mockMvc.perform(get("/api/v1/subjects/" + subjectA1 + "/topics")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentB.accessToken()))
                .andExpect(status().isNotFound());

        mockMvc.perform(post("/api/v1/subjects/" + subjectA1 + "/topics/bulk")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentB.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "rawText": "Invasão"
                                }
                                """))
                .andExpect(status().isNotFound());

        mockMvc.perform(put("/api/v1/subjects/" + subjectA1 + "/topics/" + topicA1)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentB.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Alteração indevida"
                                }
                                """))
                .andExpect(status().isNotFound());

        mockMvc.perform(delete("/api/v1/subjects/" + subjectA1 + "/topics/" + topicA1)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentB.accessToken()))
                .andExpect(status().isNotFound());

        assertThat(topicRepository.findById(topicA1)).isPresent();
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
