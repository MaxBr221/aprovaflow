package com.aprovaflow.plan;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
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
import java.util.List;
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
class StudyPlanTemplateIntegrationTest {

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
    void provisionsCompleteStudyPlanSubjectsAndTopicsInOneClickForAllThreeTemplateTypes() throws Exception {
        Session studentA = registerAndLogin("Ana", "ana@example.com", "SenhaAna!2026");
        Session studentB = registerAndLogin("Bruno", "bruno@example.com", "SenhaBruno!2026");
        User ana = userRepository.findById(studentA.userId()).orElseThrow();
        ana.updatePlanType(PlanType.PRO, Instant.now());
        userRepository.saveAndFlush(ana);

        // 1. Primeiro template (case-insensitive "policial") nasce ativo com matérias e tópicos persistidos
        String policialBody = mockMvc.perform(post("/api/v1/plans/templates/policial")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentA.accessToken()))
                .andExpect(status().isCreated())
                .andExpect(header().string(HttpHeaders.LOCATION, containsString("/api/v1/plans/")))
                .andExpect(jsonPath("$.active").value(true))
                .andExpect(jsonPath("$.userId").doesNotExist())
                .andReturn()
                .getResponse()
                .getContentAsString();

        UUID policialId = UUID.fromString(objectMapper.readTree(policialBody).get("id").asText());

        List<Subject> policialSubjects = subjectRepository
                .findAllByPlanIdAndUserIdOrderByCycleOrderAscIdAsc(policialId, studentA.userId());
        assertThat(policialSubjects).hasSize(6);
        assertThat(policialSubjects.getFirst().getCycleOrder()).isZero();

        List<Topic> firstSubjectTopics = topicRepository
                .findAllBySubjectIdAndUserIdOrderBySortOrderAscIdAsc(
                        policialSubjects.getFirst().getId(),
                        studentA.userId());
        assertThat(firstSubjectTopics).hasSizeGreaterThanOrEqualTo(3);
        assertThat(firstSubjectTopics.getFirst().getSortOrder()).isZero();

        // 2. TRIBUNAIS e ADMINISTRATIVO para a mesma estudante nascem inativos (já há edital ativo)
        mockMvc.perform(post("/api/v1/plans/templates/TRIBUNAIS")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentA.accessToken()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.active").value(false));

        mockMvc.perform(post("/api/v1/plans/templates/ADMINISTRATIVO")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentA.accessToken()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.active").value(false));

        for (String extraTemplate : List.of("INSS", "BANCOS", "FISCAL", "OAB", "ENEM")) {
            mockMvc.perform(post("/api/v1/plans/templates/" + extraTemplate)
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentA.accessToken()))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.active").value(false));
        }

        assertThat(studyPlanRepository.findAllByUserIdOrderByActiveDescCreatedAtDescIdDesc(studentA.userId()))
                .hasSize(8);

        // 3. Isolamento: Bruno não enxerga nada de Ana
        mockMvc.perform(get("/api/v1/plans/" + policialId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentB.accessToken()))
                .andExpect(status().isNotFound());
    }

    @Test
    void returns401UnauthenticatedAnd400ProblemDetailForInvalidTemplateType() throws Exception {
        mockMvc.perform(post("/api/v1/plans/templates/POLICIAL"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        Session student = registerAndLogin("Ana", "ana@example.com", "SenhaAna!2026");

        mockMvc.perform(post("/api/v1/plans/templates/DIPLOMATA")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + student.accessToken()))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.timestamp").isNotEmpty());

        assertThat(studyPlanRepository.count()).isZero();
        assertThat(subjectRepository.count()).isZero();
        assertThat(topicRepository.count()).isZero();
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
