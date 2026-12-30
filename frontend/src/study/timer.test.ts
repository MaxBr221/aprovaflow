import { describe, expect, it } from "vitest";
import {
  computeElapsedMs,
  computeSessionDurationSeconds,
  createIdleTimerState,
  DEFAULT_DOCUMENT_TITLE,
  formatTimerDisplay,
  formatTimerDocumentTitle,
  pauseTimer,
  resumeTimer,
  startTimer,
} from "./timer";

describe("Cronômetro baseado em timestamp (SES-04)", () => {
  it("mantém precisão exata quando a aba fica em segundo plano e durante pausas", () => {
    const t0 = Date.parse("2026-12-28T14:00:00.000Z");

    const idle = createIdleTimerState();
    expect(idle.status).toBe("idle");
    expect(computeElapsedMs(idle, t0)).toBe(0);
    expect(formatTimerDisplay(0)).toBe("00:00:00");

    // Inicia cronômetro em t0
    const running1 = startTimer(idle, t0);
    expect(running1.status).toBe("running");
    expect(running1.firstStartedAtMs).toBe(t0);

    // Simula aba em segundo plano por 45 minutos exatos sem nenhum tick intermediário
    const tAfter45Min = t0 + 45 * 60 * 1000;
    expect(computeElapsedMs(running1, tAfter45Min)).toBe(45 * 60 * 1000);
    expect(formatTimerDisplay(computeElapsedMs(running1, tAfter45Min))).toBe("00:45:00");

    // Pausa em +45min e permanece pausado por 20 minutos (tempo pausado NÃO conta)
    const paused = pauseTimer(running1, tAfter45Min);
    expect(paused.status).toBe("paused");
    const tAfterPause20Min = tAfter45Min + 20 * 60 * 1000;
    expect(computeElapsedMs(paused, tAfterPause20Min)).toBe(45 * 60 * 1000);

    // Retoma e estuda mais 15min30s (total líquido = 01:00:30 = 3630s)
    const running2 = resumeTimer(paused, tAfterPause20Min);
    expect(running2.status).toBe("running");
    expect(running2.firstStartedAtMs).toBe(t0);
    const tFinal = tAfterPause20Min + (15 * 60 + 30) * 1000;

    const finalPaused = pauseTimer(running2, tFinal);
    const elapsedMs = computeElapsedMs(finalPaused, tFinal + 5000);
    expect(elapsedMs).toBe((60 * 60 + 30) * 1000);
    expect(formatTimerDisplay(elapsedMs)).toBe("01:00:30");
    expect(computeSessionDurationSeconds(elapsedMs)).toBe(3630);
  });

  it("garante duração mínima de 1 segundo para sessões finalizadas rapidamente após iniciar", () => {
    const t0 = Date.parse("2026-12-28T15:00:00.000Z");
    const running = startTimer(createIdleTimerState(), t0);
    const elapsedMs = computeElapsedMs(running, t0 + 300);

    expect(elapsedMs).toBe(300);
    expect(computeSessionDurationSeconds(elapsedMs)).toBe(1);
    expect(computeSessionDurationSeconds(0)).toBe(0);
  });

  it("formata o título da aba com o tempo correndo, pausado e restaura o título padrão ao encerrar", () => {
    const t0 = Date.parse("2026-12-28T15:00:00.000Z");
    const idle = createIdleTimerState();
    expect(formatTimerDocumentTitle(idle, 0, "Crase")).toBe(DEFAULT_DOCUMENT_TITLE);

    const running = startTimer(idle, t0);
    expect(formatTimerDocumentTitle(running, 754_000, "Teoria do Crime")).toBe(
      "00:12:34 · Teoria do Crime — AprovaFlow",
    );
    expect(formatTimerDocumentTitle(running, 754_000, null)).toBe(
      "00:12:34 · Foco — AprovaFlow",
    );

    const paused = pauseTimer(running, t0 + 754_000);
    expect(formatTimerDocumentTitle(paused, 754_000, "Teoria do Crime")).toBe(
      "Pausado 00:12:34 · AprovaFlow",
    );
  });
});
