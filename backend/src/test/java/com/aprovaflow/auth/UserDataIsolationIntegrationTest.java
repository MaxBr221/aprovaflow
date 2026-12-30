package com.aprovaflow.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.aprovaflow.user.UserRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@Tag("integration")
@Testcontainers
@AutoConfigureMockMvc
@Import(UserDataIsolationIntegrationTest.IsolationProbeConfig.class)
@SpringBootTest(properties = {
    "APROVAFLOW_DOTENV_IMPORT=optional:classpath:non-existent.properties",
    "JWT_SECRET=test-jwt-secret-with-at-least-32-bytes-length!"
})
class UserDataIsolationIntegrationTest {

    private static final String TEST_SECRET = "test-jwt-secret-with-at-least-32-bytes-length!";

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
    private IsolationProbeController probeController;

    @BeforeEach
    void cleanState() {
        userRepository.deleteAll();
        probeController.clear();
    }

    @Test
    void isolatesAuthenticatedProfilesAndIgnoresSpoofedUserIdParametersAndHeaders() throws Exception {
        Session studentA = registerAndLogin("Ana Concurseira", "ana@example.com", "SenhaAna!2026");
        Session studentB = registerAndLogin("Bruno Concurseiro", "bruno@example.com", "SenhaBruno!2026");

        mockMvc.perform(get("/api/v1/auth/me")
                        .queryParam("userId", studentB.userId().toString())
                        .header("X-User-Id", studentB.userId().toString())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentA.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(studentA.userId().toString()))
                .andExpect(jsonPath("$.email").value("ana@example.com"))
                .andExpect(content().string(not(containsString("bruno@example.com"))))
                .andExpect(content().string(not(containsString(studentB.userId().toString()))));

        // Token válido criptograficamente, porém apontando para usuário removido/inexistente → 401
        String deletedUserToken = signTokenWithSubject(UUID.randomUUID().toString());
        mockMvc.perform(get("/api/v1/auth/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + deletedUserToken))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(401));

        // Token com subject não-UUID → 401 (nunca 400/500)
        String nonUuidSubToken = signTokenWithSubject("invalid-subject");
        mockMvc.perform(get("/api/v1/auth/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + nonUuidSubToken))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(401));
    }

    @Test
    void returnsIdentical404AntiEnumerationWhenAccessingAnotherUsersResourceVsMissingResource() throws Exception {
        Session studentA = registerAndLogin("Ana", "ana@example.com", "SenhaAna!2026");
        Session studentB = registerAndLogin("Bruno", "bruno@example.com", "SenhaBruno!2026");

        // Bruno cria um recurso tentando forjar userId de Ana no body e na query; o backend grava sob Bruno (JWT)
        String createdJson = mockMvc.perform(post("/api/v1/_isolation-probe/items")
                        .queryParam("userId", studentA.userId().toString())
                        .header("X-User-Id", studentA.userId().toString())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentB.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "userId": "%s",
                                  "title": "Edital Secreto PF do Bruno"
                                }
                                """.formatted(studentA.userId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ownerUserId").value(studentB.userId().toString()))
                .andReturn()
                .getResponse()
                .getContentAsString();

        String brunoResourceId = objectMapper.readTree(createdJson).get("id").asText();

        // Bruno acessa seu próprio recurso → 200 OK
        mockMvc.perform(get("/api/v1/_isolation-probe/items/" + brunoResourceId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentB.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Edital Secreto PF do Bruno"));

        // Ana tenta acessar o recurso real de Bruno → 404 anti-enumeração (sem vazar título nem dono)
        String foreignBody = mockMvc.perform(get("/api/v1/_isolation-probe/items/" + brunoResourceId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentA.accessToken()))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.title").value("Recurso não encontrado"))
                .andExpect(jsonPath("$.detail").value("Item não encontrado."))
                .andExpect(content().string(not(containsString("Edital Secreto PF do Bruno"))))
                .andExpect(content().string(not(containsString(studentB.userId().toString()))))
                .andReturn()
                .getResponse()
                .getContentAsString();

        // Ana tenta acessar um UUID inexistente → mesmo status, título e detail (anti-enumeração)
        String missingBody = mockMvc.perform(get("/api/v1/_isolation-probe/items/" + UUID.randomUUID())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentA.accessToken()))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.title").value("Recurso não encontrado"))
                .andExpect(jsonPath("$.detail").value("Item não encontrado."))
                .andReturn()
                .getResponse()
                .getContentAsString();

        JsonNode foreignProblem = objectMapper.readTree(foreignBody);
        JsonNode missingProblem = objectMapper.readTree(missingBody);
        assertThat(foreignProblem.get("status")).isEqualTo(missingProblem.get("status"));
        assertThat(foreignProblem.get("title")).isEqualTo(missingProblem.get("title"));
        assertThat(foreignProblem.get("detail")).isEqualTo(missingProblem.get("detail"));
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

    private String signTokenWithSubject(String subject) {
        SecretKey key = new SecretKeySpec(TEST_SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
        NimbusJwtEncoder encoder = new NimbusJwtEncoder(new ImmutableSecret<>(key));
        Instant now = Instant.now();
        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer("aprovaflow-api")
                .subject(subject)
                .issuedAt(now)
                .expiresAt(now.plusSeconds(3600))
                .id(UUID.randomUUID().toString())
                .build();
        return encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    }

    private record Session(UUID userId, String accessToken) {}

    @TestConfiguration
    @Import(IsolationProbeController.class)
    static class IsolationProbeConfig {}

    @RestController
    @RequestMapping("/api/v1/_isolation-probe/items")
    static class IsolationProbeController {

        private final Map<UUID, OwnedItem> store = new ConcurrentHashMap<>();

        @PostMapping
        OwnedItem create(@CurrentUserId UUID currentUserId, @RequestBody CreateProbeRequest body) {
            OwnedItem item = new OwnedItem(UUID.randomUUID(), currentUserId, body.title());
            store.put(item.id(), item);
            return item;
        }

        @GetMapping("/{itemId}")
        OwnedItem getById(@CurrentUserId UUID currentUserId, @PathVariable UUID itemId) {
            Optional<OwnedItem> scoped = Optional.ofNullable(store.get(itemId))
                    .filter(item -> item.ownerUserId().equals(currentUserId));
            return UserOwnedResources.requireOwned(scoped, "Item não encontrado.");
        }

        void clear() {
            store.clear();
        }
    }

    record CreateProbeRequest(UUID userId, String title) {}

    record OwnedItem(UUID id, UUID ownerUserId, String title) {}
}
