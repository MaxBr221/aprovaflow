import type { AxiosAdapter, InternalAxiosRequestConfig } from "axios";
import { render, screen } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { beforeEach, describe, expect, it } from "vitest";
import App from "@/App";
import { AuthProvider } from "@/auth/AuthContext";
import { apiClient, setStoredAccessToken } from "@/lib/api";

const SAMPLE_USER = {
  id: "11111111-1111-1111-1111-111111111111",
  name: "Maria Concurseira",
  email: "maria@example.com",
  authProvider: "LOCAL" as const,
  planType: "FREE" as const,
  weeklyGoalMinutes: 600,
  currentStreakDays: 3,
  lastStudyDate: "2026-12-28",
  createdAt: "2026-12-26T12:00:00Z",
};

function installPendingDataMock() {
  const adapter: AxiosAdapter = async (config: InternalAxiosRequestConfig) => {
    const method = (config.method ?? "get").toUpperCase();
    const url = config.url ?? "";

    if (method === "GET" && url === "/api/v1/auth/me") {
      return {
        data: SAMPLE_USER,
        status: 200,
        statusText: "OK",
        headers: {},
        config,
      };
    }

    // Mantém endpoints de dados pendentes até abortar para observar o estado de carregamento
    return await new Promise((_, reject) => {
      const signal = config.signal;
      if (signal && typeof signal.addEventListener === "function") {
        signal.addEventListener("abort", () => {
          reject(new Error("aborted"));
        });
      }
    });
  };

  apiClient.defaults.adapter = adapter;
}

describe("Skeletons de carregamento nas 5 telas principais (DAS-05)", () => {
  beforeEach(() => {
    localStorage.clear();
    installPendingDataMock();
    setStoredAccessToken("valid-jwt");
  });

  it.each([
    { route: "/", expectedLabel: /carregando painel de hoje/i },
    { route: "/editais", expectedLabel: /carregando editais/i },
    { route: "/foco", expectedLabel: /carregando cronômetro e tópicos/i },
    { route: "/revisoes", expectedLabel: /carregando agenda de revisões/i },
    { route: "/desempenho", expectedLabel: /carregando métricas de desempenho/i },
  ])(
    "exibe skeleton acessível (role=status + animate-pulse) durante carregamento em $route",
    async ({ route, expectedLabel }) => {
      const { unmount } = render(
        <MemoryRouter initialEntries={[route]}>
          <AuthProvider googleClientId="test-client-id">
            <App />
          </AuthProvider>
        </MemoryRouter>,
      );

      const statusRegion = await screen.findByRole("status", { name: expectedLabel });
      expect(statusRegion).toBeInTheDocument();
      expect(statusRegion.querySelector(".animate-pulse")).not.toBeNull();

      unmount();
    },
    15000,
  );
});
