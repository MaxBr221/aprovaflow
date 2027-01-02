package com.aprovaflow.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
class RenderDeployContractTest {

    private static final Path REPO_ROOT = Path.of("..").toAbsolutePath().normalize();

    @Test
    void definesRenderBlueprintWithPostgresDockerBackendAndFreeStaticFrontend() throws IOException {
        Path renderYaml = REPO_ROOT.resolve("render.yaml");
        assertThat(renderYaml).exists();

        String content = Files.readString(renderYaml);
        assertThat(content)
                .contains("databases:")
                .contains("name: aprovaflow-db")
                .contains("name: aprovaflow-backend")
                .contains("runtime: docker")
                .contains("rootDir: backend")
                .contains("healthCheckPath: /actuator/health")
                .contains("value: prod")
                .contains("fromDatabase:")
                .contains("STRIPE_PRO_MONTHLY_PRICE_ID")
                .contains("STRIPE_PRO_ANNUAL_PRICE_ID")
                .contains("SUPPORT_TO_EMAIL")
                .contains("name: aprovaflow-frontend")
                .contains("runtime: static")
                .contains("rootDir: frontend")
                .contains("staticPublishPath: dist")
                .contains("source: /*")
                .contains("destination: /index.html");
    }

    @Test
    void definesRenderDatabaseUrlEntrypointAndSpaFallbackFiles() throws IOException {
        Path entrypoint = REPO_ROOT.resolve("backend/docker-entrypoint.sh");
        Path dockerfile = REPO_ROOT.resolve("backend/Dockerfile");
        Path spaRedirects = REPO_ROOT.resolve("frontend/public/_redirects");
        Path rootEnvExample = REPO_ROOT.resolve(".env.example");
        Path frontendEnvExample = REPO_ROOT.resolve("frontend/.env.example");

        assertThat(entrypoint).exists();
        assertThat(spaRedirects).exists();

        String entrypointContent = Files.readString(entrypoint);
        assertThat(entrypointContent)
                .contains("DATABASE_URL")
                .contains("jdbc:postgresql://")
                .contains("exec java");

        assertThat(Files.readString(dockerfile)).contains("docker-entrypoint.sh");
        assertThat(Files.readString(spaRedirects)).contains("/* /index.html 200");
        assertThat(Files.readString(rootEnvExample))
                .contains("STRIPE_PRO_MONTHLY_PRICE_ID")
                .contains("STRIPE_PRO_ANNUAL_PRICE_ID")
                .contains("SUPPORT_TO_EMAIL");
        assertThat(Files.readString(frontendEnvExample)).contains("VITE_SUPPORT_EMAIL");
    }
}
