package com.aprovaflow.ai;

import com.aprovaflow.common.exception.BusinessRuleException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

public final class AiStructuredJsonSupport {

    private AiStructuredJsonSupport() {}

    public static JsonNode parseObject(
            ObjectMapper objectMapper,
            String rawJson,
            String invalidJsonMessage) {
        try {
            JsonNode root = objectMapper.readTree(stripMarkdownFence(rawJson));
            if (root == null || !root.isObject()) {
                throw new BusinessRuleException(invalidJsonMessage);
            }
            return root;
        } catch (IOException ex) {
            throw new BusinessRuleException(invalidJsonMessage);
        }
    }

    public static String stripMarkdownFence(String raw) {
        if (raw == null) {
            return "";
        }
        String trimmed = raw.trim();
        if (trimmed.startsWith("```")) {
            int firstNewline = trimmed.indexOf('\n');
            int lastFence = trimmed.lastIndexOf("```");
            if (firstNewline >= 0 && lastFence > firstNewline) {
                return trimmed.substring(firstNewline + 1, lastFence).trim();
            }
        }
        return trimmed;
    }

    public static String sanitizeBounded(String raw, int maxLength) {
        if (raw == null) {
            return null;
        }
        String collapsed = raw.trim().replaceAll("\\s+", " ");
        if (collapsed.isEmpty()) {
            return null;
        }
        return collapsed.length() > maxLength ? collapsed.substring(0, maxLength).trim() : collapsed;
    }

    public static String readOptionalBoundedText(JsonNode root, String field, int maxLength) {
        JsonNode node = root.path(field);
        return node.isTextual() ? sanitizeBounded(node.asText(), maxLength) : null;
    }

    public static String requireBoundedText(
            JsonNode root,
            String field,
            int maxLength,
            String missingMessage) {
        String value = readOptionalBoundedText(root, field, maxLength);
        if (value == null) {
            throw new BusinessRuleException(missingMessage);
        }
        return value;
    }

    public static List<String> readBoundedStringList(
            JsonNode arrayNode,
            int maxItems,
            int maxItemLength) {
        if (arrayNode == null || !arrayNode.isArray()) {
            return List.of();
        }
        List<String> items = new ArrayList<>();
        for (JsonNode entry : arrayNode) {
            if (!entry.isTextual()) {
                continue;
            }
            String bounded = sanitizeBounded(entry.asText(), maxItemLength);
            if (bounded != null) {
                items.add(bounded);
                if (items.size() >= maxItems) {
                    break;
                }
            }
        }
        return List.copyOf(items);
    }
}
