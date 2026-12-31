package com.aprovaflow.ratelimit;

import jakarta.servlet.http.HttpServletRequest;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class ClientIpResolver {

    private static final int MAX_IP_LENGTH = 45;
    private static final Pattern IPV4_PATTERN = Pattern.compile(
            "^(?:25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)(?:\\.(?:25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)){3}$");
    private static final Pattern HEX_GROUP_PATTERN = Pattern.compile("^[0-9a-fA-F]{1,4}$");
    private static final Pattern FORWARDED_FOR_PATTERN =
            Pattern.compile("(?i)\\bfor=(\"[^\"]+\"|[^;,\\s]+)");

    private final boolean trustProxyHeaders;

    public ClientIpResolver(boolean trustProxyHeaders) {
        this.trustProxyHeaders = trustProxyHeaders;
    }

    public String resolve(HttpServletRequest request) {
        String remoteAddr = sanitizeOrFallback(request.getRemoteAddr());
        if (!trustProxyHeaders) {
            return remoteAddr;
        }

        String xForwardedFor = request.getHeader("X-Forwarded-For");
        if (xForwardedFor != null && !xForwardedFor.isBlank()) {
            String first = xForwardedFor.split(",")[0].trim();
            String normalized = normalizeIpLiteral(first);
            if (normalized != null) {
                return normalized;
            }
            return remoteAddr;
        }

        String forwarded = request.getHeader("Forwarded");
        if (forwarded != null && !forwarded.isBlank()) {
            Matcher matcher = FORWARDED_FOR_PATTERN.matcher(forwarded);
            if (matcher.find()) {
                String normalized = normalizeIpLiteral(matcher.group(1));
                if (normalized != null) {
                    return normalized;
                }
            }
        }

        return remoteAddr;
    }

    private static String sanitizeOrFallback(String rawRemoteAddr) {
        if (rawRemoteAddr == null || rawRemoteAddr.isBlank()) {
            return "unknown";
        }
        String normalized = normalizeIpLiteral(rawRemoteAddr);
        return normalized != null ? normalized : rawRemoteAddr.trim();
    }

    private static String normalizeIpLiteral(String rawCandidate) {
        if (rawCandidate == null) {
            return null;
        }
        String value = rawCandidate.trim();
        if (value.startsWith("\"") && value.endsWith("\"") && value.length() >= 2) {
            value = value.substring(1, value.length() - 1).trim();
        }
        if (value.startsWith("[")) {
            int closingBracket = value.indexOf(']');
            if (closingBracket <= 1) {
                return null;
            }
            value = value.substring(1, closingBracket);
        } else {
            int firstColon = value.indexOf(':');
            int lastColon = value.lastIndexOf(':');
            if (firstColon > 0 && firstColon == lastColon && value.indexOf('.') >= 0) {
                value = value.substring(0, firstColon);
            }
        }

        if (value.isEmpty() || value.length() > MAX_IP_LENGTH) {
            return null;
        }
        if (IPV4_PATTERN.matcher(value).matches()) {
            return value;
        }
        if (isValidIpv6Literal(value)) {
            return value.toLowerCase(Locale.ROOT);
        }
        return null;
    }

    private static boolean isValidIpv6Literal(String candidate) {
        int zoneIndex = candidate.indexOf('%');
        String address = zoneIndex >= 0 ? candidate.substring(0, zoneIndex) : candidate;
        if (address.isEmpty() || !address.contains(":")) {
            return false;
        }

        String ipv6Part = address;
        int expectedMaxGroups = 8;
        if (address.contains(".")) {
            int lastColon = address.lastIndexOf(':');
            if (lastColon < 0) {
                return false;
            }
            String trailingIpv4 = address.substring(lastColon + 1);
            if (!IPV4_PATTERN.matcher(trailingIpv4).matches()) {
                return false;
            }
            ipv6Part = address.substring(0, lastColon);
            if (ipv6Part.endsWith(":")) {
                ipv6Part = ipv6Part + "0"; // preserva :: antes do IPv4-mapped (ex.: ::ffff:192.0.2.1 -> :0)
                if (!address.substring(0, lastColon).endsWith("::")) {
                    return false;
                }
            }
            expectedMaxGroups = 6;
        }

        int doubleColonIndex = ipv6Part.indexOf("::");
        if (doubleColonIndex >= 0) {
            if (ipv6Part.indexOf("::", doubleColonIndex + 2) >= 0) {
                return false;
            }
            String left = ipv6Part.substring(0, doubleColonIndex);
            String right = ipv6Part.substring(doubleColonIndex + 2);
            int leftCount = countValidHexGroups(left, true);
            int rightCount = countValidHexGroups(right, true);
            if (leftCount < 0 || rightCount < 0) {
                return false;
            }
            int totalGroups = leftCount + rightCount;
            if (address.contains(".") && address.substring(0, address.lastIndexOf(':')).endsWith("::")) {
                // ex.: "::192.0.2.1" virou "::0" no ajuste acima (1 grupo sintetizado)
                return totalGroups <= expectedMaxGroups;
            }
            return totalGroups < expectedMaxGroups;
        }

        int count = countValidHexGroups(ipv6Part, false);
        return count == expectedMaxGroups;
    }

    private static int countValidHexGroups(String part, boolean allowEmpty) {
        if (part.isEmpty()) {
            return allowEmpty ? 0 : -1;
        }
        String[] segments = part.split(":", -1);
        for (String segment : segments) {
            if (!HEX_GROUP_PATTERN.matcher(segment).matches()) {
                return -1;
            }
        }
        return segments.length;
    }
}
