import type { AxiosAdapter, InternalAxiosRequestConfig } from "axios";
import { AxiosError, AxiosHeaders } from "axios";
import { beforeEach, describe, expect, it, vi } from "vitest";
import {
  clearStoredAccessToken,
  createApiClient,
  extractApiErrorMessage,
  getStoredAccessToken,
  onUnauthorized,
  setStoredAccessToken,
} from "./api";

function buildMockAdapter(
  handler: (config: InternalAxiosRequestConfig) => {
    status: number;
    data: unknown;
    headers?: Record<string, string>;
  },
): AxiosAdapter {
  return async (config) => {
    const result = handler(config);
    if (result.status >= 400) {
      const response = {
        data: result.data,
        status: result.status,
        statusText: "Error",
        headers: result.headers ?? {},
        config,
      };
      throw new AxiosError("Request failed", "ERR_BAD_REQUEST", config, null, response);
    }
    return {
      data: result.data,
      status: result.status,
      statusText: "OK",
      headers: {},
      config,
    };
  };
}

describe("api client interceptors & storage", () => {
  beforeEach(() => {
    localStorage.clear();
  });

  it("anexa Authorization Bearer em rotas protegidas e omite nas rotas públicas de auth", async () => {
    setStoredAccessToken("jwt-token-123");
    const seenHeaders: Record<string, string | undefined> = {};

    const client = createApiClient("http://localhost:8080");
    client.defaults.adapter = buildMockAdapter((config) => {
      const headers = AxiosHeaders.from(config.headers);
      seenHeaders[config.url ?? ""] = headers.get("Authorization")?.toString();
      return { status: 200, data: { ok: true } };
    });

    await client.get("/api/v1/auth/me");
    await client.get("/api/v1/plans");
    await client.post("/api/v1/auth/login", { email: "a@b.com", password: "123" });
    await client.post("/api/v1/auth/register", { name: "A", email: "a@b.com", password: "123" });
    await client.post("/api/v1/auth/google", { idToken: "g-token" });

    expect(seenHeaders["/api/v1/auth/me"]).toBe("Bearer jwt-token-123");
    expect(seenHeaders["/api/v1/plans"]).toBe("Bearer jwt-token-123");
    expect(seenHeaders["/api/v1/auth/login"]).toBeUndefined();
    expect(seenHeaders["/api/v1/auth/register"]).toBeUndefined();
    expect(seenHeaders["/api/v1/auth/google"]).toBeUndefined();
  });

  it("preserva FormData intacto e substitui Content-Type application/json por multipart/form-data", async () => {
    setStoredAccessToken("jwt-upload-123");
    let capturedContentType: unknown = null;
    let capturedAuth: unknown = null;
    let capturedData: unknown = null;

    const client = createApiClient("http://localhost:8080");
    client.defaults.adapter = buildMockAdapter((config) => {
      const headers = AxiosHeaders.from(config.headers);
      capturedContentType = headers.get("Content-Type");
      capturedAuth = headers.get("Authorization");
      capturedData = config.data;
      return { status: 200, data: { ok: true } };
    });

    const formData = new FormData();
    formData.append("file", new Blob(["%PDF-1.4"], { type: "application/pdf" }), "edital.pdf");
    await client.post("/api/v1/plans/ai-extract", formData);

    expect(capturedAuth).toBe("Bearer jwt-upload-123");
    expect(capturedContentType).toBe("multipart/form-data");
    expect(capturedData).toBeInstanceOf(FormData);
  });

  it("limpa o token e notifica listeners em 401 de rota privada, mas ignora 401 de /login e /google", async () => {
    setStoredAccessToken("jwt-ativo");
    const unauthorizedListener = vi.fn();
    const unsubscribe = onUnauthorized(unauthorizedListener);

    const client = createApiClient("http://localhost:8080");
    client.defaults.adapter = buildMockAdapter(() => ({
      status: 401,
      data: { title: "Não autorizado", status: 401, detail: "Credenciais inválidas." },
    }));

    // 401 em /login ou /google NÃO deve derrubar sessão existente nem disparar listener global
    await expect(
      client.post("/api/v1/auth/login", { email: "a@b.com", password: "errada" }),
    ).rejects.toThrow();
    await expect(
      client.post("/api/v1/auth/google", { idToken: "invalido" }),
    ).rejects.toThrow();

    expect(getStoredAccessToken()).toBe("jwt-ativo");
    expect(unauthorizedListener).not.toHaveBeenCalled();

    // 401 em rota autenticada limpa token e dispara listener
    await expect(client.get("/api/v1/auth/me")).rejects.toThrow();

    expect(getStoredAccessToken()).toBeNull();
    expect(unauthorizedListener).toHaveBeenCalledTimes(1);

    unsubscribe();
    clearStoredAccessToken();
  });

  it("extrai mensagens amigáveis de ProblemDetail RFC 9457 (errors e detail)", () => {
    const validationError = new AxiosError("Bad Request", "ERR_BAD_REQUEST", undefined, null, {
      status: 400,
      statusText: "Bad Request",
      headers: {},
      config: { headers: new AxiosHeaders() },
      data: {
        status: 400,
        title: "Dados inválidos",
        detail: "Um ou mais campos estão inválidos.",
        errors: {
          password: ["A senha deve ter entre 8 e 72 caracteres."],
        },
      },
    });

    const conflictError = new AxiosError("Conflict", "ERR_BAD_REQUEST", undefined, null, {
      status: 409,
      statusText: "Conflict",
      headers: {},
      config: { headers: new AxiosHeaders() },
      data: {
        status: 409,
        title: "Conflito",
        detail: "Já existe um usuário cadastrado com este e-mail.",
      },
    });

    expect(extractApiErrorMessage(validationError, "Erro padrão")).toBe(
      "A senha deve ter entre 8 e 72 caracteres.",
    );
    expect(extractApiErrorMessage(conflictError, "Erro padrão")).toBe(
      "Já existe um usuário cadastrado com este e-mail.",
    );
    expect(extractApiErrorMessage(new Error("boom"), "Erro padrão")).toBe("Erro padrão");
  });

  it("preserva a sessão em 429 e utiliza Retry-After como fallback amigável quando detail estiver ausente", async () => {
    setStoredAccessToken("jwt-ativo-429");
    const unauthorizedListener = vi.fn();
    const unsubscribe = onUnauthorized(unauthorizedListener);

    const client = createApiClient("http://localhost:8080");
    client.defaults.adapter = buildMockAdapter(() => ({
      status: 429,
      headers: { "Retry-After": "45" },
      data: "",
    }));

    let capturedError: unknown = null;
    try {
      await client.post("/api/v1/billing/checkout");
    } catch (error) {
      capturedError = error;
    }

    expect(capturedError).not.toBeNull();
    expect(getStoredAccessToken()).toBe("jwt-ativo-429");
    expect(unauthorizedListener).not.toHaveBeenCalled();
    expect(extractApiErrorMessage(capturedError, "Erro padrão")).toBe(
      "Muitas requisições seguidas. Aguarde 45s e tente novamente.",
    );

    const rfc429Error = new AxiosError("Too Many Requests", "ERR_BAD_REQUEST", undefined, null, {
      status: 429,
      statusText: "Too Many Requests",
      headers: { "retry-after": "12" },
      config: { headers: new AxiosHeaders() },
      data: {
        status: 429,
        title: "Muitas requisições",
        detail: "Limite de requisições atingido. Aguarde 12s e tente novamente.",
      },
    });
    expect(extractApiErrorMessage(rfc429Error, "Erro padrão")).toBe(
      "Limite de requisições atingido. Aguarde 12s e tente novamente.",
    );

    unsubscribe();
    clearStoredAccessToken();
  });
});
