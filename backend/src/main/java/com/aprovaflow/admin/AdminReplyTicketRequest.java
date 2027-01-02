package com.aprovaflow.admin;

import com.aprovaflow.support.SupportTicketStatus;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record AdminReplyTicketRequest(
        @NotBlank(message = "Informe a resposta para enviar ao usuário.")
        @Size(max = 3000, message = "A resposta deve ter no máximo 3000 caracteres.")
        String reply,
        SupportTicketStatus status) {}
