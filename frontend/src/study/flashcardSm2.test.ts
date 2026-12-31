import { describe, expect, it } from "vitest";
import {
  formatSm2IntervalLabel,
  hasClozeMarker,
  previewSm2IntervalDays,
  splitClozeSegments,
} from "./flashcardSm2";

describe("flashcardSm2", () => {
  it("calcula prévias de intervalo SM-2 para Errei, Difícil, Bom e Fácil", () => {
    const freshCard = { easeFactor: 2.5, intervalDays: 0, repetitions: 0 };
    expect(previewSm2IntervalDays(freshCard, "AGAIN")).toBe(0);
    expect(previewSm2IntervalDays(freshCard, "HARD")).toBe(1);
    expect(previewSm2IntervalDays(freshCard, "GOOD")).toBe(1);
    expect(previewSm2IntervalDays(freshCard, "EASY")).toBe(4);

    const rep1Card = { easeFactor: 2.5, intervalDays: 1, repetitions: 1 };
    expect(previewSm2IntervalDays(rep1Card, "HARD")).toBe(3);
    expect(previewSm2IntervalDays(rep1Card, "GOOD")).toBe(6);
    expect(previewSm2IntervalDays(rep1Card, "EASY")).toBe(8);

    const rep2Card = { easeFactor: 2.5, intervalDays: 6, repetitions: 2 };
    expect(previewSm2IntervalDays(rep2Card, "GOOD")).toBe(15);
    expect(previewSm2IntervalDays(rep2Card, "EASY")).toBe(20);

    expect(formatSm2IntervalLabel(0)).toBe("Hoje");
    expect(formatSm2IntervalLabel(6)).toBe("6d");
    expect(formatSm2IntervalLabel(30)).toBe("1 mês");
  });

  it("identifica e segmenta marcadores de Lacuna (Cloze)", () => {
    expect(hasClozeMarker("Sem lacuna")).toBe(false);
    expect(hasClozeMarker("Prazo é {{120 dias}}.")).toBe(true);
    expect(splitClozeSegments("Art. 5º garante {{habeas corpus}} sempre.")).toEqual([
      { text: "Art. 5º garante ", isBlank: false },
      { text: "habeas corpus", isBlank: true },
      { text: " sempre.", isBlank: false },
    ]);
  });
});
