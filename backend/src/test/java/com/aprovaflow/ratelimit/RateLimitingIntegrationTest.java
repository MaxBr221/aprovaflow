package com.aprovaflow.ratelimit;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.aprovaflow.auth.AuthLoginService;
import com.aprovaflow.auth.LoginRequest;
import com.aprovaflow.user.User;
import com.aprovaflow.user.UserRepository;
import java.time.Instant;
import java.util.Map;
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
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@Tag("integration")
@Testcontainers
@AutoConfigureMockMvc
@Import(RateLimitingIntegrationTest.AiProbeController.class)
@SpringBootTest(properties = {
    "APROVAFLOW_DOTENV_IMPORT=optional:classpath:non-existent.properties",
    "JWT_SECRET=test-jwt-secret-with-at-least-32-bytes-length!",
    "CORS_ALLOWED_ORIGINS=http://localhost:5173",
    "aprovaflow.security.rate-limit.enabled=true",
    "aprovaflow.security.rate-limit.trust-proxy-headers=false",
    "aprovaflow.security.rate-limit.max-buckets=100",
    "aprovaflow.security.rate-limit.auth-login.capacity=2",
    "aprovaflow.security.rate-limit.auth-login.refill-period=60s",
    "aprovaflow.security.rate-limit.auth-sensitive-write.capacity=2",
    "aprovaflow.security.rate-limit.auth-sensitive-write.refill-period=60s",
    "aprovaflow.security.rate-limit.billing-webhook.capacity=2",
    "aprovaflow.security.rate-limit.billing-webhook.refill-period=60s",
    "aprovaflow.security.rate-limit.billing-checkout.capacity=2",
    "aprovaflow.security.rate-limit.billing-checkout.refill-period=60s",
    "aprovaflow.security.rate-limit.ai.capacity=2",
    "aprovaflow.security.rate-limit.ai.refill-period=60s"
})
class RateLimitingIntegrationTest {

    private static final String LOCAL_ORIGIN = "http://localhost:5173";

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
    private UserRepository userRepository;

    @Autowired
    private AuthLoginService authLoginService;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @BeforeEach
    void cleanDatabase() {
        userRepository.deleteAll();
    }

    @Test
    void exposesRetryAfterInCorsAndReturns429Rfc9457OnAuthSensitivePublicEndpoints() throws Exception {
        mockMvc.perform(options("/api/v1/auth/login")
                        .header(HttpHeaders.ORIGIN, LOCAL_ORIGIN)
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "POST"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_EXPOSE_HEADERS, containsString("Retry-After")));

        // Grupo auth-login (capacidade 2 por IP compartilhada entre /login, /verify-email, /reset-password e /google)
        mockMvc.perform(post("/api/v1/auth/login")
                        .header(HttpHeaders.ORIGIN, LOCAL_ORIGIN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"missing@example.com\",\"password\":\"SenhaErrada123\"}"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/v1/auth/verify-email")
                        .header(HttpHeaders.ORIGIN, LOCAL_ORIGIN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"invalido\"}"))
                .andExpect(status().isUnprocessableEntity());

        // 3a chamada no grupo (/login e /reset-password) é bloqueada com 429 mesmo com X-Forwarded-For forjado
        mockMvc.perform(post("/api/v1/auth/login")
                        .header(HttpHeaders.ORIGIN, LOCAL_ORIGIN)
                        .header("X-Forwarded-For", "203.0.113.99")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"missing@example.com\",\"password\":\"SenhaErrada123\"}"))
                .andExpect(status().isTooManyRequests())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(header().exists(HttpHeaders.RETRY_AFTER))
                .andExpect(header().string("X-RateLimit-Remaining", "0"))
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, LOCAL_ORIGIN))
                .andExpect(jsonPath("$.status").value(429))
                .andExpect(jsonPath("$.title").value("Muitas requisições"))
                .andExpect(jsonPath("$.detail").isNotEmpty())
                .andExpect(jsonPath("$.instance").value("/api/v1/auth/login"))
                .andExpect(jsonPath("$.timestamp").isNotEmpty());

        mockMvc.perform(post("/api/v1/auth/reset-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"abc\",\"newPassword\":\"SenhaForte!2026\"}"))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists(HttpHeaders.RETRY_AFTER));

        mockMvc.perform(post("/api/v1/auth/google")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"idToken\":\"token\"}"))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists(HttpHeaders.RETRY_AFTER));

        // Grupo auth-sensitive-write (capacidade 2 por IP compartilhada entre /register, /forgot-password e /resend-verification público)
        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Estudante 0",
                                  "email": "estudante0@example.com",
                                  "password": "SenhaForte!2026"
                                }
                                """))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/v1/auth/forgot-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"naoexiste@example.com\"}"))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/auth/resend-verification")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"estudante0@example.com\"}"))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists(HttpHeaders.RETRY_AFTER));
    }

    @Test
    void rateLimitsStripeWebhookByIpWithoutBreakingNonSensitiveRoutes() throws Exception {
        for (int i = 0; i < 2; i++) {
            mockMvc.perform(post("/api/v1/billing/webhooks/stripe")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{}"))
                    .andExpect(status().is(not(429)));
        }

        mockMvc.perform(post("/api/v1/billing/webhooks/stripe")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isTooManyRequests())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(header().exists(HttpHeaders.RETRY_AFTER))
                .andExpect(jsonPath("$.instance").value("/api/v1/billing/webhooks/stripe"));

        // Rotas não sensíveis continuam respondendo normalmente
        for (int i = 0; i < 4; i++) {
            mockMvc.perform(get("/actuator/health")).andExpect(status().isOk());
        }
    }

    @Test
    void isolatesAiAndCheckoutLimitsPerAuthenticatedUserId() throws Exception {
        String hash = passwordEncoder.encode("SenhaForte!2026");
        User userA = User.createLocal("Estudante A", "a@example.com", hash, Instant.parse("2026-12-30T10:00:00Z"));
        User userB = User.createLocal("Estudante B", "b@example.com", hash, Instant.parse("2026-12-30T10:00:00Z"));
        userRepository.saveAndFlush(userA);
        userRepository.saveAndFlush(userB);

        String jwtA = authLoginService.login(new LoginRequest("a@example.com", "SenhaForte!2026")).accessToken();
        String jwtB = authLoginService.login(new LoginRequest("b@example.com", "SenhaForte!2026")).accessToken();

        // Requisição anônima para rota de IA recebe 401 antes de consumir cota de usuário
        mockMvc.perform(post("/api/v1/ai/probe"))
                .andExpect(status().isUnauthorized());

        // Estudante A consome as 2 requisições do balde "ai" (compartilhado entre /api/v1/ai/** e /plans/ai-extract)
        mockMvc.perform(post("/api/v1/ai/probe")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwtA))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/plans/ai-extract")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwtA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().is(not(429)));
        mockMvc.perform(post("/api/v1/ai/probe")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwtA))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists(HttpHeaders.RETRY_AFTER))
                .andExpect(jsonPath("$.status").value(429));

        // Estudante B no mesmo IP não foi afetado pelo limite do Estudante A
        mockMvc.perform(post("/api/v1/ai/probe")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwtB))
                .andExpect(status().isOk());

        // /api/v1/billing/checkout também limita por userId
        for (int i = 0; i < 2; i++) {
            mockMvc.perform(post("/api/v1/billing/checkout")
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwtA))
                    .andExpect(status().is(not(429)));
        }
        mockMvc.perform(post("/api/v1/billing/checkout")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwtA))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists(HttpHeaders.RETRY_AFTER));
        mockMvc.perform(post("/api/v1/billing/checkout")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwtB))
                .andExpect(status().is(not(429)));

        // /api/v1/auth/resend-verification autenticado usa userId (independe do balde público por IP)
        for (int i = 0; i < 2; i++) {
            mockMvc.perform(post("/api/v1/auth/resend-verification")
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwtA)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{}"))
                    .andExpect(status().isOk());
        }
        mockMvc.perform(post("/api/v1/auth/resend-verification")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwtA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists(HttpHeaders.RETRY_AFTER));
        mockMvc.perform(post("/api/v1/auth/resend-verification")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwtB)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk());
    }

    @TestConfiguration
    @RestController
    static class AiProbeController {

        @PostMapping("/api/v1/ai/probe")
        Map<String, Boolean> probeAi() {
            return Map.of("ok", true);
        }
    }
}
