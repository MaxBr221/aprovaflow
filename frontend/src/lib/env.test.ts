import { describe, expect, it } from "vitest";
import { parseApiBaseUrl } from "./env";

describe("parseApiBaseUrl", () => {
  it("aceita URL HTTP/HTTPS válida e remove barra final", () => {
    expect(parseApiBaseUrl("http://localhost:8080/")).toBe("http://localhost:8080");
    expect(parseApiBaseUrl("  https://api.aprovaflow.com.br///  ")).toBe(
      "https://api.aprovaflow.com.br",
    );
    expect(parseApiBaseUrl("https://api.aprovaflow.com.br/api/")).toBe(
      "https://api.aprovaflow.com.br/api",
    );
  });

  it("rejeita valor ausente ou vazio", () => {
    expect(() => parseApiBaseUrl(undefined)).toThrow(/VITE_API_BASE_URL/);
    expect(() => parseApiBaseUrl("")).toThrow(/VITE_API_BASE_URL/);
    expect(() => parseApiBaseUrl("   ")).toThrow(/VITE_API_BASE_URL/);
  });

  it("rejeita URL inválida ou protocolo fora de HTTP/HTTPS", () => {
    expect(() => parseApiBaseUrl("nao-e-url")).toThrow(/VITE_API_BASE_URL/);
    expect(() => parseApiBaseUrl("ftp://localhost:8080")).toThrow(/http/i);
    expect(() => parseApiBaseUrl("javascript:alert(1)")).toThrow(/http/i);
  });

  it("rejeita credenciais embutidas, query string ou fragmento", () => {
    expect(() => parseApiBaseUrl("http://user:pass@localhost:8080")).toThrow(/credenciais/i);
    expect(() => parseApiBaseUrl("http://localhost:8080?foo=bar")).toThrow(/query|fragment/i);
    expect(() => parseApiBaseUrl("http://localhost:8080#hash")).toThrow(/query|fragment/i);
  });
});
