package com.aprovaflow.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withBadRequest;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServiceUnavailable;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.aprovaflow.common.exception.ServiceUnavailableException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.SocketTimeoutException;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

@Tag("unit")
class GeminiHttpAiClientTest {

    private static final String API_KEY = "secret-gemini-api-key-never-leak";
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void sendsInteractionsRequestAndExtractsStructuredTextAndTokenUsage() {
        AiProperties properties = AiTestFixtures.defaultProperties(true, API_KEY);
        RestClient.Builder builder = RestClient.builder().baseUrl(properties.apiBaseUrl());
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

        server.expect(requestTo("https://generativelanguage.googleapis.com/v1beta/interactions"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("x-goog-api-key", API_KEY))
                .andExpect(header("Api-Revision", "2026-05-20"))
                .andExpect(jsonPath("$.model").value("gemini-3.5-flash-lite"))
                .andExpect(jsonPath("$.input").value("Extraia matérias do edital"))
                .andExpect(jsonPath("$.system_instruction").value("Responda somente JSON válido."))
                .andExpect(jsonPath("$.store").value(false))
                .andExpect(jsonPath("$.response_format.type").value("text"))
                .andExpect(jsonPath("$.response_format.mime_type").value("application/json"))
                .andExpect(jsonPath("$.response_format.schema.type").value("object"))
                .andRespond(withSuccess(
                        """
                        {
                          "id": "int_001",
                          "status": "completed",
                          "steps": [
                            {
                              "type": "model_output",
                              "content": [
                                { "type": "text", "text": "{\\"subjects\\":[\\"Português\\"]}" }
                              ]
                            }
                          ],
                          "usage": {
                            "total_input_tokens": 180,
                            "total_output_tokens": 42,
                            "total_tokens": 222
                          }
                        }
                        """,
                        MediaType.APPLICATION_JSON));

        GeminiHttpAiClient client = new GeminiHttpAiClient(builder.build(), properties, objectMapper);
        AiGenerationResult result = client.generate(
                "gemini-3.5-flash-lite",
                new AiGenerationRequest(
                        "Extraia matérias do edital",
                        "Responda somente JSON válido.",
                        Map.of(
                                "type", "object",
                                "properties", Map.of(
                                        "subjects", Map.of("type", "array")),
                                "required", List.of("subjects"))));

        server.verify();
        assertThat(client.isConfigured()).isTrue();
        assertThat(result.text()).isEqualTo("{\"subjects\":[\"Português\"]}");
        assertThat(result.inputTokens()).isEqualTo(180);
        assertThat(result.outputTokens()).isEqualTo(42);
        assertThat(result.totalTokens()).isEqualTo(222);
        assertThat(properties.toString()).doesNotContain(API_KEY);
    }

    @Test
    void failsClosedWhenUnconfiguredAndTranslatesHttp4xx5xxFailedStatusAndTimeoutsTo503() {
        AiProperties disabled = AiTestFixtures.defaultProperties(false, "");
        RestClient.Builder unusedBuilder = RestClient.builder().baseUrl(disabled.apiBaseUrl());
        MockRestServiceServer unusedServer = MockRestServiceServer.bindTo(unusedBuilder).build();
        GeminiHttpAiClient unconfiguredClient =
                new GeminiHttpAiClient(unusedBuilder.build(), disabled, objectMapper);

        assertThat(unconfiguredClient.isConfigured()).isFalse();
        assertThatThrownBy(() -> unconfiguredClient.generate(
                "gemini-3.5-flash-lite",
                new AiGenerationRequest("prompt", null, null)))
                .isInstanceOf(ServiceUnavailableException.class);
        unusedServer.verify();

        AiProperties enabled = AiTestFixtures.defaultProperties(true, API_KEY);
        RestClient.Builder builder = RestClient.builder().baseUrl(enabled.apiBaseUrl());
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo("https://generativelanguage.googleapis.com/v1beta/interactions"))
                .andRespond(withBadRequest());
        server.expect(requestTo("https://generativelanguage.googleapis.com/v1beta/interactions"))
                .andRespond(withServiceUnavailable());
        server.expect(requestTo("https://generativelanguage.googleapis.com/v1beta/interactions"))
                .andRespond(withSuccess(
                        """
                        {
                          "id": "int_fail",
                          "status": "failed",
                          "steps": [
                            { "type": "model_output", "content": [{ "type": "text", "text": "parcial" }] }
                          ],
                          "error": { "code": "model_error", "message": "upstream failure" }
                        }
                        """,
                        MediaType.APPLICATION_JSON));

        GeminiHttpAiClient configuredClient = new GeminiHttpAiClient(builder.build(), enabled, objectMapper);
        assertThatThrownBy(() -> configuredClient.generate(
                "gemini-3.5-flash-lite",
                new AiGenerationRequest("prompt 4xx", null, null)))
                .isInstanceOf(ServiceUnavailableException.class)
                .satisfies(ex -> assertThat(ex.getMessage()).doesNotContain(API_KEY).contains("400"));

        assertThatThrownBy(() -> configuredClient.generate(
                "gemini-3.8-flash",
                new AiGenerationRequest("prompt 5xx", null, null)))
                .isInstanceOf(ServiceUnavailableException.class)
                .satisfies(ex -> assertThat(ex.getMessage()).doesNotContain(API_KEY).contains("503"));

        assertThatThrownBy(() -> configuredClient.generate(
                "gemini-3.8-flash",
                new AiGenerationRequest("prompt failed status", null, null)))
                .isInstanceOf(ServiceUnavailableException.class)
                .satisfies(ex -> assertThat(ex.getMessage()).doesNotContain(API_KEY));
        server.verify();

        // Timeout / falha de transporte -> 503 sem expor API_KEY
        RestClient timeoutRestClient = RestClient.builder()
                .baseUrl(enabled.apiBaseUrl())
                .requestFactory((uri, httpMethod) -> {
                    throw new SocketTimeoutException("Read timed out while calling " + uri + " with " + API_KEY);
                })
                .build();
        GeminiHttpAiClient timeoutClient = new GeminiHttpAiClient(timeoutRestClient, enabled, objectMapper);
        assertThatThrownBy(() -> timeoutClient.generate(
                "gemini-3.5-flash-lite",
                new AiGenerationRequest("prompt timeout", null, null)))
                .isInstanceOf(ServiceUnavailableException.class)
                .satisfies(ex -> assertThat(ex.getMessage()).doesNotContain(API_KEY));
    }

    @Test
    void fallsBackToConfiguredModelOnHttp503OrTimeoutAndLogsSanitizedBody() {
        AiProperties withFallback = AiTestFixtures.defaultPropertiesWithFallback(
                true, API_KEY, "gemini-3.5-flash-lite");

        RestClient.Builder builder = RestClient.builder().baseUrl(withFallback.apiBaseUrl());
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo("https://generativelanguage.googleapis.com/v1beta/interactions"))
                .andExpect(jsonPath("$.model").value("gemini-3.8-flash"))
                .andRespond(withServiceUnavailable()
                        .body("{\"error\":{\"message\":\"gemini-3.8-flash overloaded\"}}")
                        .contentType(MediaType.APPLICATION_JSON));
        server.expect(requestTo("https://generativelanguage.googleapis.com/v1beta/interactions"))
                .andExpect(jsonPath("$.model").value("gemini-3.5-flash-lite"))
                .andRespond(withSuccess(
                        """
                        {
                          "id": "int_fallback_1",
                          "status": "completed",
                          "steps": [
                            {
                              "type": "model_output",
                              "content": [
                                { "type": "text", "text": "{\\"ok\\":true}" }
                              ]
                            }
                          ]
                        }
                        """,
                        MediaType.APPLICATION_JSON));

        GeminiHttpAiClient client = new GeminiHttpAiClient(builder.build(), withFallback, objectMapper);
        AiGenerationResult result = client.generate(
                "gemini-3.8-flash",
                new AiGenerationRequest("prompt fallback", null, Map.of()));

        server.verify();
        assertThat(result.text()).isEqualTo("{\"ok\":true}");

        // Também faz fallback em caso de SocketTimeoutException na primeira tentativa
        java.util.concurrent.atomic.AtomicInteger attempt = new java.util.concurrent.atomic.AtomicInteger();
        RestClient.Builder timeoutThenOkBuilder = RestClient.builder()
                .baseUrl(withFallback.apiBaseUrl())
                .requestFactory((uri, httpMethod) -> {
                    if (attempt.getAndIncrement() == 0) {
                        throw new SocketTimeoutException("Read timed out " + API_KEY);
                    }
                    throw new SocketTimeoutException("Fallback timeout " + API_KEY);
                });
        GeminiHttpAiClient timeoutClient =
                new GeminiHttpAiClient(timeoutThenOkBuilder.build(), withFallback, objectMapper);
        assertThatThrownBy(() -> timeoutClient.generate(
                "gemini-3.8-flash",
                new AiGenerationRequest("prompt timeout", null, Map.of())))
                .isInstanceOf(ServiceUnavailableException.class)
                .satisfies(ex -> assertThat(ex.getMessage()).doesNotContain(API_KEY));
        assertThat(attempt.get()).isEqualTo(2);
    }

    @Test
    void sendsMultimodalInputArrayWhenImageIsAttached() {
        AiProperties properties = AiTestFixtures.defaultProperties(true, API_KEY);
        RestClient.Builder builder = RestClient.builder().baseUrl(properties.apiBaseUrl());
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        String sampleBase64 = "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=";

        server.expect(requestTo("https://generativelanguage.googleapis.com/v1beta/interactions"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(jsonPath("$.model").value("gemini-3.8-flash"))
                .andExpect(jsonPath("$.input[0].type").value("text"))
                .andExpect(jsonPath("$.input[0].text").value("Gere flashcards da questão"))
                .andExpect(jsonPath("$.input[1].type").value("image"))
                .andExpect(jsonPath("$.input[1].data").value(sampleBase64))
                .andExpect(jsonPath("$.input[1].mime_type").value("image/png"))
                .andRespond(withSuccess(
                        """
                        {
                          "id": "int_img_001",
                          "status": "completed",
                          "steps": [
                            {
                              "type": "model_output",
                              "content": [
                                { "type": "text", "text": "{\\"cards\\":[]}" }
                              ]
                            }
                          ],
                          "usage": {
                            "total_input_tokens": 310,
                            "total_output_tokens": 55,
                            "total_tokens": 365
                          }
                        }
                        """,
                        MediaType.APPLICATION_JSON));

        GeminiHttpAiClient client = new GeminiHttpAiClient(builder.build(), properties, objectMapper);
        AiGenerationResult result = client.generate(
                "gemini-3.8-flash",
                new AiGenerationRequest(
                        "Gere flashcards da questão",
                        "Responda JSON.",
                        Map.of("type", "object"),
                        sampleBase64,
                        "image/png"));

        server.verify();
        assertThat(result.text()).isEqualTo("{\"cards\":[]}");
        assertThat(result.totalTokens()).isEqualTo(365);
    }
}
