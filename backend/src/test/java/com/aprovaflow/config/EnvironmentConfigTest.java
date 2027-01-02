package com.aprovaflow.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.PropertySource;
import org.springframework.core.io.ClassPathResource;

@Tag("unit")
class EnvironmentConfigTest {

    @Test
    void applicationYmlRequiresDatasourceEnvVarsWithoutDefaultsAndUsesDotenvToggle() throws Exception {
        YamlPropertySourceLoader loader = new YamlPropertySourceLoader();
        List<PropertySource<?>> sources = loader.load(
                "application.yml",
                new ClassPathResource("application.yml"));

        assertThat(sources).isNotEmpty();
        PropertySource<?> primary = sources.getFirst();

        assertThat(primary.getProperty("spring.config.import"))
                .isEqualTo("${APROVAFLOW_DOTENV_IMPORT:optional:file:../.env[.properties],optional:file:.env[.properties]}");
        assertThat(primary.getProperty("spring.datasource.url")).isEqualTo("${DB_URL}");
        assertThat(primary.getProperty("spring.datasource.username")).isEqualTo("${DB_USERNAME}");
        assertThat(primary.getProperty("spring.datasource.password")).isEqualTo("${DB_PASSWORD}");
        assertThat(primary.getProperty("spring.jpa.open-in-view")).isEqualTo(false);
        assertThat(primary.getProperty("spring.jpa.hibernate.ddl-auto")).isEqualTo("validate");
    }

    @Test
    void applicationDevProfileLoadsSafeDevelopmentDefaults() {
        Map<String, Object> props = Map.of(
                "APROVAFLOW_DOTENV_IMPORT", "optional:classpath:non-existent.properties",
                "DB_URL", "jdbc:postgresql://localhost:5436/aprovaflow",
                "DB_USERNAME", "aprovaflow",
                "DB_PASSWORD", "test-only",
                "spring.autoconfigure.exclude",
                "org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration,"
                        + "org.springframework.boot.autoconfigure.orm.jpa.HibernateJpaAutoConfiguration");

        try (ConfigurableApplicationContext context = new SpringApplicationBuilder(ConfigStub.class)
                .web(WebApplicationType.NONE)
                .profiles("dev")
                .properties(props)
                .run()) {
            assertThat(context.getEnvironment().getProperty("logging.level.com.aprovaflow"))
                    .isEqualTo("DEBUG");
            assertThat(context.getEnvironment().getProperty("server.port", Integer.class))
                    .isEqualTo(8080);
        }
    }

    @Test
    void applicationDevYmlExistsOnClasspath() {
        assertThat(new ClassPathResource("application-dev.yml").exists()).isTrue();
    }

    @Test
    void applicationProdYmlExistsAndEnablesSafeProxyAndClosedOpenApiDefaults() {
        assertThat(new ClassPathResource("application-prod.yml").exists()).isTrue();

        Map<String, Object> props = Map.of(
                "APROVAFLOW_DOTENV_IMPORT", "optional:classpath:non-existent.properties",
                "DB_URL", "jdbc:postgresql://postgres:5432/aprovaflow",
                "DB_USERNAME", "aprovaflow",
                "DB_PASSWORD", "test-only",
                "spring.autoconfigure.exclude",
                "org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration,"
                        + "org.springframework.boot.autoconfigure.orm.jpa.HibernateJpaAutoConfiguration");

        try (ConfigurableApplicationContext context = new SpringApplicationBuilder(ConfigStub.class)
                .web(WebApplicationType.NONE)
                .profiles("prod")
                .properties(props)
                .run()) {
            assertThat(context.getEnvironment().getProperty("server.forward-headers-strategy"))
                    .isEqualTo("framework");
            assertThat(context.getEnvironment().getProperty(
                    "aprovaflow.security.rate-limit.trust-proxy-headers", Boolean.class))
                    .isTrue();
            assertThat(context.getEnvironment().getProperty("springdoc.api-docs.enabled", Boolean.class))
                    .isFalse();
            assertThat(context.getEnvironment().getProperty("springdoc.swagger-ui.enabled", Boolean.class))
                    .isFalse();
            assertThat(context.getEnvironment().getProperty("logging.level.com.aprovaflow"))
                    .isEqualTo("INFO");
        }
    }

    @Test
    void applicationFailsClosedWhenDatabaseEnvVarsAreMissing() {
        assertThatThrownBy(() -> new SpringApplicationBuilder(ConfigStub.class)
                .web(WebApplicationType.NONE)
                .properties("APROVAFLOW_DOTENV_IMPORT=optional:classpath:non-existent.properties")
                .run())
                .hasRootCauseInstanceOf(IllegalArgumentException.class)
                .hasRootCauseMessage("'url' must start with \"jdbc\"");
    }

    @org.springframework.boot.autoconfigure.EnableAutoConfiguration
    static class ConfigStub {}
}
