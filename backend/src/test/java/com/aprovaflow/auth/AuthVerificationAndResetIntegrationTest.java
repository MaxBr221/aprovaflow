package com.aprovaflow.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.aprovaflow.user.User;
import com.aprovaflow.user.UserRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.dao.DataIntegrityViolationException;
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
@Import(AuthVerificationAndResetIntegrationTest.CapturingMailConfig.class)
@SpringBootTest(properties = {
    "APROVAFLOW_DOTENV_IMPORT=optional:classpath:non-existent.properties",
    "JWT_SECRET=test-jwt-secret-with-at-least-32-bytes-length!"
})
class AuthVerificationAndResetIntegrationTest {

    private static final String STALE_INVALID_BEARER = "Bearer stale.invalid.token";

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
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private AuthLoginService authLoginService;

    @Autowired
    private CapturingEmailSender capturingEmailSender;

    @BeforeEach
    void resetState() {
        userRepository.deleteAll();
        capturingEmailSender.clear();
    }

    @Test
    void registersLocalUserSendsVerificationLinkAndConsumesSingleUseToken() throws Exception {
        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Maria Silva",
                                  "email": "maria@example.com",
                                  "password": "SenhaForte!2026"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.emailVerified").value(false));

        assertThat(capturingEmailSender.verificationLinks).hasSize(1);
        String verificationUrl = capturingEmailSender.verificationLinks.getFirst();
        assertThat(verificationUrl).startsWith("http://localhost:5173/verify-email?token=");
        String rawToken = extractToken(verificationUrl);

        String loginJson = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "email": "maria@example.com",
                                  "password": "SenhaForte!2026"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user.emailVerified").value(false))
                .andReturn()
                .getResponse()
                .getContentAsString();
        String jwt = objectMapper.readTree(loginJson).get("accessToken").asText();

        mockMvc.perform(get("/api/v1/auth/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.emailVerified").value(false));

        // Rota pública ignora token Bearer expirado/inválido esquecido no cliente e trata token vazio com 422
        mockMvc.perform(post("/api/v1/auth/verify-email")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"   \"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value("Link de verificação inválido ou expirado."));

        mockMvc.perform(post("/api/v1/auth/verify-email")
                        .header(HttpHeaders.AUTHORIZATION, STALE_INVALID_BEARER)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"" + rawToken + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.emailVerified").value(true));

        mockMvc.perform(get("/api/v1/auth/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.emailVerified").value(true));

        // Token de uso único não pode ser reutilizado
        mockMvc.perform(post("/api/v1/auth/verify-email")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"" + rawToken + "\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value("Link de verificação inválido ou expirado."));
    }

    @Test
    void resendsVerificationForAuthenticatedOrPublicRequestsAndInvalidatesPreviousToken()
            throws Exception {
        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Carlos Pereira",
                                  "email": "carlos@example.com",
                                  "password": "SenhaForte!2026"
                                }
                                """))
                .andExpect(status().isCreated());
        String firstToken = extractToken(capturingEmailSender.verificationLinks.getFirst());

        String loginJson = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "email": "carlos@example.com",
                                  "password": "SenhaForte!2026"
                                }
                                """))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        String jwt = objectMapper.readTree(loginJson).get("accessToken").asText();

        String authResendBody = mockMvc.perform(post("/api/v1/auth/resend-verification")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        String genericMessage = objectMapper.readTree(authResendBody).get("message").asText();

        assertThat(capturingEmailSender.verificationLinks).hasSize(2);
        String secondToken = extractToken(capturingEmailSender.verificationLinks.get(1));

        // Token anterior foi revogado ao emitir o novo
        mockMvc.perform(post("/api/v1/auth/verify-email")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"" + firstToken + "\"}"))
                .andExpect(status().isUnprocessableEntity());

        // Anti-enumeração: e-mail desconhecido retorna a mesma mensagem sem enviar e-mail
        String unknownBody = mockMvc.perform(post("/api/v1/auth/resend-verification")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"naoexiste@example.com\"}"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertThat(objectMapper.readTree(unknownBody).get("message").asText())
                .isEqualTo(genericMessage);
        assertThat(capturingEmailSender.verificationLinks).hasSize(2);

        // Sem sessão e sem e-mail é rejeitado antes de prosseguir
        mockMvc.perform(post("/api/v1/auth/resend-verification")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        // Bearer inválido em /resend-verification recebe 401 (não ignorado no resolver)
        mockMvc.perform(post("/api/v1/auth/resend-verification")
                        .header(HttpHeaders.AUTHORIZATION, STALE_INVALID_BEARER)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"carlos@example.com\"}"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/v1/auth/verify-email")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"" + secondToken + "\"}"))
                .andExpect(status().isOk());

        // Após verificar, reenvio é no-op silencioso
        mockMvc.perform(post("/api/v1/auth/resend-verification")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt))
                .andExpect(status().isOk());
        assertThat(capturingEmailSender.verificationLinks).hasSize(2);
    }

    @Test
    void supportsForgotAndResetPasswordWithoutEnumeratingGoogleOrUnknownAccounts() throws Exception {
        User googleUser = User.createGoogle(
                "Ana Google", "ana@example.com", Instant.parse("2026-12-30T10:00:00Z"));
        userRepository.saveAndFlush(googleUser);
        assertThat(userRepository.findById(googleUser.getId()).orElseThrow().isEmailVerified())
                .isTrue();

        String googleJwt = authLoginService.issueLoginResponse(googleUser).accessToken();
        mockMvc.perform(get("/api/v1/auth/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + googleJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.emailVerified").value(true));

        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Maria Local",
                                  "email": "maria@example.com",
                                  "password": "SenhaAntiga!2026"
                                }
                                """))
                .andExpect(status().isCreated());

        String unknownResp = mockMvc.perform(post("/api/v1/auth/forgot-password")
                        .header(HttpHeaders.AUTHORIZATION, STALE_INVALID_BEARER)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"missing@example.com\"}"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        String expectedMessage = objectMapper.readTree(unknownResp).get("message").asText();

        String googleResp = mockMvc.perform(post("/api/v1/auth/forgot-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"ana@example.com\"}"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertThat(objectMapper.readTree(googleResp).get("message").asText())
                .isEqualTo(expectedMessage);
        assertThat(capturingEmailSender.resetLinks).isEmpty();

        mockMvc.perform(post("/api/v1/auth/forgot-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"MARIA@example.com\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value(expectedMessage));

        assertThat(capturingEmailSender.resetLinks).hasSize(1);
        String resetUrl = capturingEmailSender.resetLinks.getFirst();
        assertThat(resetUrl).startsWith("http://localhost:5173/reset-password?token=");
        String resetToken = extractToken(resetUrl);

        // Senha fraca retorna 422 e mantém o token utilizável
        mockMvc.perform(post("/api/v1/auth/reset-password")
                        .header(HttpHeaders.AUTHORIZATION, STALE_INVALID_BEARER)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "token": "%s",
                                  "newPassword": "curta"
                                }
                                """.formatted(resetToken)))
                .andExpect(status().isUnprocessableEntity());

        mockMvc.perform(post("/api/v1/auth/reset-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "token": "%s",
                                  "newPassword": "SenhaNova!2026"
                                }
                                """.formatted(resetToken)))
                .andExpect(status().isOk());

        // Login antigo falha, login novo funciona e token não pode ser reutilizado
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "email": "maria@example.com",
                                  "password": "SenhaAntiga!2026"
                                }
                                """))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "email": "maria@example.com",
                                  "password": "SenhaNova!2026"
                                }
                                """))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/auth/reset-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "token": "%s",
                                  "newPassword": "OutraSenha!2026"
                                }
                                """.formatted(resetToken)))
                .andExpect(status().isUnprocessableEntity());
    }

    @Test
    void enforcesV6SchemaConstraintsAndCascadesOnUserDelete() {
        User user = User.createLocal(
                "Schema Test",
                "schema@example.com",
                "$2a$10$N9qo8uLOickgx2ZMRZoMyeIjZAgcfl7p92ldGxad68LJZdL17lhWy",
                Instant.now());
        userRepository.saveAndFlush(user);

        String duplicateHash = "a".repeat(64);
        Instant now = Instant.now();
        jdbcTemplate.update(
                """
                INSERT INTO auth_action_tokens (id, user_id, action_type, token_hash, expires_at, created_at)
                VALUES (?, ?, ?, ?, ?, ?)
                """,
                UUID.randomUUID(),
                user.getId(),
                "EMAIL_VERIFICATION",
                duplicateHash,
                Timestamp.from(now.plusSeconds(3600)),
                Timestamp.from(now));

        // UNIQUE(token_hash)
        assertThatThrownBy(() -> jdbcTemplate.update(
                """
                INSERT INTO auth_action_tokens (id, user_id, action_type, token_hash, expires_at, created_at)
                VALUES (?, ?, ?, ?, ?, ?)
                """,
                UUID.randomUUID(),
                user.getId(),
                "PASSWORD_RESET",
                duplicateHash,
                Timestamp.from(now.plusSeconds(3600)),
                Timestamp.from(now)))
                .isInstanceOf(DataIntegrityViolationException.class);

        // CHECK action_type
        assertThatThrownBy(() -> jdbcTemplate.update(
                """
                INSERT INTO auth_action_tokens (id, user_id, action_type, token_hash, expires_at, created_at)
                VALUES (?, ?, ?, ?, ?, ?)
                """,
                UUID.randomUUID(),
                user.getId(),
                "INVALID_TYPE",
                "b".repeat(64),
                Timestamp.from(now.plusSeconds(3600)),
                Timestamp.from(now)))
                .isInstanceOf(DataIntegrityViolationException.class);

        // CHECK expires_at > created_at
        assertThatThrownBy(() -> jdbcTemplate.update(
                """
                INSERT INTO auth_action_tokens (id, user_id, action_type, token_hash, expires_at, created_at)
                VALUES (?, ?, ?, ?, ?, ?)
                """,
                UUID.randomUUID(),
                user.getId(),
                "PASSWORD_RESET",
                "c".repeat(64),
                Timestamp.from(now),
                Timestamp.from(now)))
                .isInstanceOf(DataIntegrityViolationException.class);

        // ON DELETE CASCADE
        userRepository.deleteById(user.getId());
        userRepository.flush();
        Integer remaining = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM auth_action_tokens WHERE user_id = ?",
                Integer.class,
                user.getId());
        assertThat(remaining).isZero();
    }

    private static String extractToken(String url) {
        int index = url.indexOf("token=");
        return URLDecoder.decode(url.substring(index + "token=".length()), StandardCharsets.UTF_8);
    }

    @TestConfiguration
    static class CapturingMailConfig {
        @Bean
        @Primary
        CapturingEmailSender capturingEmailSender() {
            return new CapturingEmailSender();
        }
    }

    static final class CapturingEmailSender implements AuthEmailSender {
        private final List<String> verificationLinks = new CopyOnWriteArrayList<>();
        private final List<String> resetLinks = new CopyOnWriteArrayList<>();

        @Override
        public void sendVerificationEmail(AuthEmailMessage message) {
            verificationLinks.add(message.actionUrl());
        }

        @Override
        public void sendPasswordResetEmail(AuthEmailMessage message) {
            resetLinks.add(message.actionUrl());
        }

        void clear() {
            verificationLinks.clear();
            resetLinks.clear();
        }
    }
}
