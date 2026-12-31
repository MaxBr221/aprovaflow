package com.aprovaflow.plan;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.aprovaflow.ai.AiClient;
import com.aprovaflow.ai.AiGenerationRequest;
import com.aprovaflow.ai.AiGenerationResult;
import com.aprovaflow.ai.AiUsageLogRepository;
import com.aprovaflow.user.PlanType;
import com.aprovaflow.user.User;
import com.aprovaflow.user.UserRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.ByteArrayOutputStream;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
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
    "AI_ENABLED=true",
    "aprovaflow.security.rate-limit.ai.capacity=50"
})
class StudyPlanAiExtractAndImportIntegrationTest {

    private static final String SAMPLE_EDITAL_TEXT = """
            CONTEUDO PROGRAMATICO - CONCURSO TRIBUNAL REGIONAL 2027
            LINGUA PORTUGUESA: Compreensao e interpretacao de textos, morfologia, sintaxe, crase e pontuacao.
            DIREITO CONSTITUCIONAL: Direitos fundamentais, organizacao do Estado e Poder Judiciario.
            """;

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine")
            .withDatabaseName("aprovaflow_test")
            .withUsername("aprovaflow")
            .withPassword("aprovaflow");

    @DynamicPropertySource
    static void configureProperties(DynamicPropertyRegistry registry) {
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
    private AiUsageLogRepository usageLogRepository;

    @Autowired
    private StudyPlanRepository studyPlanRepository;

    @Autowired
    private StubExtractorAiClient stubAiClient;

    @BeforeEach
    void resetDatabase() {
        stubAiClient.reset();
        usageLogRepository.deleteAll();
        studyPlanRepository.deleteAll();
        userRepository.deleteAll();
    }

    @Test
    void extractsDraftViaTextAndPdfEnforcingQuotaAndImportsReviewedPlanAtomically() throws Exception {
        mockMvc.perform(post("/api/v1/plans/ai-extract")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "rawText": "%s" }
                                """.formatted(SAMPLE_EDITAL_TEXT.replace("\n", " "))))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        mockMvc.perform(post("/api/v1/plans/import")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isUnauthorized());

        Session student = registerAndLogin("Marina", "marina@example.com", "SenhaMarina!2026");

        // E-mail não verificado é bloqueado em 422 sem gastar cota
        mockMvc.perform(post("/api/v1/plans/ai-extract")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + student.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "rawText": "%s" }
                                """.formatted(SAMPLE_EDITAL_TEXT.replace("\n", " "))))
                .andExpect(status().isUnprocessableEntity());
        assertThat(stubAiClient.calls()).isZero();

        // Valida rejeição de multipart conflitante (file + rawText) e /import inválido (400) sem gastar cota
        MockMultipartFile emptyFile = new MockMultipartFile("file", "vazio.pdf", MediaType.APPLICATION_PDF_VALUE, new byte[0]);
        mockMvc.perform(multipart("/api/v1/plans/ai-extract")
                        .file(emptyFile)
                        .param("rawText", SAMPLE_EDITAL_TEXT)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + student.accessToken()))
                .andExpect(status().isUnprocessableEntity());

        mockMvc.perform(post("/api/v1/plans/import")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + student.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Sem Matérias",
                                  "activate": true,
                                  "subjects": []
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        // Verifica e-mail e extrai 1º rascunho via JSON
        User verified = userRepository.findById(student.userId()).orElseThrow();
        verified.markEmailVerified(Instant.parse("2026-12-30T15:00:00Z"));
        userRepository.saveAndFlush(verified);

        stubAiClient.setNextResponse("""
                {
                  "suggestedPlanName": "TRF — Técnico Judiciário",
                  "suggestedDescription": "Base extraída por IA",
                  "suggestedExamDate": "2027-06-20",
                  "subjects": [
                    {
                      "name": "Língua Portuguesa",
                      "suggestedWeight": 3,
                      "topics": ["Interpretação de Textos", "Crase"]
                    },
                    {
                      "name": "Direito Constitucional",
                      "suggestedWeight": 2,
                      "topics": ["Direitos Fundamentais"]
                    }
                  ]
                }
                """);

        mockMvc.perform(post("/api/v1/plans/ai-extract")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + student.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "rawText": "%s" }
                                """.formatted(SAMPLE_EDITAL_TEXT.replace("\n", " "))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.modelTier").value("ECONOMIC"))
                .andExpect(jsonPath("$.modelName").value("gemini-3.5-flash-lite"))
                .andExpect(jsonPath("$.sourceType").value("TEXT"))
                .andExpect(jsonPath("$.suggestedPlanName").value("TRF — Técnico Judiciário"))
                .andExpect(jsonPath("$.suggestedExamDate").value("2027-06-20"))
                .andExpect(jsonPath("$.subjects.length()").value(2))
                .andExpect(jsonPath("$.subjects[0].weight").value(3));

        // Rascunho não persiste no banco antes da confirmação
        assertThat(studyPlanRepository.countByUserId(student.userId())).isZero();

        // Cota de extração Free agora está 1/1 usada
        mockMvc.perform(get("/api/v1/ai/quota")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + student.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.editalExtraction.used").value(1))
                .andExpect(jsonPath("$.editalExtraction.remaining").value(0));

        // Importa rascunho revisado atomicamente (201 Created)
        String importResponse = mockMvc.perform(post("/api/v1/plans/import")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + student.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "TRF — Técnico Judiciário (Revisado)",
                                  "description": "Revisado antes de salvar",
                                  "examDate": "2027-06-20",
                                  "activate": true,
                                  "subjects": [
                                    {
                                      "name": "Língua Portuguesa",
                                      "colorHex": "#2563EB",
                                      "weight": 3,
                                      "topics": [
                                        { "name": "Interpretação de Textos", "externalQuestionsUrl": null },
                                        { "name": "Crase", "externalQuestionsUrl": "https://tecconcursos.com.br/crase" }
                                      ]
                                    }
                                  ]
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(header().exists(HttpHeaders.LOCATION))
                .andExpect(jsonPath("$.plan.name").value("TRF — Técnico Judiciário (Revisado)"))
                .andExpect(jsonPath("$.plan.active").value(true))
                .andExpect(jsonPath("$.subjectsCount").value(1))
                .andExpect(jsonPath("$.topicsCount").value(2))
                .andReturn()
                .getResponse()
                .getContentAsString();

        String planId = objectMapper.readTree(importResponse).path("plan").path("id").asText();
        String subjectsJson = mockMvc.perform(get("/api/v1/plans/" + planId + "/subjects")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + student.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].name").value("Língua Portuguesa"))
                .andReturn()
                .getResponse()
                .getContentAsString();
        String subjectId = objectMapper.readTree(subjectsJson).get(0).path("id").asText();

        mockMvc.perform(get("/api/v1/subjects/" + subjectId + "/topics")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + student.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[1].name").value("Crase"))
                .andExpect(jsonPath("$[1].externalQuestionsUrl").value("https://tecconcursos.com.br/crase"));

        // Novo estudante Free com 1 edital não pode extrair por PDF (nem gasta cota Free 1/1)
        Session studentWithPlan = registerAndLogin("Rafael", "rafael@example.com", "SenhaRafael!2026");
        User rafael = userRepository.findById(studentWithPlan.userId()).orElseThrow();
        rafael.markEmailVerified(Instant.parse("2026-12-30T15:00:00Z"));
        userRepository.saveAndFlush(rafael);

        mockMvc.perform(post("/api/v1/plans/templates/POLICIAL")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentWithPlan.accessToken()))
                .andExpect(status().isCreated());

        MockMultipartFile validPdf = new MockMultipartFile(
                "file",
                "edital.pdf",
                MediaType.APPLICATION_PDF_VALUE,
                createPdfBytes(SAMPLE_EDITAL_TEXT));

        int callsBeforeBlockedPdf = stubAiClient.calls();
        mockMvc.perform(multipart("/api/v1/plans/ai-extract")
                        .file(validPdf)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentWithPlan.accessToken()))
                .andExpect(status().isUnprocessableEntity());
        assertThat(stubAiClient.calls()).isEqualTo(callsBeforeBlockedPdf);

        mockMvc.perform(get("/api/v1/ai/quota")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentWithPlan.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.editalExtraction.remaining").value(1));

        // Promove Marina para PRO e valida upload real de PDF no endpoint multipart + ativação substitutiva
        User proUser = userRepository.findById(student.userId()).orElseThrow();
        proUser.updatePlanType(PlanType.PRO, Instant.parse("2026-12-30T16:00:00Z"));
        userRepository.saveAndFlush(proUser);

        stubAiClient.setNextResponse("""
                {
                  "suggestedPlanName": "PF — Escrivão PDF",
                  "subjects": [
                    { "name": "Direito Penal", "suggestedWeight": 3, "topics": ["Teoria do Crime"] }
                  ]
                }
                """);

        mockMvc.perform(multipart("/api/v1/plans/ai-extract")
                        .file(validPdf)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + student.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.modelTier").value("STANDARD"))
                .andExpect(jsonPath("$.modelName").value("gemini-3.8-flash"))
                .andExpect(jsonPath("$.sourceType").value("PDF"))
                .andExpect(jsonPath("$.suggestedPlanName").value("PF — Escrivão PDF"))
                .andExpect(jsonPath("$.subjects[0].name").value("Direito Penal"));

        mockMvc.perform(post("/api/v1/plans/import")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + student.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "PF — Escrivão PDF",
                                  "description": null,
                                  "examDate": null,
                                  "activate": true,
                                  "subjects": [
                                    {
                                      "name": "Direito Penal",
                                      "colorHex": "#DC2626",
                                      "weight": 3,
                                      "topics": [{ "name": "Teoria do Crime", "externalQuestionsUrl": null }]
                                    }
                                  ]
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.plan.active").value(true));

        // O edital anterior foi desativado automaticamente ao importar o novo como ativo
        StudyPlan oldPlan = studyPlanRepository.findByIdAndUserId(UUID.fromString(planId), student.userId())
                .orElseThrow();
        assertThat(oldPlan.isActive()).isFalse();
    }

    private static byte[] createPdfBytes(String text) throws Exception {
        try (PDDocument document = new PDDocument();
                ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            PDPage page = new PDPage();
            document.addPage(page);
            try (PDPageContentStream content = new PDPageContentStream(document, page)) {
                content.beginText();
                content.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 11);
                content.newLineAtOffset(40, 720);
                for (String line : text.strip().split("\\R")) {
                    content.showText(line.trim());
                    content.newLineAtOffset(0, -18);
                }
                content.endText();
            }
            document.save(output);
            return output.toByteArray();
        }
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

        User created = userRepository.findByEmailIgnoreCase(email).orElseThrow();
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
        JsonNode root = objectMapper.readTree(loginBody);
        return new Session(created.getId(), root.path("accessToken").asText());
    }

    private record Session(UUID userId, String accessToken) {}

    @TestConfiguration
    static class StubAiConfig {
        @Bean
        @Primary
        StubExtractorAiClient stubExtractorAiClient() {
            return new StubExtractorAiClient();
        }
    }

    static final class StubExtractorAiClient implements AiClient {
        private final AtomicInteger count = new AtomicInteger();
        private final AtomicReference<String> nextResponse = new AtomicReference<>("{\"subjects\":[]}");

        void reset() {
            count.set(0);
            nextResponse.set("{\"subjects\":[]}");
        }

        void setNextResponse(String json) {
            nextResponse.set(json);
        }

        int calls() {
            return count.get();
        }

        @Override
        public boolean isConfigured() {
            return true;
        }

        @Override
        public AiGenerationResult generate(String modelName, AiGenerationRequest request) {
            count.incrementAndGet();
            return new AiGenerationResult(nextResponse.get(), 320, 95, 415);
        }
    }
}
