package com.aprovaflow.admin;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "aprovaflow.admin")
public record AdminProperties(List<String> emails) {

    public Set<String> normalizedEmails() {
        if (emails == null || emails.isEmpty()) {
            return Set.of();
        }
        Set<String> normalized = new LinkedHashSet<>();
        for (String entry : emails) {
            if (entry == null) {
                continue;
            }
            for (String token : entry.split(",")) {
                String cleaned = token.trim().toLowerCase(Locale.ROOT);
                if (!cleaned.isEmpty()) {
                    normalized.add(cleaned);
                }
            }
        }
        return Collections.unmodifiableSet(normalized);
    }

    public boolean isAdminEmail(String email) {
        if (email == null || email.isBlank()) {
            return false;
        }
        Set<String> allowlist = normalizedEmails();
        if (allowlist.isEmpty()) {
            return false;
        }
        return allowlist.contains(email.trim().toLowerCase(Locale.ROOT));
    }
}
