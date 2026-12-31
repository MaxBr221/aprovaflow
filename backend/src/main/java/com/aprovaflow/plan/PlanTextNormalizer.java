package com.aprovaflow.plan;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

final class PlanTextNormalizer {

    private static final Pattern DIACRITICS_PATTERN = Pattern.compile("\\p{M}+");
    private static final Pattern WHITESPACE_PATTERN = Pattern.compile("\\s+");

    private PlanTextNormalizer() {}

    static String comparisonKey(String rawName) {
        if (rawName == null) {
            return "";
        }
        String decomposed = Normalizer.normalize(rawName.trim(), Normalizer.Form.NFD);
        String withoutDiacritics = DIACRITICS_PATTERN.matcher(decomposed).replaceAll("");
        String collapsed = WHITESPACE_PATTERN.matcher(withoutDiacritics).replaceAll(" ").trim();
        return collapsed.toLowerCase(Locale.ROOT);
    }
}
