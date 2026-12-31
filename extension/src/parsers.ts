import type {
  ExtractedQuestionDraft,
  ExtractedScoreboard,
  ScoreboardSource,
} from "./types";

interface QuestionSelectorProfile {
  statementSelectors: readonly string[];
  answerSelectors: readonly string[];
  commentSelectors: readonly string[];
}

const QUESTION_SELECTOR_PROFILES: Record<ScoreboardSource, QuestionSelectorProfile> = {
  TEC_CONCURSOS: {
    statementSelectors: [
      "[data-testid='tec-enunciado']",
      ".questao-enunciado",
      ".id-questao-enunciado",
      ".tec-questao-enunciado",
      "article.questao .enunciado",
      "[class*='enunciado']",
    ],
    answerSelectors: [
      "[data-testid='tec-gabarito']",
      ".gabarito-oficial",
      ".questao-gabarito",
      "[class*='gabarito']",
    ],
    commentSelectors: [
      "[data-testid='tec-comentario']",
      ".comentario-professor",
      "[class*='comentario']",
    ],
  },
  QCONCURSOS: {
    statementSelectors: [
      "[data-testid='qc-enunciado']",
      ".q-question-enunciation",
      ".qc-question-enunciation",
      ".q-question-body .q-question-text",
      "[class*='enunciation']",
    ],
    answerSelectors: [
      "[data-testid='qc-gabarito']",
      ".q-answer-key",
      ".q-question-correct",
      ".qc-gabarito",
      "[class*='gabarito']",
    ],
    commentSelectors: [
      "[data-testid='qc-comentario']",
      ".q-question-comment",
      ".qc-comentario",
      "[class*='comentario']",
    ],
  },
};

const MAX_QUESTION_SUMMARY_LENGTH = 580;
const MAX_QUESTION_ANSWER_LENGTH = 480;
const MAX_QUESTION_DETAILS_LENGTH = 1800;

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

export function extractQuestionFromDocument(
  doc: Document,
  pageUrl: string,
): ExtractedQuestionDraft | null {
  const source = detectSupportedSource(pageUrl);
  if (!source) {
    return null;
  }
  const safeUrl = sanitizePageUrl(pageUrl);
  if (!safeUrl) {
    return null;
  }

  const profile = QUESTION_SELECTOR_PROFILES[source];
  const selectedText = normalizeWhitespace(doc.getSelection?.()?.toString() ?? "");
  const domStatement = readFirstText(doc, profile.statementSelectors);
  const rawSummary = domStatement ?? (selectedText.length >= 12 ? selectedText : null);
  if (!rawSummary) {
    return null;
  }

  const rawAnswer = readFirstText(doc, profile.answerSelectors);
  const cleanedAnswer = rawAnswer ? cleanAnswerLabel(rawAnswer) : null;
  const domComment = readFirstText(doc, profile.commentSelectors);
  const rawDetails =
    domComment ??
    (domStatement && selectedText.length >= 12 && selectedText !== domStatement
      ? selectedText
      : null);

  return {
    source,
    sourceUrl: safeUrl,
    summary: clampText(rawSummary, MAX_QUESTION_SUMMARY_LENGTH),
    answer: cleanedAnswer ? clampText(cleanedAnswer, MAX_QUESTION_ANSWER_LENGTH) : null,
    details: rawDetails ? clampText(rawDetails, MAX_QUESTION_DETAILS_LENGTH) : null,
  };
}

function readFirstText(doc: Document, selectors: readonly string[]): string | null {
  for (const selector of selectors) {
    const element = doc.querySelector(selector);
    const normalized = normalizeWhitespace(element?.textContent ?? "");
    if (normalized) {
      return normalized;
    }
  }
  return null;
}

function cleanAnswerLabel(raw: string): string {
  return raw
    .replace(/^(?:gabarito(?:\s+oficial)?|resposta\s+correta)\s*:?\s*/i, "")
    .trim();
}

function normalizeWhitespace(raw: string): string {
  return raw.replace(/\s+/g, " ").trim();
}

function clampText(text: string, maxLength: number): string {
  if (text.length <= maxLength) {
    return text;
  }
  return `${text.slice(0, maxLength - 3).trim()}...`;
}
