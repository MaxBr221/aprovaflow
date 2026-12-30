package com.aprovaflow.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
class CorsPropertiesTest {

    @Test
    void parsesNormalizesAndDeduplicatesValidHttpAndHttpsOrigins() {
        CorsProperties props = CorsProperties.of(
                " http://localhost:5173/ , http://127.0.0.1:5173 , https://app.aprovaflow.com.br , http://localhost:5173 ");

        assertThat(props.allowedOrigins()).containsExactly(
                "http://localhost:5173",
                "http://127.0.0.1:5173",
                "https://app.aprovaflow.com.br");
    }

    @Test
    void treatsNullOrEmptyOriginsAsFailClosedEmptyList() {
        assertThat(new CorsProperties(null).allowedOrigins()).isEmpty();
        assertThat(new CorsProperties(List.of("", "   ")).allowedOrigins()).isEmpty();
        assertThat(CorsProperties.of("   ").allowedOrigins()).isEmpty();
    }

    @Test
    void rejectsWildcardOrigins() {
        assertThatThrownBy(() -> CorsProperties.of("*"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> CorsProperties.of("http://localhost:5173, *"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> CorsProperties.of("https://*.aprovaflow.com.br"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rejectsMalformedNonHttpOrNonOriginUrls() {
        assertThatThrownBy(() -> CorsProperties.of("nao-e-url"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> CorsProperties.of("ftp://localhost:5173"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> CorsProperties.of("http://localhost:5173/subpath"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> CorsProperties.of("http://user:pass@localhost:5173"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> CorsProperties.of("http://localhost:5173?foo=bar"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> CorsProperties.of("http://localhost:5173#hash"))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
