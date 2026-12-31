package com.aprovaflow.common.exception;

import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

@Tag("unit")
@WebMvcTest(controllers = GlobalExceptionHandlerTest.ExceptionProbeController.class)
@AutoConfigureMockMvc(addFilters = false)
@Import({
    GlobalExceptionHandler.class,
    GlobalExceptionHandlerTest.FixedClockConfig.class,
    GlobalExceptionHandlerTest.ExceptionProbeController.class
})
class GlobalExceptionHandlerTest {

    private static final String FIXED_TIMESTAMP = "2026-12-26T15:00:00Z";

    @Autowired
    private MockMvc mockMvc;

    @Test
    void returns404ProblemDetailWithUtcTimestampForResourceNotFound() throws Exception {
        mockMvc.perform(get("/test-errors/not-found"))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.title").value("Recurso não encontrado"))
                .andExpect(jsonPath("$.detail").value("Edital não encontrado."))
                .andExpect(jsonPath("$.instance").value("/test-errors/not-found"))
                .andExpect(jsonPath("$.timestamp").value(FIXED_TIMESTAMP));
    }

    @Test
    void returns409ProblemDetailForConflict() throws Exception {
        mockMvc.perform(get("/test-errors/conflict"))
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.title").value("Conflito"))
                .andExpect(jsonPath("$.detail").value("E-mail já cadastrado."))
                .andExpect(jsonPath("$.timestamp").value(FIXED_TIMESTAMP));
    }

    @Test
    void returns422ProblemDetailForBusinessRuleViolation() throws Exception {
        mockMvc.perform(get("/test-errors/business-rule"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(422))
                .andExpect(jsonPath("$.title").value("Regra de negócio violada"))
                .andExpect(jsonPath("$.detail").value("Acertos não podem exceder o total de questões."))
                .andExpect(jsonPath("$.timestamp").value(FIXED_TIMESTAMP));
    }

    @Test
    void returns401ProblemDetailForUnauthorized() throws Exception {
        mockMvc.perform(get("/test-errors/unauthorized"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.title").value("Não autorizado"))
                .andExpect(jsonPath("$.detail").value("Credenciais inválidas."))
                .andExpect(jsonPath("$.timestamp").value(FIXED_TIMESTAMP));
    }

    @Test
    void returns503ProblemDetailForServiceUnavailable() throws Exception {
        mockMvc.perform(get("/test-errors/service-unavailable"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(503))
                .andExpect(jsonPath("$.title").value("Serviço indisponível"))
                .andExpect(jsonPath("$.detail").value("Recursos de IA indisponíveis no momento."))
                .andExpect(jsonPath("$.timestamp").value(FIXED_TIMESTAMP));
    }

    @Test
    void returns413ProblemDetailForMaxUploadSizeExceeded() throws Exception {
        mockMvc.perform(get("/test-errors/upload-too-large"))
                .andExpect(status().isPayloadTooLarge())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(413))
                .andExpect(jsonPath("$.title").value("Arquivo muito grande"))
                .andExpect(jsonPath("$.detail").value("O arquivo enviado excede o tamanho máximo permitido."))
                .andExpect(jsonPath("$.timestamp").value(FIXED_TIMESTAMP));
    }

    @Test
    void returns400WithFieldErrorsMapWithoutRejectedValues() throws Exception {
        String sensitivePassword = "segredo-super-sensivel";
        String body = """
                {
                  "email": "invalido",
                  "password": "%s"
                }
                """.formatted(sensitivePassword);

        mockMvc.perform(post("/test-errors/validation")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.title").value("Dados inválidos"))
                .andExpect(jsonPath("$.timestamp").value(FIXED_TIMESTAMP))
                .andExpect(jsonPath("$.errors.email").isArray())
                .andExpect(jsonPath("$.errors.password", containsInAnyOrder("A senha deve ter no máximo 10 caracteres.")))
                .andExpect(content().string(not(containsString(sensitivePassword))))
                .andExpect(content().string(not(containsString("rejectedValue"))));
    }

    @Test
    void returns400WithoutInternalDetailsForMalformedJson() throws Exception {
        mockMvc.perform(post("/test-errors/validation")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{invalid-json"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.title").value("Requisição inválida"))
                .andExpect(jsonPath("$.detail").value("Corpo da requisição inválido ou malformado."))
                .andExpect(jsonPath("$.timestamp").value(FIXED_TIMESTAMP))
                .andExpect(content().string(not(containsString("JsonParseException"))))
                .andExpect(content().string(not(containsString("MismatchedInputException"))));
    }

    @Test
    void returns500GenericProblemDetailHidingInternalMessageAndStackTrace() throws Exception {
        mockMvc.perform(get("/test-errors/unexpected"))
                .andExpect(status().isInternalServerError())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(500))
                .andExpect(jsonPath("$.title").value("Erro interno"))
                .andExpect(jsonPath("$.detail").value("Ocorreu um erro interno inesperado."))
                .andExpect(jsonPath("$.timestamp").value(FIXED_TIMESTAMP))
                .andExpect(content().string(not(containsString("segredo-banco"))))
                .andExpect(content().string(not(containsString("RuntimeException"))))
                .andExpect(content().string(not(containsString("at com.aprovaflow"))));
    }

    @TestConfiguration
    static class FixedClockConfig {
        @Bean
        Clock clock() {
            return Clock.fixed(Instant.parse(FIXED_TIMESTAMP), ZoneOffset.UTC);
        }
    }

    @RestController
    @RequestMapping("/test-errors")
    static class ExceptionProbeController {

        @GetMapping("/not-found")
        void notFound() {
            throw new ResourceNotFoundException("Edital não encontrado.");
        }

        @GetMapping("/conflict")
        void conflict() {
            throw new ConflictException("E-mail já cadastrado.");
        }

        @GetMapping("/business-rule")
        void businessRule() {
            throw new BusinessRuleException("Acertos não podem exceder o total de questões.");
        }

        @GetMapping("/unauthorized")
        void unauthorized() {
            throw new UnauthorizedException("Credenciais inválidas.");
        }

        @GetMapping("/service-unavailable")
        void serviceUnavailable() {
            throw new ServiceUnavailableException("Recursos de IA indisponíveis no momento.");
        }

        @GetMapping("/upload-too-large")
        void uploadTooLarge() {
            throw new MaxUploadSizeExceededException(10L * 1024 * 1024);
        }

        @PostMapping("/validation")
        void validation(@Valid @RequestBody ValidationPayload payload) {}

        @GetMapping("/unexpected")
        void unexpected() {
            throw new RuntimeException("Falha interna segredo-banco");
        }
    }

    record ValidationPayload(
            @NotBlank(message = "E-mail é obrigatório.") @Email(message = "E-mail inválido.")
            String email,
            @Size(max = 10, message = "A senha deve ter no máximo 10 caracteres.")
            String password) {}
}
