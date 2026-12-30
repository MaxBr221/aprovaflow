import { describe, expect, it, vi } from "vitest";
import {
  buildFocusImportUrl,
  normalizeAppBaseUrl,
  sendScoreboardToAprovaFlow,
  validateScoreboardInput,
  type ChromeBridgeApi,
} from "./bridge";

describe("bridge da extensão para /foco (POS-04)", () => {
  it("normaliza e valida URLs seguras do AprovaFlow e valida invariantes do placar", () => {
    expect(normalizeAppBaseUrl("http://localhost:5173/")).toBe("http://localhost:5173");
    expect(normalizeAppBaseUrl("https://app.aprovaflow.com.br/foco?x=1")).toBe(
      "https://app.aprovaflow.com.br",
    );
    expect(normalizeAppBaseUrl("javascript:alert(1)")).toBeNull();
    expect(normalizeAppBaseUrl("ftp://localhost")).toBeNull();
    expect(normalizeAppBaseUrl("")).toBeNull();

    expect(
      validateScoreboardInput({
        source: "TEC_CONCURSOS",
        attempted: 20,
        correct: 16,
        sourceUrl: "https://www.tecconcursos.com.br/s/Q777",
      }),
    ).toEqual({
      ok: true,
      payload: {
        source: "TEC_CONCURSOS",
        attempted: 20,
        correct: 16,
        sourceUrl: "https://www.tecconcursos.com.br/s/Q777",
      },
    });

    expect(
      validateScoreboardInput({
        source: "QCONCURSOS",
        attempted: 5,
        correct: 8,
        sourceUrl: "javascript:alert(1)",
      }),
    ).toEqual({
      ok: false,
      error: "A quantidade de acertos não pode ser maior que questões resolvidas.",
    });

    const importUrl = buildFocusImportUrl("http://localhost:5173/", {
      source: "TEC_CONCURSOS",
      attempted: 25,
      correct: 18,
      sourceUrl: "https://www.tecconcursos.com.br/s/Q777",
    });

    const parsed = new URL(importUrl);
    expect(parsed.origin).toBe("http://localhost:5173");
    expect(parsed.pathname).toBe("/foco");
    expect(parsed.searchParams.get("importScoreboard")).toBe("1");
    expect(parsed.searchParams.get("source")).toBe("TEC_CONCURSOS");
    expect(parsed.searchParams.get("attempted")).toBe("25");
    expect(parsed.searchParams.get("correct")).toBe("18");
    expect(parsed.searchParams.get("sourceUrl")).toBe("https://www.tecconcursos.com.br/s/Q777");
  });

  it("envia via postMessage quando já há aba /foco aberta sem recarregar o cronômetro", async () => {
    const updateTab = vi.fn().mockResolvedValue({});
    const updateWindow = vi.fn().mockResolvedValue({});
    const executeScript = vi.fn().mockResolvedValue([{}]);
    const createTab = vi.fn();

    const chromeApi: ChromeBridgeApi = {
      tabs: {
        query: vi.fn().mockResolvedValue([
          { id: 42, windowId: 7, url: "http://localhost:5173/foco?topicId=top-1" },
        ]),
        update: updateTab,
        create: createTab,
      },
      windows: { update: updateWindow },
      scripting: { executeScript },
    };

    const result = await sendScoreboardToAprovaFlow(
      {
        source: "QCONCURSOS",
        attempted: 30,
        correct: 21,
        sourceUrl: "https://www.qconcursos.com/questoes",
      },
      { appBaseUrl: "http://localhost:5173", chromeApi },
    );

    expect(result.mode).toBe("postMessage");
    expect(updateTab).toHaveBeenCalledWith(42, { active: true });
    expect(updateWindow).toHaveBeenCalledWith(7, { focused: true });
    expect(executeScript).toHaveBeenCalledTimes(1);
    expect(createTab).not.toHaveBeenCalled();
  });

  it("navega aba existente fora de /foco ou abre nova aba quando não há sessão aberta", async () => {
    const updateTab = vi.fn().mockResolvedValue({});
    const createTab = vi.fn().mockResolvedValue({ id: 99 });

    const otherRouteChrome: ChromeBridgeApi = {
      tabs: {
        query: vi.fn().mockResolvedValue([{ id: 15, windowId: 3, url: "http://localhost:5173/editais" }]),
        update: updateTab,
        create: createTab,
      },
      windows: { update: vi.fn().mockResolvedValue({}) },
      scripting: { executeScript: vi.fn() },
    };

    const updated = await sendScoreboardToAprovaFlow(
      {
        source: "TEC_CONCURSOS",
        attempted: 10,
        correct: 9,
        sourceUrl: null,
      },
      { appBaseUrl: "http://localhost:5173", chromeApi: otherRouteChrome },
    );
    expect(updated.mode).toBe("updatedTab");
    expect(updateTab).toHaveBeenCalledWith(15, {
      active: true,
      url: expect.stringContaining("/foco?importScoreboard=1"),
    });

    // Fallback se executeScript falhar por falta de permissão em domínio customizado
    const blockedScriptingChrome: ChromeBridgeApi = {
      tabs: {
        query: vi.fn().mockResolvedValue([{ id: 20, windowId: 4, url: "https://app.example.com/foco" }]),
        update: updateTab,
        create: createTab,
      },
      windows: { update: vi.fn().mockResolvedValue({}) },
      scripting: { executeScript: vi.fn().mockRejectedValue(new Error("Missing host permission")) },
    };
    const fallbackResult = await sendScoreboardToAprovaFlow(
      {
        source: "TEC_CONCURSOS",
        attempted: 10,
        correct: 8,
        sourceUrl: null,
      },
      { appBaseUrl: "https://app.example.com", chromeApi: blockedScriptingChrome },
    );
    expect(fallbackResult.mode).toBe("updatedTab");

    // Nenhuma aba do AprovaFlow aberta -> cria nova aba
    const noTabChrome: ChromeBridgeApi = {
      tabs: {
        query: vi.fn().mockResolvedValue([]),
        update: updateTab,
        create: createTab,
      },
      windows: { update: vi.fn() },
      scripting: { executeScript: vi.fn() },
    };
    const created = await sendScoreboardToAprovaFlow(
      {
        source: "QCONCURSOS",
        attempted: 12,
        correct: 10,
        sourceUrl: null,
      },
      { appBaseUrl: "http://localhost:5173", chromeApi: noTabChrome },
    );
    expect(created.mode).toBe("createdTab");
    expect(createTab).toHaveBeenCalledWith({
      url: expect.stringContaining("/foco?importScoreboard=1"),
      active: true,
    });
  });
});
