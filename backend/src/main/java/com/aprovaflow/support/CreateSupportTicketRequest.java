package com.aprovaflow.support;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record CreateSupportTicketRequest(
        @Size(max = 120) String requesterName,
        @Size(max = 254) String requesterEmail,
        @NotNull(message = "Selecione o tipo de contato.") SupportTicketCategory category,
        @NotBlank(message = "Informe o assunto.") @Size(max = 160) String subject,
        @NotBlank(message = "Escreva sua mensagem.") @Size(max = 3000) String message,
        @Size(max = 500) String pageUrl) {}
