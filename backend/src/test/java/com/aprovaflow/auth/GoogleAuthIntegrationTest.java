package com.aprovaflow.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.aprovaflow.user.AuthProvider;
import com.aprovaflow.user.User;
import com.aprovaflow.user.UserRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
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
    "GOOGLE_CLIENT_ID=test-google-client-id.apps.googleusercontent.com"
})
class GoogleAuthIntegrationTest {

    private static final String GOOGLE_CLIENT_ID = "test-google-client-id.apps.googleusercontent.com";

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine")
            .withDatabaseName("aprovaflow_test")
            .withUsername("aprovaflow")
            .withPassword("aprovaflow");

    private static RSAKey googleRsaKey;
    private static HttpServer jwksServer;

    @BeforeAll
    static void startLocalJwksServer() throws Exception {
        googleRsaKey = new RSAKeyGenerator(2048).keyID("google-test-kid").generate();
        byte[] jwksJson = new JWKSet(googleRsaKey.toPublicJWK())
                .toString()
                .getBytes(StandardCharsets.UTF_8);

        jwksServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        jwksServer.createContext("/oauth2/v3/certs", exchange -> {
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, jwksJson.length);
            exchange.getResponseBody().write(jwksJson);
            exchange.close();
        });
        jwksServer.start();
    }

    @AfterAll
    static void stopLocalJwksServer() {
        if (jwksServer != null) {
            jwksServer.stop(0);
        }
    }

    @DynamicPropertySource
    static void configureProperties(DynamicPropertyRegistry registry) {
        registry.add("DB_URL", POSTGRES::getJdbcUrl);
        registry.add("DB_USERNAME", POSTGRES::getUsername);
        registry.add("DB_PASSWORD", POSTGRES::getPassword);
        registry.add("GOOGLE_JWK_SET_URI",
                () -> "http://127.0.0.1:" + jwksServer.getAddress().getPort() + "/oauth2/v3/certs");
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
    void createsGoogleAccountAutomaticallyIssuesAppJwtAndReusesAccountOnSecondLogin() throws Exception {
        String idToken = signGoogleIdToken(
                "https://accounts.google.com",
                GOOGLE_CLIENT_ID,
                Instant.now().plusSeconds(3600),
                "google-user-1",
                "Google.User@Example.com",
                true,
                "Carla Concurseira");

        String responseBody = mockMvc.perform(post("/api/v1/auth/google")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "idToken": "%s"
                                }
                                """.formatted(idToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.expiresIn").value(3600))
                .andExpect(jsonPath("$.user.email").value("google.user@example.com"))
                .andExpect(jsonPath("$.user.name").value("Carla Concurseira"))
                .andExpect(jsonPath("$.user.authProvider").value("GOOGLE"))
                .andExpect(jsonPath("$.user.planType").value("FREE"))
                .andExpect(jsonPath("$.user.passwordHash").doesNotExist())
                .andReturn()
                .getResponse()
                .getContentAsString();

        JsonNode firstLogin = objectMapper.readTree(responseBody);
        String accessToken = firstLogin.get("accessToken").asText();
        String userId = firstLogin.get("user").get("id").asText();

        User persisted = userRepository.findByEmailIgnoreCase("google.user@example.com").orElseThrow();
        assertThat(persisted.getAuthProvider()).isEqualTo(AuthProvider.GOOGLE);
        assertThat(persisted.getPasswordHash()).isNull();

        mockMvc.perform(get("/api/v1/auth/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(userId))
                .andExpect(jsonPath("$.email").value("google.user@example.com"))
                .andExpect(jsonPath("$.authProvider").value("GOOGLE"));

        // Segundo login reutiliza a mesma conta sem duplicar
        mockMvc.perform(post("/api/v1/auth/google")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "idToken": "%s"
                                }
                                """.formatted(idToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user.id").value(userId));

        assertThat(userRepository.count()).isEqualTo(1);
    }

    @Test
    void returns400OnBlankToken401OnInvalidTokenAnd409WhenLocalAccountAlreadyExists() throws Exception {
        mockMvc.perform(post("/api/v1/auth/google")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "idToken": "   "
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(400));

        String wrongAudToken = signGoogleIdToken(
                "https://accounts.google.com",
                "wrong-client-id.apps.googleusercontent.com",
                Instant.now().plusSeconds(3600),
                "google-user-2",
                "wrongaud@example.com",
                true,
                "Wrong Aud");

        mockMvc.perform(post("/api/v1/auth/google")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "idToken": "%s"
                                }
                                """.formatted(wrongAudToken)))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(401));

        userRepository.saveAndFlush(User.createLocal(
                "Local User",
                "local@example.com",
                "$2a$10$N9qo8uLOickgx2ZMRZoMyeIjZAgcfl7p92ldGxad68LJZdL17lhWy",
                Instant.now()));

        String collidingGoogleToken = signGoogleIdToken(
                "https://accounts.google.com",
                GOOGLE_CLIENT_ID,
                Instant.now().plusSeconds(3600),
                "google-user-3",
                "LOCAL@example.com",
                true,
                "Local Via Google");

        mockMvc.perform(post("/api/v1/auth/google")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "idToken": "%s"
                                }
                                """.formatted(collidingGoogleToken)))
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(409));
    }

    private String signGoogleIdToken(
            String issuer,
            String audience,
            Instant expiresAt,
            String subject,
            String email,
            boolean emailVerified,
            String name) throws Exception {
        JWTClaimsSet claims = new JWTClaimsSet.Builder()
                .issuer(issuer)
                .audience(List.of(audience))
                .subject(subject)
                .issueTime(Date.from(Instant.now()))
                .expirationTime(Date.from(expiresAt))
                .claim("email", email)
                .claim("email_verified", emailVerified)
                .claim("name", name)
                .build();

        SignedJWT jwt = new SignedJWT(
                new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(googleRsaKey.getKeyID()).build(),
                claims);
        jwt.sign(new RSASSASigner(googleRsaKey));
        return jwt.serialize();
    }
}
