package com.aprovaflow.common;

import com.aprovaflow.common.exception.BusinessRuleException;
import java.net.URI;
import java.util.Locale;

public final class HttpUrlNormalizer {

    private HttpUrlNormalizer() {}

    public static String normalizeOptionalHttpUrl(String rawUrl, int maxLength, String fieldLabel) {
        if (rawUrl == null) {
            return null;
        }
        String trimmed = rawUrl.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        if (trimmed.length() > maxLength) {
            throw new BusinessRuleException(
                    fieldLabel + " deve ter no máximo " + maxLength + " caracteres.");
        }
        for (int i = 0; i < trimmed.length(); i++) {
            char ch = trimmed.charAt(i);
            if (ch <= 0x1F || ch == 0x7F) {
                throw new BusinessRuleException(fieldLabel + " é inválida.");
            }
        }
        final URI uri;
        try {
            uri = URI.create(trimmed);
        } catch (IllegalArgumentException ex) {
            throw new BusinessRuleException(fieldLabel + " deve ser uma URL válida.");
        }
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        if (!"http".equals(scheme) && !"https".equals(scheme)) {
            throw new BusinessRuleException(fieldLabel + " deve usar HTTP ou HTTPS.");
        }
        if (uri.getHost() == null || uri.getHost().isBlank()) {
            throw new BusinessRuleException(fieldLabel + " deve informar um domínio válido.");
        }
        return trimmed;
    }
}
