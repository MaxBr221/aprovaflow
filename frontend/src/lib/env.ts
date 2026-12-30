export function parseApiBaseUrl(raw: string | undefined): string {
  const trimmed = raw?.trim();
  if (!trimmed) {
    throw new Error("A variável de ambiente VITE_API_BASE_URL não está definida.");
  }

  let parsed: URL;
  try {
    parsed = new URL(trimmed);
  } catch {
    throw new Error("A variável de ambiente VITE_API_BASE_URL deve ser uma URL válida.");
  }

  if (parsed.protocol !== "http:" && parsed.protocol !== "https:") {
    throw new Error("A variável de ambiente VITE_API_BASE_URL deve usar protocolo HTTP ou HTTPS.");
  }

  if (parsed.username || parsed.password) {
    throw new Error("A variável de ambiente VITE_API_BASE_URL não deve conter credenciais.");
  }

  if (parsed.search || parsed.hash) {
    throw new Error(
      "A variável de ambiente VITE_API_BASE_URL não deve conter query string ou fragmento.",
    );
  }

  const normalizedPath = parsed.pathname.replace(/\/+$/, "");
  return `${parsed.origin}${normalizedPath}`;
}

export function getApiBaseUrl(): string {
  return parseApiBaseUrl(import.meta.env.VITE_API_BASE_URL);
}

export function resolveApiBaseUrl(): string {
  if (!import.meta.env.VITE_API_BASE_URL && import.meta.env.MODE === "test") {
    return "http://localhost:8080";
  }
  return getApiBaseUrl();
}

export function getGoogleClientId(): string | null {
  const trimmed = import.meta.env.VITE_GOOGLE_CLIENT_ID?.trim();
  return trimmed ? trimmed : null;
}
