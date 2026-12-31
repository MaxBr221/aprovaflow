import axios, { AxiosHeaders, type AxiosInstance } from "axios";
import { resolveApiBaseUrl } from "./env";

export const ACCESS_TOKEN_STORAGE_KEY = "aprovaflow.accessToken";

const PUBLIC_AUTH_PATHS = new Set([
  "/api/v1/auth/login",
  "/api/v1/auth/register",
  "/api/v1/auth/google",
  "/api/v1/auth/verify-email",
  "/api/v1/auth/forgot-password",
  "/api/v1/auth/reset-password",
]);

type UnauthorizedListener = () => void;
const unauthorizedListeners = new Set<UnauthorizedListener>();

export function getStoredAccessToken(): string | null {
  try {
    const raw = window.localStorage.getItem(ACCESS_TOKEN_STORAGE_KEY);
    const trimmed = raw?.trim();
    return trimmed ? trimmed : null;
  } catch {
    return null;
  }
}

export function setStoredAccessToken(token: string): void {
  try {
    window.localStorage.setItem(ACCESS_TOKEN_STORAGE_KEY, token.trim());
  } catch {
    // Ambientes restritos continuam funcionando em memória via estado do contexto.
  }
}

export function clearStoredAccessToken(): void {
  try {
    window.localStorage.removeItem(ACCESS_TOKEN_STORAGE_KEY);
  } catch {
    // Ignora falha de acesso ao storage.
  }
}

export function onUnauthorized(listener: UnauthorizedListener): () => void {
  unauthorizedListeners.add(listener);
  return () => {
    unauthorizedListeners.delete(listener);
  };
}

function notifyUnauthorized(): void {
  for (const listener of unauthorizedListeners) {
    listener();
  }
}

function extractPathname(url: string | undefined): string {
  if (!url) {
    return "";
  }
  try {
    if (url.startsWith("http://") || url.startsWith("https://")) {
      return new URL(url).pathname;
    }
  } catch {
    // Segue fallback abaixo.
  }
  const queryIndex = url.indexOf("?");
  return queryIndex >= 0 ? url.slice(0, queryIndex) : url;
}

function isPublicAuthEndpoint(url: string | undefined): boolean {
  return PUBLIC_AUTH_PATHS.has(extractPathname(url));
}

export function createApiClient(baseURL: string = resolveApiBaseUrl()): AxiosInstance {
  const client = axios.create({
    baseURL,
    headers: {
      "Content-Type": "application/json",
      Accept: "application/json, application/problem+json",
    },
  });

  client.interceptors.request.use((config) => {
    const headers = AxiosHeaders.from(config.headers);
    if (typeof FormData !== "undefined" && config.data instanceof FormData) {
      headers.setContentType("multipart/form-data");
    }
    if (!isPublicAuthEndpoint(config.url)) {
      const token = getStoredAccessToken();
      if (token && !headers.has("Authorization")) {
        headers.set("Authorization", `Bearer ${token}`);
      }
    }
    config.headers = headers;
    return config;
  });

  client.interceptors.response.use(
    (response) => response,
    (error: unknown) => {
      if (
        axios.isAxiosError(error) &&
        error.response?.status === 401 &&
        !isPublicAuthEndpoint(error.config?.url)
      ) {
        clearStoredAccessToken();
        notifyUnauthorized();
      }
      return Promise.reject(error);
    },
  );

  return client;
}

export const apiClient: AxiosInstance = createApiClient();

interface ProblemDetailPayload {
  detail?: unknown;
  errors?: Record<string, unknown>;
}

function parseRetryAfterSeconds(headers: unknown): number | null {
  if (!headers || typeof headers !== "object") {
    return null;
  }
  const raw = AxiosHeaders.from(headers as AxiosHeaders)
    .get("retry-after")
    ?.toString()
    .trim();
  if (!raw || !/^\d+$/.test(raw)) {
    return null;
  }
  const parsed = Number.parseInt(raw, 10);
  return Number.isFinite(parsed) && parsed > 0 ? parsed : null;
}

export function extractApiErrorMessage(error: unknown, fallbackMessage: string): string {
  if (axios.isAxiosError(error)) {
    const payload = error.response?.data as ProblemDetailPayload | undefined;
    if (payload && typeof payload === "object") {
      if (payload.errors && typeof payload.errors === "object") {
        for (const fieldMessages of Object.values(payload.errors)) {
          if (Array.isArray(fieldMessages)) {
            const firstMessage = fieldMessages.find(
              (item): item is string => typeof item === "string" && item.trim().length > 0,
            );
            if (firstMessage) {
              return firstMessage;
            }
          }
        }
      }
      if (typeof payload.detail === "string" && payload.detail.trim().length > 0) {
        return payload.detail;
      }
    }
    if (error.response?.status === 429) {
      const retryAfterSeconds = parseRetryAfterSeconds(error.response.headers);
      if (retryAfterSeconds !== null) {
        return `Muitas requisições seguidas. Aguarde ${retryAfterSeconds}s e tente novamente.`;
      }
      return "Muitas requisições seguidas. Aguarde alguns instantes e tente novamente.";
    }
  }
  return fallbackMessage;
}
