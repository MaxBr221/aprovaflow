package com.aprovaflow.plan;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.aprovaflow.common.exception.BusinessRuleException;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.encryption.AccessPermission;
import org.apache.pdfbox.pdmodel.encryption.StandardProtectionPolicy;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

@Tag("unit")
class PdfEditalTextExtractorTest {

    private final PdfEditalTextExtractor extractor = new PdfEditalTextExtractor();

    @Test
    void extractsReadableTextFromValidPdfBytes() throws Exception {
        byte[] pdfBytes = createPdfWithText(
                "EDITAL DE CONCURSO PUBLICO - POLICIAL. ",
                "LINGUA PORTUGUESA: Compreensao e interpretacao de textos, morfologia, sintaxe, concordancia e regencia. ",
                "DIREITO CONSTITUCIONAL: Direitos e garantias fundamentais, organizacao do Estado e seguranca publica.");

        MockMultipartFile file = new MockMultipartFile(
                "file",
                "edital-pf.pdf",
                "application/pdf",
                pdfBytes);

        String extracted = extractor.extractText(file);

        assertThat(extracted).contains("LINGUA PORTUGUESA");
        assertThat(extracted).contains("DIREITO CONSTITUCIONAL");
        assertThat(extracted.length()).isGreaterThanOrEqualTo(100);
    }

    @Test
    void rejectsInvalidSignatureEncryptedPdfAndScannedEmptyPdf() throws Exception {
        MockMultipartFile fakePdf = new MockMultipartFile(
                "file",
                "falso.pdf",
                "application/pdf",
                "Nao sou um PDF real".getBytes(StandardCharsets.UTF_8));

        assertThatThrownBy(() -> extractor.extractText(fakePdf))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("PDF válido");

        byte[] encryptedBytes = createEncryptedPdf(
                "CONTEUDO PROGRAMATICO PROTEGIDO POR SENHA PARA TESTE DE VALIDACAO COMPLETA DE EDITAL.");
        MockMultipartFile encryptedFile = new MockMultipartFile(
                "file",
                "protegido.pdf",
                "application/pdf",
                encryptedBytes);

        assertThatThrownBy(() -> extractor.extractText(encryptedFile))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("senha");

        byte[] emptyBytes = createBlankPdf();
        MockMultipartFile emptyFile = new MockMultipartFile(
                "file",
                "escaneado.pdf",
                "application/pdf",
                emptyBytes);

        assertThatThrownBy(() -> extractor.extractText(emptyFile))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("escaneado");

        byte[] manyPagesPdf = createMultiPagePdf(PdfEditalTextExtractor.MAX_PAGES + 1);
        MockMultipartFile tooManyPagesFile = new MockMultipartFile(
                "file",
                "gigante.pdf",
                "application/pdf",
                manyPagesPdf);

        assertThatThrownBy(() -> extractor.extractText(tooManyPagesFile))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("250 páginas");

        byte[] oversizedBytes = new byte[(int) PdfEditalTextExtractor.MAX_PDF_BYTES + 1];
        System.arraycopy("%PDF-1.4\n".getBytes(StandardCharsets.US_ASCII), 0, oversizedBytes, 0, 9);
        MockMultipartFile oversizedFile = new MockMultipartFile(
                "file",
                "pesado.pdf",
                "application/pdf",
                oversizedBytes);

        assertThatThrownBy(() -> extractor.extractText(oversizedFile))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("10 MB");
    }

    private static byte[] createMultiPagePdf(int pageCount) throws Exception {
        try (PDDocument document = new PDDocument();
                ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            for (int i = 0; i < pageCount; i++) {
                document.addPage(new PDPage());
            }
            document.save(output);
            return output.toByteArray();
        }
    }

    private static byte[] createPdfWithText(String... lines) throws Exception {
        try (PDDocument document = new PDDocument();
                ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            PDPage page = new PDPage();
            document.addPage(page);
            try (PDPageContentStream content = new PDPageContentStream(document, page)) {
                content.beginText();
                content.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 11);
                content.newLineAtOffset(40, 720);
                for (String line : lines) {
                    content.showText(line);
                    content.newLineAtOffset(0, -18);
                }
                content.endText();
            }
            document.save(output);
            return output.toByteArray();
        }
    }

    private static byte[] createEncryptedPdf(String line) throws Exception {
        try (PDDocument document = new PDDocument();
                ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            PDPage page = new PDPage();
            document.addPage(page);
            try (PDPageContentStream content = new PDPageContentStream(document, page)) {
                content.beginText();
                content.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 11);
                content.newLineAtOffset(40, 720);
                content.showText(line);
                content.endText();
            }
            StandardProtectionPolicy policy =
                    new StandardProtectionPolicy("owner-pass", "user-pass", new AccessPermission());
            policy.setEncryptionKeyLength(128);
            document.protect(policy);
            document.save(output);
            return output.toByteArray();
        }
    }

    private static byte[] createBlankPdf() throws Exception {
        try (PDDocument document = new PDDocument();
                ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            document.addPage(new PDPage());
            document.save(output);
            return output.toByteArray();
        }
    }
}
