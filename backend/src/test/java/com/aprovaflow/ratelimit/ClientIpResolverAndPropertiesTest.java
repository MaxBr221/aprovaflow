package com.aprovaflow.ratelimit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

@Tag("unit")
class ClientIpResolverAndPropertiesTest {

    @Test
    void ignoresForwardedHeadersWhenProxyNotTrusted() {
        ClientIpResolver resolver = new ClientIpResolver(false);
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("198.51.100.7");
        request.addHeader("X-Forwarded-For", "203.0.113.99");
        request.addHeader("Forwarded", "for=203.0.113.88");

        assertThat(resolver.resolve(request)).isEqualTo("198.51.100.7");
    }

    @Test
    void extractsValidIpWhenProxyTrustedAndRejectsSpoofedOrInvalidValues() {
        ClientIpResolver resolver = new ClientIpResolver(true);

        MockHttpServletRequest xffRequest = new MockHttpServletRequest();
        xffRequest.setRemoteAddr("10.0.0.2");
        xffRequest.addHeader("X-Forwarded-For", "203.0.113.9, 10.0.0.1");
        assertThat(resolver.resolve(xffRequest)).isEqualTo("203.0.113.9");

        MockHttpServletRequest ipv6Forwarded = new MockHttpServletRequest();
        ipv6Forwarded.setRemoteAddr("10.0.0.2");
        ipv6Forwarded.addHeader("Forwarded", "for=\"[2001:db8::1]:8443\";proto=https");
        assertThat(resolver.resolve(ipv6Forwarded)).isEqualTo("2001:db8::1");

        MockHttpServletRequest ipv4MappedIpv6 = new MockHttpServletRequest();
        ipv4MappedIpv6.setRemoteAddr("10.0.0.2");
        ipv4MappedIpv6.addHeader("X-Forwarded-For", "::ffff:192.0.2.1");
        assertThat(resolver.resolve(ipv4MappedIpv6)).isEqualTo("::ffff:192.0.2.1");

        for (String malformed : new String[] {
            "evil.attacker.example, 1.2.3.4",
            "::::",
            "1:2:3:4:5:6:7:8:9",
            "gggg::1"
        }) {
            MockHttpServletRequest invalidHeader = new MockHttpServletRequest();
            invalidHeader.setRemoteAddr("198.51.100.7");
            invalidHeader.addHeader("X-Forwarded-For", malformed);
            assertThat(resolver.resolve(invalidHeader)).isEqualTo("198.51.100.7");
        }
    }

    @Test
    void validatesRateLimitPropertiesFailClosed() {
        RateLimitRule validRule = new RateLimitRule(5, Duration.ofMinutes(1));
        RateLimitProperties valid = new RateLimitProperties(
                true, false, 10000, validRule, validRule, validRule, validRule, validRule);
        assertThat(valid.enabled()).isTrue();
        assertThat(valid.trustProxyHeaders()).isFalse();

        assertThatThrownBy(() -> new RateLimitProperties(
                        true, false, 0, validRule, validRule, validRule, validRule, validRule))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("maxBuckets");

        assertThatThrownBy(() -> new RateLimitProperties(
                        true, false, 1000, null, validRule, validRule, validRule, validRule))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
