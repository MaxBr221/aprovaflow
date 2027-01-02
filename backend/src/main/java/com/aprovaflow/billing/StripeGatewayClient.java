package com.aprovaflow.billing;

import com.aprovaflow.common.exception.BusinessRuleException;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

@Component
public class StripeGatewayClient {

    private final StripeProperties properties;
    private final RestClient restClient;

    public StripeGatewayClient(StripeProperties properties, RestClient.Builder restClientBuilder) {
        this.properties = properties;
        this.restClient = restClientBuilder.baseUrl(properties.apiBaseUrl()).build();
    }

    public CheckoutSessionResponse createProCheckoutSession(
            UUID userId,
            String email,
            String existingCustomerId,
            BillingCycle billingCycle) {
        if (!properties.isCheckoutConfigured()) {
            throw new BusinessRuleException(
                    "Checkout Stripe não configurado neste ambiente.");
        }
        String resolvedPriceId = properties.resolvePriceId(billingCycle);

        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("mode", "subscription");
        form.add("line_items[0][price]", resolvedPriceId);
        form.add("line_items[0][quantity]", "1");
        form.add("success_url", properties.checkoutSuccessUrl());
        form.add("cancel_url", properties.checkoutCancelUrl());
        form.add("client_reference_id", userId.toString());
        form.add("metadata[userId]", userId.toString());
        form.add("subscription_data[metadata][userId]", userId.toString());
        if (existingCustomerId != null && !existingCustomerId.isBlank()) {
            form.add("customer", existingCustomerId);
        } else {
            form.add("customer_email", email);
        }

        final JsonNode response;
        try {
            response = restClient.post()
                    .uri("/v1/checkout/sessions")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + properties.secretKey())
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(form)
                    .retrieve()
                    .body(JsonNode.class);
        } catch (RestClientException ex) {
            throw new BusinessRuleException(
                    "Não foi possível iniciar o checkout de assinatura no Stripe.");
        }

        String sessionId = response != null ? response.path("id").asText("") : "";
        String checkoutUrl = response != null ? response.path("url").asText("") : "";
        if (sessionId.isBlank() || checkoutUrl.isBlank()) {
            throw new BusinessRuleException(
                    "Resposta inválida do gateway ao criar sessão de checkout.");
        }
        return new CheckoutSessionResponse(sessionId, checkoutUrl);
    }

    public CustomerPortalSessionResponse createBillingPortalSession(String customerId) {
        if (!properties.isPortalConfigured()) {
            throw new BusinessRuleException(
                    "Portal de assinatura Stripe não configurado neste ambiente.");
        }
        if (customerId == null || customerId.isBlank()) {
            throw new BusinessRuleException(
                    "Nenhuma assinatura Stripe vinculada a esta conta.");
        }

        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("customer", customerId);
        form.add("return_url", properties.portalReturnUrl());

        final JsonNode response;
        try {
            response = restClient.post()
                    .uri("/v1/billing_portal/sessions")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + properties.secretKey())
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(form)
                    .retrieve()
                    .body(JsonNode.class);
        } catch (RestClientException ex) {
            throw new BusinessRuleException(
                    "Não foi possível abrir o portal de assinatura no Stripe.");
        }

        String sessionId = response != null ? response.path("id").asText("") : "";
        String portalUrl = response != null ? response.path("url").asText("") : "";
        if (sessionId.isBlank() || portalUrl.isBlank()) {
            throw new BusinessRuleException(
                    "Resposta inválida do gateway ao abrir o portal de assinatura.");
        }
        return new CustomerPortalSessionResponse(sessionId, portalUrl);
    }
}
