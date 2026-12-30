import type { ExtractedScoreboard, ScoreboardSource } from "./types";

interface SelectorProfile {
  correctSelectors: readonly string[];
  wrongSelectors: readonly string[];
  attemptedSelectors: readonly string[];
}

const SOURCE_SELECTOR_PROFILES: Record<ScoreboardSource, SelectorProfile> = {
  TEC_CONCURSOS: {
    correctSelectors: [
      "[data-testid='tec-acertos']",
      "[data-testid='acertos']",
      ".placar-acertos",
      ".caderno-resumo-acertos",
      ".desempenho-acertos",
    ],
    wrongSelectors: [
      "[data-testid='tec-erros']",
      "[data-testid='erros']",
      ".placar-erros",
      ".caderno-resumo-erros",
      ".desempenho-erros",
    ],
    attemptedSelectors: [
      "[data-testid='tec-resolvidas']",
      "[data-testid='resolvidas']",
      ".placar-resolvidas",
      ".caderno-resumo-total",
      ".desempenho-resolvidas",
    ],
  },
  QCONCURSOS: {
    correctSelectors: [
      ".qc-stats-correct",
      "[data-testid='qc-acertos']",
      "[data-testid='acertos']",
      ".q-performance-correct",
    ],
    wrongSelectors: [
      ".qc-stats-wrong",
      "[data-testid='qc-erros']",
      "[data-testid='erros']",
      ".q-performance-wrong",
    ],
    attemptedSelectors: [
      ".qc-stats-total",
      "[data-testid='qc-resolvidas']",
      "[data-testid='resolvidas']",
      ".q-performance-total",
    ],
  },
};

export function detectSupportedSource(rawUrl: string): ScoreboardSource | null {
  try {
    const parsed = new URL(rawUrl);
    if (parsed.protocol !== "http:" && parsed.protocol !== "https:") {
      return null;
    }
    const host = parsed.hostname.toLowerCase();
    if (host === "tecconcursos.com.br" || host.endsWith(".tecconcursos.com.br")) {
      return "TEC_CONCURSOS";
    }
    if (host === "qconcursos.com" || host.endsWith(".qconcursos.com")) {
      return "QCONCURSOS";
    }
    return null;
  } catch {
    return null;
  }
}

export function extractScoreboardFromDocument(
  doc: Document,
  pageUrl: string,
): ExtractedScoreboard | null {
  const source = detectSupportedSource(pageUrl);
  if (!source) {
    return null;
  }

  const sanitizedUrl = sanitizePageUrl(pageUrl);
  if (!sanitizedUrl) {
    return null;
  }

  const selectorOutcome = extractFromSelectors(doc, SOURCE_SELECTOR_PROFILES[source]);
  if (selectorOutcome.invalid) {
    return null;
  }
  if (selectorOutcome.counts) {
    return {
      source,
      sourceUrl: sanitizedUrl,
      attempted: selectorOutcome.counts.attempted,
      correct: selectorOutcome.counts.correct,
    };
  }

  const bodyText = doc.body?.textContent ?? "";
  const textCounts = extractFromText(bodyText);
  if (!textCounts) {
    return null;
  }

  return {
    source,
    sourceUrl: sanitizedUrl,
    attempted: textCounts.attempted,
    correct: textCounts.correct,
  };
}

function sanitizePageUrl(rawUrl: string): string | null {
  try {
    const parsed = new URL(rawUrl);
    if (parsed.protocol !== "http:" && parsed.protocol !== "https:") {
      return null;
    }
    return `${parsed.origin}${parsed.pathname}${parsed.search}`;
  } catch {
    return null;
  }
}

function extractFromSelectors(
  doc: Document,
  profile: SelectorProfile,
): { counts: { attempted: number; correct: number } | null; invalid?: boolean } {
  const correct = readFirstInteger(doc, profile.correctSelectors);
  const wrong = readFirstInteger(doc, profile.wrongSelectors);
  const attempted = readFirstInteger(doc, profile.attemptedSelectors);

  if (correct !== null && attempted !== null) {
    if (attempted <= 0 || correct < 0 || correct > attempted) {
      return { counts: null, invalid: true };
    }
    return { counts: { attempted, correct } };
  }

  if (correct !== null && wrong !== null) {
    const computedAttempted = correct + wrong;
    if (computedAttempted <= 0 || correct < 0) {
      return { counts: null, invalid: true };
    }
    return { counts: { attempted: computedAttempted, correct } };
  }

  return { counts: null };
}

function readFirstInteger(doc: Document, selectors: readonly string[]): number | null {
  for (const selector of selectors) {
    const element = doc.querySelector(selector);
    const text = element?.textContent?.trim();
    if (!text) {
      continue;
    }
    const match = text.match(/\b(\d+)\b/);
    if (!match) {
      continue;
    }
    const parsed = Number.parseInt(match[1], 10);
    if (Number.isSafeInteger(parsed) && parsed >= 0) {
      return parsed;
    }
  }
  return null;
}

function extractFromText(
  rawText: string,
): { attempted: number; correct: number } | null {
  const normalized = rawText.replace(/\s+/g, " ").trim();
  if (!normalized) {
    return null;
  }

  const correct = matchMetricNumber(normalized, [
    /(?:acertos?|certas?)\s*:?\s*(\d+)/i,
    /(\d+)\s*(?:acertos?|certas?)/i,
  ]);
  const wrong = matchMetricNumber(normalized, [
    /(?:erros?|erradas?)\s*:?\s*(\d+)/i,
    /(\d+)\s*(?:erros?|erradas?)/i,
  ]);
  const attempted = matchMetricNumber(normalized, [
    /(?:quest(?:ões|oes)\s+resolvidas|resolvidas|respondidas|total(?:\s+de\s+quest(?:ões|oes))?)\s*:?\s*(\d+)/i,
    /(\d+)\s*(?:quest(?:ões|oes)\s+resolvidas|resolvidas|respondidas)/i,
  ]);

  if (correct !== null && attempted !== null) {
    if (attempted <= 0 || correct < 0 || correct > attempted) {
      return null;
    }
    return { attempted, correct };
  }

  if (correct !== null && wrong !== null) {
    const computedAttempted = correct + wrong;
    return computedAttempted > 0 ? { attempted: computedAttempted, correct } : null;
  }

  return null;
}

function matchMetricNumber(text: string, patterns: readonly RegExp[]): number | null {
  for (const pattern of patterns) {
    const match = text.match(pattern);
    if (match?.[1]) {
      const value = Number.parseInt(match[1], 10);
      if (Number.isSafeInteger(value) && value >= 0) {
        return value;
      }
    }
  }
  return null;
}
