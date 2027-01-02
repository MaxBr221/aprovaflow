package com.aprovaflow.billing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.aprovaflow.user.UserRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.HexFormat;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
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
    "STRIPE_SECRET_KEY=sk_test_integration",
    "STRIPE_WEBHOOK_SECRET=whsec_integration_secret",
    "STRIPE_PRO_PRICE_ID=price_pro_integration",
    "STRIPE_PRO_MONTHLY_PRICE_ID=price_pro_monthly_integration",
    "STRIPE_PRO_ANNUAL_PRICE_ID=price_pro_annual_integration"
})
class BillingIntegrationTest {

    private static final String WEBHOOK_SECRET = "whsec_integration_secret";

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine")
            .withDatabaseName("aprovaflow_test")
            .withUsername("aprovaflow")
            .withPassword("aprovaflow");

    private static HttpServer stripeServer;
    private static final AtomicReference<String> LAST_FORM_BODY = new AtomicReference<>("");
    private static final AtomicReference<String> LAST_PORTAL_FORM_BODY = new AtomicReference<>("");
    private static final AtomicReference<String> LAST_AUTH_HEADER = new AtomicReference<>("");

    @BeforeAll
    static void startMockStripeServer() throws Exception {
        byte[] checkoutJson = """
                {
                  "id": "cs_test_integration_001",
                  "url": "https://checkout.stripe.com/c/pay/cs_test_integration_001"
                }
                """.getBytes(StandardCharsets.UTF_8);
        byte[] portalJson = """
                {
                  "id": "bps_test_integration_001",
                  "url": "https://billing.stripe.com/p/session/bps_test_integration_001"
                }
                """.getBytes(StandardCharsets.UTF_8);

        stripeServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        stripeServer.createContext("/v1/checkout/sessions", exchange -> {
            LAST_AUTH_HEADER.set(exchange.getRequestHeaders().getFirst(HttpHeaders.AUTHORIZATION));
            LAST_FORM_BODY.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, checkoutJson.length);
            exchange.getResponseBody().write(checkoutJson);
            exchange.close();
        });
        stripeServer.createContext("/v1/billing_portal/sessions", exchange -> {
            LAST_AUTH_HEADER.set(exchange.getRequestHeaders().getFirst(HttpHeaders.AUTHORIZATION));
            LAST_PORTAL_FORM_BODY.set(
                    new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, portalJson.length);
            exchange.getResponseBody().write(portalJson);
            exchange.close();
        });
        stripeServer.start();
    }

    @AfterAll
    static void stopMockStripeServer() {
        if (stripeServer != null) {
            stripeServer.stop(0);
        }
    }

    @DynamicPropertySource
    static void configureProperties(DynamicPropertyRegistry registry) {
        registry.add("DB_URL", POSTGRES::getJdbcUrl);
        registry.add("DB_USERNAME", POSTGRES::getUsername);
        registry.add("DB_PASSWORD", POSTGRES::getPassword);
        registry.add(
                "STRIPE_API_BASE_URL",
                () -> "http://127.0.0.1:" + stripeServer.getAddress().getPort());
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
    void createsCheckoutSessionProcessesSignedStripeWebhookIdempotentlyAndHandlesCancellation()
            throws Exception {
        mockMvc.perform(post("/api/v1/billing/checkout"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
        mockMvc.perform(post("/api/v1/billing/portal"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
        mockMvc.perform(get("/api/v1/billing/subscription"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        Session student = registerAndLogin("Ana", "ana@example.com", "SenhaAna!2026");

        // 0. Sem assinatura Stripe vinculada -> Portal falha com 422 ProblemDetail
        mockMvc.perform(post("/api/v1/billing/portal")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + student.accessToken()))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        // 1a. Checkout Pro Mensal (201) -> usa price_pro_monthly_integration
        mockMvc.perform(post("/api/v1/billing/checkout")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + student.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "billingCycle": "monthly" }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.sessionId").value("cs_test_integration_001"));
        assertThat(LAST_FORM_BODY.get()).contains("price_pro_monthly_integration");

        // 1b. Inicia checkout Pro Anual (201) -> persiste PENDING e envia form para API Stripe
        mockMvc.perform(post("/api/v1/billing/checkout")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + student.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "billingCycle": "annual" }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.sessionId").value("cs_test_integration_001"))
                .andExpect(jsonPath("$.checkoutUrl")
                        .value("https://checkout.stripe.com/c/pay/cs_test_integration_001"));

        assertThat(LAST_AUTH_HEADER.get()).isEqualTo("Bearer sk_test_integration");
        assertThat(LAST_FORM_BODY.get())
                .contains("mode=subscription")
                .contains("price_pro_annual_integration")
                .contains("client_reference_id=" + student.userId());

        mockMvc.perform(get("/api/v1/billing/subscription")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + student.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.planType").value("FREE"))
                .andExpect(jsonPath("$.status").value("PENDING"));

        // 2. Webhook sem assinatura ou adulterado -> 401 ProblemDetail fail-closed
        String completedPayload = """
                {
                  "id": "evt_checkout_1",
                  "type": "checkout.session.completed",
                  "data": {
                    "object": {
                      "id": "cs_test_integration_001",
                      "client_reference_id": "%s",
                      "customer": "cus_int_1",
                      "subscription": "sub_int_1"
                    }
                  }
                }
                """.formatted(student.userId());

        mockMvc.perform(post("/api/v1/billing/webhooks/stripe")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(completedPayload))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        // 3. Webhook assinado promove automaticamente para PRO e marca assinatura ACTIVE
        String validSigHeader = signStripePayload(completedPayload);
        mockMvc.perform(post("/api/v1/billing/webhooks/stripe")
                        .header("Stripe-Signature", validSigHeader)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(completedPayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.received").value(true))
                .andExpect(jsonPath("$.duplicate").value(false));

        mockMvc.perform(get("/api/v1/users/me/entitlements")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + student.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.planType").value("PRO"))
                .andExpect(jsonPath("$.canCreateMorePlans").value(true));

        mockMvc.perform(get("/api/v1/billing/subscription")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + student.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.planType").value("PRO"))
                .andExpect(jsonPath("$.status").value("ACTIVE"));

        // 4. Replay do mesmo evento -> idempotente (duplicate=true) e bloqueia novo checkout enquanto PRO
        mockMvc.perform(post("/api/v1/billing/webhooks/stripe")
                        .header("Stripe-Signature", validSigHeader)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(completedPayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.received").value(true))
                .andExpect(jsonPath("$.duplicate").value(true));

        mockMvc.perform(post("/api/v1/billing/checkout")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + student.accessToken()))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        // 4b. Assinante PRO com customer vinculado abre o Portal Stripe para gerenciar/cancelar
        mockMvc.perform(post("/api/v1/billing/portal")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + student.accessToken()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.sessionId").value("bps_test_integration_001"))
                .andExpect(jsonPath("$.portalUrl")
                        .value("https://billing.stripe.com/p/session/bps_test_integration_001"));
        assertThat(LAST_PORTAL_FORM_BODY.get())
                .contains("customer=cus_int_1")
                .contains("return_url=");

        // 5. Cancelamento via webhook (customer.subscription.deleted) retorna para FREE
        String deletedPayload = """
                {
                  "id": "evt_deleted_1",
                  "type": "customer.subscription.deleted",
                  "data": {
                    "object": {
                      "id": "sub_int_1",
                      "customer": "cus_int_1",
                      "status": "canceled"
                    }
                  }
                }
                """;
        mockMvc.perform(post("/api/v1/billing/webhooks/stripe")
                        .header("Stripe-Signature", signStripePayload(deletedPayload))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(deletedPayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.received").value(true))
                .andExpect(jsonPath("$.duplicate").value(false));

        mockMvc.perform(get("/api/v1/users/me/entitlements")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + student.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.planType").value("FREE"))
                .andExpect(jsonPath("$.maxPlans").value(1));
    }

    private static String signStripePayload(String payload) throws Exception {
        long timestamp = Instant.now().getEpochSecond();
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(WEBHOOK_SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        byte[] digest = mac.doFinal((timestamp + "." + payload).getBytes(StandardCharsets.UTF_8));
        return "t=" + timestamp + ",v1=" + HexFormat.of().formatHex(digest);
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
