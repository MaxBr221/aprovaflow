package com.aprovaflow.admin;

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.aprovaflow.support.SupportTicketRepository;
import com.aprovaflow.user.UserRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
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
    "JWT_SECRET=test-jwt-secret-with-at-least-32-bytes-length!",
    "ADMIN_EMAILS=admin@aprovaflow.com.br, aprovaflow.br@gmail.com"
})
class AdminIntegrationTest {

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
    private SupportTicketRepository supportTicketRepository;

    @Autowired
    private UserRepository userRepository;

    @BeforeEach
    void cleanDatabase() {
        supportTicketRepository.deleteAll();
        userRepository.deleteAll();
    }

    @Test
    void enforcesAdminAllowlistRepliesToTicketsAndGrantsCourtesyProEndToEnd() throws Exception {
        // 1. Sem autenticação -> 401
        mockMvc.perform(get("/api/v1/admin/overview"))
                .andExpect(status().isUnauthorized());

        JsonNode studentLogin = registerAndLogin("Ana Estudante", "ana@example.com", "SenhaAna!2026");
        String studentToken = studentLogin.get("accessToken").asText();
        String studentId = studentLogin.get("user").get("id").asText();

        JsonNode adminLogin =
                registerAndLogin("Max Admin", "aprovaflow.br@gmail.com", "SenhaMax!2026");
        String adminToken = adminLogin.get("accessToken").asText();

        // 2. /auth/me expõe isAdmin apenas para o e-mail listado em ADMIN_EMAILS
        mockMvc.perform(get("/api/v1/auth/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isAdmin").value(false))
                .andExpect(jsonPath("$.planType").value("FREE"));

        mockMvc.perform(get("/api/v1/auth/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isAdmin").value(true));

        // 3. Estudante comum recebe 403 ProblemDetail ao tentar acessar /api/v1/admin/**
        mockMvc.perform(get("/api/v1/admin/overview")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentToken))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        // 4. Estudante abre chamado no /ajuda e Admin responde pelo /admin
        String createdTicketJson = mockMvc.perform(post("/api/v1/support/tickets")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "category": "QUESTION",
                                  "subject": "Como ativo a extensão?",
                                  "message": "Quero capturar erros do Tec Concursos.",
                                  "pageUrl": "/ajuda"
                                }
                                """))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        String ticketId = objectMapper.readTree(createdTicketJson).get("id").asText();

        mockMvc.perform(post("/api/v1/admin/tickets/" + ticketId + "/reply")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "reply": "Basta clicar no ícone da extensão e escolher Capturar Erro!",
                                  "status": "RESOLVED"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RESOLVED"))
                .andExpect(jsonPath("$.adminReply")
                        .value("Basta clicar no ícone da extensão e escolher Capturar Erro!"))
                .andExpect(jsonPath("$.repliedAt", notNullValue()));

        // Estudante enxerga a resposta da equipe em GET /api/v1/support/tickets/me
        mockMvc.perform(get("/api/v1/support/tickets/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].status").value("RESOLVED"))
                .andExpect(jsonPath("$[0].adminReply")
                        .value("Basta clicar no ícone da extensão e escolher Capturar Erro!"));

        // 5. Admin concede +30 dias de Pro de cortesia para Ana -> desbloqueia entitlements Pro
        mockMvc.perform(post("/api/v1/admin/users/" + studentId + "/courtesy-pro")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "action": "DAYS_30" }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.planType").value("PRO"))
                .andExpect(jsonPath("$.proCourtesyExpiresAt", notNullValue()));

        mockMvc.perform(get("/api/v1/users/me/entitlements")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.planType").value("PRO"))
                .andExpect(jsonPath("$.maxPlans", nullValue()));

        mockMvc.perform(get("/api/v1/admin/overview")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalUsers").value(2))
                .andExpect(jsonPath("$.courtesyProUsers").value(1))
                .andExpect(jsonPath("$.resolvedTickets").value(1));

        // 6. Admin revoga cortesia de volta para Free
        mockMvc.perform(post("/api/v1/admin/users/" + studentId + "/courtesy-pro")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "action": "REVOKE_TO_FREE" }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.planType").value("FREE"))
                .andExpect(jsonPath("$.proCourtesyExpiresAt", nullValue()));
    }

    private JsonNode registerAndLogin(String name, String email, String password) throws Exception {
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

        return objectMapper.readTree(loginBody);
    }
}
