import type { AxiosAdapter, InternalAxiosRequestConfig } from "axios";
import { AxiosError, AxiosHeaders } from "axios";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { beforeEach, describe, expect, it, vi } from "vitest";
import App from "@/App";
import { AuthProvider } from "@/auth/AuthContext";
import { sanitizeReturnTo } from "@/auth/safeRedirect";
import { apiClient, getStoredAccessToken, setStoredAccessToken } from "@/lib/api";

const SAMPLE_USER = {
  id: "11111111-1111-1111-1111-111111111111",
  name: "Maria Concurseira",
  email: "maria@example.com",
  authProvider: "LOCAL" as const,
  planType: "FREE" as const,
  weeklyGoalMinutes: 600,
  currentStreakDays: 3,
  lastStudyDate: "2026-12-26",
  createdAt: "2026-12-26T12:00:00Z",
};

function installMockBackend(
  handler: (req: {
    method: string;
    url: string;
    body: unknown;
    authorization?: string;
  }) => { status: number; data: unknown },
) {
  const adapter: AxiosAdapter = async (config: InternalAxiosRequestConfig) => {
    const method = (config.method ?? "get").toUpperCase();
    const url = config.url ?? "";
    const body = typeof config.data === "string" ? JSON.parse(config.data) : config.data;
    const authorization = AxiosHeaders.from(config.headers).get("Authorization")?.toString();

    const result = handler({ method, url, body, authorization });
    if (result.status >= 400) {
      throw new AxiosError("HTTP error", "ERR_BAD_REQUEST", config, null, {
        data: result.data,
        status: result.status,
        statusText: "Error",
        headers: {},
        config,
      });
    }
    return {
      data: result.data,
      status: result.status,
      statusText: "OK",
      headers: {},
      config,
    };
  };
  apiClient.defaults.adapter = adapter;
}

function renderApp(
  initialRoute = "/",
  options?: {
    googleClientId?: string | null;
    googleTokenProvider?: (clientId: string) => Promise<string>;
  },
) {
  return render(
    <MemoryRouter initialEntries={[initialRoute]}>
      <AuthProvider
        googleClientId={options?.googleClientId ?? "test-google-client-id"}
        googleTokenProvider={options?.googleTokenProvider}
      >
        <App />
      </AuthProvider>
    </MemoryRouter>,
  );
}

describe("Proteção de rotas e fluxos de autenticação (AUT-07)", () => {
  beforeEach(() => {
    localStorage.clear();
  });

  it("bloqueia as rotas privadas para visitantes, redirecionando para /login com botão Entrar com Google", async () => {
    const privateRoutes = ["/editais", "/foco", "/revisoes", "/desempenho", "/planos"];

    for (const route of privateRoutes) {
      const { unmount } = renderApp(route);

      expect(await screen.findByRole("heading", { name: /entrar no aprovaflow/i })).toBeInTheDocument();
      expect(screen.getByRole("button", { name: /entrar com google/i })).toBeInTheDocument();
      unmount();
    }
  });

  it("autentica via login local, persiste JWT e restaura a rota privada solicitada com navegação e logout", async () => {
    installMockBackend(({ method, url, body }) => {
      if (method === "POST" && url === "/api/v1/auth/login") {
        const payload = body as { email: string; password: string };
        if (payload.email === "maria@example.com" && payload.password === "SenhaForte123") {
          return {
            status: 200,
            data: {
              accessToken: "jwt-local-valido",
              tokenType: "Bearer",
              expiresIn: 3600,
              user: SAMPLE_USER,
            },
          };
        }
        return {
          status: 401,
          data: { status: 401, title: "Não autorizado", detail: "Credenciais inválidas." },
        };
      }
      return { status: 404, data: {} };
    });

    renderApp("/revisoes");

    expect(await screen.findByRole("heading", { name: /entrar no aprovaflow/i })).toBeInTheDocument();

    fireEvent.change(screen.getByLabelText(/e-mail/i), {
      target: { value: "maria@example.com" },
    });
    fireEvent.change(screen.getByLabelText(/senha/i), {
      target: { value: "SenhaErrada" },
    });
    fireEvent.click(screen.getByRole("button", { name: /^entrar$/i }));

    expect(await screen.findByRole("alert")).toHaveTextContent("Credenciais inválidas.");

    fireEvent.change(screen.getByLabelText(/senha/i), {
      target: { value: "SenhaForte123" },
    });
    fireEvent.click(screen.getByRole("button", { name: /^entrar$/i }));

    // Redireciona de volta para a rota privada originalmente solicitada (/revisoes)
    expect(
      await screen.findByRole("heading", { name: /revisões inteligentes/i }),
    ).toBeInTheDocument();
    expect(getStoredAccessToken()).toBe("jwt-local-valido");
    expect(screen.getByText(/maria concurseira/i)).toBeInTheDocument();

    // Navega pelas demais 4 telas privadas
    fireEvent.click(screen.getByRole("link", { name: /^hoje$/i }));
    expect(await screen.findByRole("heading", { name: /^hoje$/i })).toBeInTheDocument();

    fireEvent.click(screen.getByRole("link", { name: /editais/i }));
    expect(
      await screen.findByRole("heading", { name: /meus editais e ciclo/i }),
    ).toBeInTheDocument();

    fireEvent.click(screen.getByRole("link", { name: /foco/i }));
    expect(
      await screen.findByRole("heading", { name: /foco \/ cronômetro/i }),
    ).toBeInTheDocument();

    fireEvent.click(screen.getByRole("link", { name: /desempenho/i }));
    expect(await screen.findByRole("heading", { name: /^desempenho$/i })).toBeInTheDocument();

    // Logout limpa sessão e retorna para /login
    fireEvent.click(screen.getByRole("button", { name: /sair/i }));
    expect(await screen.findByRole("heading", { name: /entrar no aprovaflow/i })).toBeInTheDocument();
    expect(getStoredAccessToken()).toBeNull();
  });

  it("cadastra em /register e autentica automaticamente levando para a tela Hoje", async () => {
    const calls: string[] = [];
    installMockBackend(({ method, url }) => {
      if (url.startsWith("/api/v1/auth/")) {
        calls.push(`${method} ${url}`);
      }
      if (method === "POST" && url === "/api/v1/auth/register") {
        return {
          status: 201,
          data: {
            id: SAMPLE_USER.id,
            name: SAMPLE_USER.name,
            email: SAMPLE_USER.email,
            authProvider: "LOCAL",
            planType: "FREE",
            weeklyGoalMinutes: 600,
            currentStreakDays: 0,
            createdAt: SAMPLE_USER.createdAt,
          },
        };
      }
      if (method === "POST" && url === "/api/v1/auth/login") {
        return {
          status: 200,
          data: {
            accessToken: "jwt-pos-cadastro",
            tokenType: "Bearer",
            expiresIn: 3600,
            user: SAMPLE_USER,
          },
        };
      }
      return { status: 404, data: {} };
    });

    renderApp("/register");

    expect(await screen.findByRole("heading", { name: /criar conta/i })).toBeInTheDocument();
    expect(screen.getByRole("button", { name: /entrar com google/i })).toBeInTheDocument();

    fireEvent.change(screen.getByLabelText(/nome/i), {
      target: { value: "Maria Concurseira" },
    });
    fireEvent.change(screen.getByLabelText(/e-mail/i), {
      target: { value: "maria@example.com" },
    });
    fireEvent.change(screen.getByLabelText(/senha/i), {
      target: { value: "SenhaForte123" },
    });
    fireEvent.click(screen.getByRole("button", { name: /^criar conta$/i }));

    expect(await screen.findByRole("heading", { name: /^hoje$/i })).toBeInTheDocument();
    expect(calls).toEqual(["POST /api/v1/auth/register", "POST /api/v1/auth/login"]);
    expect(getStoredAccessToken()).toBe("jwt-pos-cadastro");
  });

  it("autentica com o botão Entrar com Google enviando idToken para POST /api/v1/auth/google", async () => {
    const googleTokenProvider = vi.fn().mockResolvedValue("google-id-token-xyz");
    let receivedIdToken: string | undefined;

    installMockBackend(({ method, url, body }) => {
      if (method === "POST" && url === "/api/v1/auth/google") {
        receivedIdToken = (body as { idToken: string }).idToken;
        return {
          status: 200,
          data: {
            accessToken: "jwt-google-session",
            tokenType: "Bearer",
            expiresIn: 3600,
            user: { ...SAMPLE_USER, authProvider: "GOOGLE" },
          },
        };
      }
      return { status: 404, data: {} };
    });

    renderApp("/login", {
      googleClientId: "my-google-client.apps.googleusercontent.com",
      googleTokenProvider,
    });

    fireEvent.click(await screen.findByRole("button", { name: /entrar com google/i }));

    expect(await screen.findByRole("heading", { name: /^hoje$/i })).toBeInTheDocument();
    expect(googleTokenProvider).toHaveBeenCalledWith("my-google-client.apps.googleusercontent.com");
    expect(receivedIdToken).toBe("google-id-token-xyz");
    expect(getStoredAccessToken()).toBe("jwt-google-session");
  });

  it("revalida token salvo no boot via GET /api/v1/auth/me e falha fechado (401 -> limpa token e redireciona)", async () => {
    setStoredAccessToken("token-expirado");

    installMockBackend(({ method, url, authorization }) => {
      if (method === "GET" && url === "/api/v1/auth/me") {
        expect(authorization).toBe("Bearer token-expirado");
        return {
          status: 401,
          data: { status: 401, title: "Não autorizado", detail: "Sessão expirada." },
        };
      }
      return { status: 404, data: {} };
    });

    renderApp("/editais");

    await waitFor(() => {
      expect(getStoredAccessToken()).toBeNull();
    });
    expect(await screen.findByRole("heading", { name: /entrar no aprovaflow/i })).toBeInTheDocument();
  });

  it("bloqueia tentativas de open-redirect na sanitização de rota de retorno", () => {
    expect(sanitizeReturnTo("/foco?topicId=123")).toBe("/foco?topicId=123");
    expect(sanitizeReturnTo("//evil.example.com")).toBe("/");
    expect(sanitizeReturnTo("/\\evil.example.com")).toBe("/");
    expect(sanitizeReturnTo("https://evil.example.com")).toBe("/");
    expect(sanitizeReturnTo("/login")).toBe("/");
    expect(sanitizeReturnTo("/register")).toBe("/");
    expect(sanitizeReturnTo(null)).toBe("/");
  });
});
