package com.aprovaflow.ai;

/**
 * Contrato desacoplado de provedor de IA para manter políticas e testes independentes de HTTP externo.
 */
public interface AiClient {

    boolean isConfigured();

    AiGenerationResult generate(String modelName, AiGenerationRequest request);
}
