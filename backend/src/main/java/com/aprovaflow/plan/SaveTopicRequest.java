package com.aprovaflow.plan;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record SaveTopicRequest(
        @NotBlank(message = "O nome do tópico é obrigatório.")
        @Size(max = Topic.MAX_NAME_LENGTH, message = "O nome do tópico deve ter no máximo 300 caracteres.")
        String name,

        @Size(
                max = Topic.MAX_EXTERNAL_URL_LENGTH,
                message = "O link do caderno de questões deve ter no máximo 1000 caracteres.")
        String externalQuestionsUrl) {}
