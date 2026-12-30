package com.aprovaflow.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
class DockerSetupContractTest {

    private static final Path REPO_ROOT = Path.of("..").toAbsolutePath().normalize();

    @Test
    void definesFailClosedDockerComposeWithPostgresBackendAndFrontendServices() throws IOException {
        Path composeFile = REPO_ROOT.resolve("docker-compose.yml");
        assertThat(composeFile).exists();

        String content = Files.readString(composeFile);
        assertThat(content)
                .contains("postgres:16-alpine")
                .contains("${POSTGRES_PORT:-5437}:5432")
                .contains("${FRONTEND_PORT:-5173}:8080")
                .contains("${SERVER_PORT:-8080}:8080")
                .contains("DB_PASSWORD:?")
                .contains("JWT_SECRET:?")
                .doesNotContain("change-me");
    }

    @Test
    void definesMultiStageNonRootDockerfilesDockerignoresAndSpaNginxConfig() throws IOException {
        Path backendDockerfile = REPO_ROOT.resolve("backend/Dockerfile");
        Path backendIgnore = REPO_ROOT.resolve("backend/.dockerignore");
        Path frontendDockerfile = REPO_ROOT.resolve("frontend/Dockerfile");
        Path frontendIgnore = REPO_ROOT.resolve("frontend/.dockerignore");
        Path nginxConf = REPO_ROOT.resolve("frontend/nginx.conf");

        assertThat(backendDockerfile).exists();
        assertThat(backendIgnore).exists();
        assertThat(frontendDockerfile).exists();
        assertThat(frontendIgnore).exists();
        assertThat(nginxConf).exists();

        String backendContent = Files.readString(backendDockerfile);
        assertThat(backendContent)
                .contains("eclipse-temurin:21-jdk-alpine")
                .contains("eclipse-temurin:21-jre-alpine")
                .contains("USER appuser");

        String frontendContent = Files.readString(frontendDockerfile);
        assertThat(frontendContent)
                .contains("node:22-alpine")
                .contains("nginxinc/nginx-unprivileged:1.27-alpine")
                .contains("USER nginx")
                .contains("VITE_API_BASE_URL");

        String nginxContent = Files.readString(nginxConf);
        assertThat(nginxContent).contains("try_files $uri $uri/ /index.html;");
    }
}
