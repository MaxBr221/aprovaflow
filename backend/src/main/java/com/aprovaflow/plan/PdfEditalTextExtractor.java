package com.aprovaflow.plan;

import com.aprovaflow.common.exception.BusinessRuleException;
import java.io.IOException;
import java.util.Locale;
import java.util.Set;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.io.MemoryUsageSetting;
import org.apache.pdfbox.io.RandomAccessReadBuffer;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

@Component
public class PdfEditalTextExtractor {

    static final long MAX_PDF_BYTES = 10L * 1024 * 1024;
    static final long STREAM_CACHE_MEMORY_BYTES = 20L * 1024 * 1024;
    static final int MAX_PAGES = 250;
    static final int MIN_READABLE_CHARS = 100;
    private static final byte[] PDF_MAGIC = new byte[] { '%', 'P', 'D', 'F', '-' };
    private static final Set<String> ALLOWED_CONTENT_TYPES = Set.of(
            "application/pdf",
            "application/x-pdf",
            "application/octet-stream");

    public String extractText(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BusinessRuleException("Envie um arquivo PDF não vazio para extrair o edital.");
        }
        if (file.getSize() > MAX_PDF_BYTES) {
            throw new BusinessRuleException("O arquivo PDF excede o limite máximo de 10 MB.");
        }

        validateMetadata(file);
        byte[] bytes = readBytes(file);
        if (bytes.length > MAX_PDF_BYTES) {
            throw new BusinessRuleException("O arquivo PDF excede o limite máximo de 10 MB.");
        }
        if (!hasPdfSignature(bytes)) {
            throw new BusinessRuleException("O arquivo enviado não é um PDF válido.");
        }

        try (RandomAccessReadBuffer buffer = new RandomAccessReadBuffer(bytes);
                PDDocument document = Loader.loadPDF(
                        buffer,
                        MemoryUsageSetting.setupMixed(STREAM_CACHE_MEMORY_BYTES).streamCache)) {
            if (document.isEncrypted()) {
                throw new BusinessRuleException(
                        "O arquivo PDF está criptografado ou protegido por senha. Envie um PDF desbloqueado ou cole o texto do edital.");
            }
            if (document.getNumberOfPages() <= 0) {
                throw new BusinessRuleException("O arquivo PDF não possui páginas.");
            }
            if (document.getNumberOfPages() > MAX_PAGES) {
                throw new BusinessRuleException(
                        "O arquivo PDF excede o limite de " + MAX_PAGES
                                + " páginas. Envie apenas as páginas do conteúdo programático ou cole o texto.");
            }
            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setSortByPosition(true);
            String extracted = stripper.getText(document);
            String normalized = normalizeExtractedText(extracted);
            if (countNonWhitespace(normalized) < MIN_READABLE_CHARS) {
                throw new BusinessRuleException(
                        "Não foi possível extrair texto legível deste PDF (possível PDF escaneado como imagem). Cole o texto do edital manualmente.");
            }
            return normalized;
        } catch (InvalidPasswordException ex) {
            throw new BusinessRuleException(
                    "O arquivo PDF está protegido por senha. Envie um PDF desbloqueado ou cole o texto do edital.");
        } catch (BusinessRuleException ex) {
            throw ex;
        } catch (IOException ex) {
            throw new BusinessRuleException("Não foi possível ler o arquivo PDF enviado. Verifique se o arquivo está íntegro.");
        }
    }

    static String normalizeExtractedText(String raw) {
        if (raw == null) {
            return "";
        }
        String unifiedLines = raw.replace("\r\n", "\n").replace('\r', '\n');
        return unifiedLines
                .replaceAll("[ \\t\\f]+", " ")
                .replaceAll(" *\\n *", "\n")
                .replaceAll("\\n{3,}", "\n\n")
                .trim();
    }

    static int countNonWhitespace(String text) {
        int count = 0;
        for (int i = 0; i < text.length(); i++) {
            if (!Character.isWhitespace(text.charAt(i))) {
                count++;
            }
        }
        return count;
    }

    private static void validateMetadata(MultipartFile file) {
        String contentType = file.getContentType();
        if (contentType != null && !contentType.isBlank()) {
            String normalizedType = contentType.split(";")[0].trim().toLowerCase(Locale.ROOT);
            if (!ALLOWED_CONTENT_TYPES.contains(normalizedType)) {
                throw new BusinessRuleException("Envie um arquivo no formato PDF (.pdf).");
            }
        }
        String filename = file.getOriginalFilename();
        if (filename != null && !filename.isBlank()
                && !filename.trim().toLowerCase(Locale.ROOT).endsWith(".pdf")) {
            throw new BusinessRuleException("O arquivo deve possuir extensão .pdf.");
        }
    }

    private static byte[] readBytes(MultipartFile file) {
        try {
            return file.getBytes();
        } catch (IOException ex) {
            throw new BusinessRuleException("Não foi possível ler os bytes do arquivo enviado.");
        }
    }

    private static boolean hasPdfSignature(byte[] bytes) {
        if (bytes.length < PDF_MAGIC.length) {
            return false;
        }
        int offset = 0;
        while (offset < Math.min(bytes.length, 32) && Character.isWhitespace(bytes[offset] & 0xFF)) {
            offset++;
        }
        if (bytes.length - offset < PDF_MAGIC.length) {
            return false;
        }
        for (int i = 0; i < PDF_MAGIC.length; i++) {
            if (bytes[offset + i] != PDF_MAGIC[i]) {
                return false;
            }
        }
        return true;
    }
}
