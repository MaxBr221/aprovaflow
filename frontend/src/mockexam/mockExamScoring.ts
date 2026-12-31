import {
  MAX_MOCK_EXAM_QUESTIONS,
  MOCK_EXAM_FIXED_PENALTIES,
  type MockExamOverview,
  type MockExamScoringMode,
} from "./types";

export type MockExamPreviewResult =
  | {
      ok: true;
      rawScore: number;
      netScore: number;
      netPercentage: number;
      resolvedPenalty: number;
    }
  | { ok: false; error: string };

export interface ExamCountdownState {
  text: string;
  needsDateSetup: boolean;
  needsPlanSetup: boolean;
}

function roundHalfUpScale(value: number, decimals: number): number {
  const factor = 10 ** decimals;
  const sign = value < 0 ? -1 : 1;
  return (sign * Math.round(Math.abs(value) * factor + 1e-12)) / factor;
}

function parseRequiredInteger(raw: string): number {
  const trimmed = raw.trim();
  if (trimmed === "") {
    return Number.NaN;
  }
  const parsed = Number(trimmed);
  return Number.isInteger(parsed) ? parsed : Number.NaN;
}

export function formatScoreTwoDecimalsPtBr(value: number | null): string {
  if (value === null || !Number.isFinite(value)) {
    return "—";
  }
  return roundHalfUpScale(value, 2).toFixed(2).replace(".", ",");
}

export function formatPenaltyPtBr(penalty: number): string {
  const rounded = roundHalfUpScale(penalty, 4);
  const formatted = rounded.toFixed(4).replace(/0+$/, "");
  const normalized = formatted.endsWith(".")
    ? `${formatted}00`
    : formatted.split(".")[1]?.length === 1
      ? `${formatted}0`
      : formatted;
  return normalized.replace(".", ",");
}

export function formatIsoDatePtBr(isoDate: string, includeYear = true): string {
  const parts = isoDate.split("-");
  if (parts.length !== 3) {
    return isoDate;
  }
  return includeYear
    ? `${parts[2]}/${parts[1]}/${parts[0]}`
    : `${parts[2]}/${parts[1]}`;
}

export function todayLocalDateInputValue(): string {
  const now = new Date();
  const pad = (v: number) => String(v).padStart(2, "0");
  return `${now.getFullYear()}-${pad(now.getMonth() + 1)}-${pad(now.getDate())}`;
}

export function buildExamCountdownState(
  overview: MockExamOverview,
): ExamCountdownState {
  if (!overview.planId) {
    return {
      text: "Cadastre um edital em Meus Editais para vincular simulados.",
      needsDateSetup: false,
      needsPlanSetup: true,
    };
  }
  if (!overview.planExamDate || overview.daysUntilExam === null) {
    return {
      text: "Sem data de prova definida para este edital.",
      needsDateSetup: true,
      needsPlanSetup: false,
    };
  }
  const formattedDate = formatIsoDatePtBr(overview.planExamDate, true);
  if (overview.daysUntilExam > 0) {
    const unit = overview.daysUntilExam === 1 ? "dia" : "dias";
    return {
      text: `Faltam ${overview.daysUntilExam} ${unit} para a prova (${formattedDate})`,
      needsDateSetup: false,
      needsPlanSetup: false,
    };
  }
  if (overview.daysUntilExam === 0) {
    return {
      text: `Prova hoje (${formattedDate})!`,
      needsDateSetup: false,
      needsPlanSetup: false,
    };
  }
  const daysAgo = Math.abs(overview.daysUntilExam);
  const pastUnit = daysAgo === 1 ? "dia" : "dias";
  return {
    text: `Prova realizada há ${daysAgo} ${pastUnit} (${formattedDate})`,
    needsDateSetup: false,
    needsPlanSetup: false,
  };
}

export function computeMockExamPreview(input: {
  scoringMode: MockExamScoringMode;
  wrongPenaltyRaw: string;
  totalQuestionsRaw: string;
  correctAnswersRaw: string;
  wrongAnswersRaw: string;
  blankAnswersRaw: string;
}): MockExamPreviewResult {
  const totalQuestions = parseRequiredInteger(input.totalQuestionsRaw);
  const correctAnswers = parseRequiredInteger(input.correctAnswersRaw);
  const wrongAnswers = parseRequiredInteger(input.wrongAnswersRaw);
  const blankAnswers = parseRequiredInteger(input.blankAnswersRaw);

  if (
    !Number.isInteger(totalQuestions) ||
    totalQuestions <= 0 ||
    totalQuestions > MAX_MOCK_EXAM_QUESTIONS
  ) {
    return {
      ok: false,
      error: `Informe um total de questões inteiro entre 1 e ${MAX_MOCK_EXAM_QUESTIONS}.`,
    };
  }
  if (
    !Number.isInteger(correctAnswers) ||
    correctAnswers < 0 ||
    !Number.isInteger(wrongAnswers) ||
    wrongAnswers < 0 ||
    !Number.isInteger(blankAnswers) ||
    blankAnswers < 0
  ) {
    return {
      ok: false,
      error: "Acertos, erros e questões em branco devem ser inteiros não negativos.",
    };
  }
  if (correctAnswers + wrongAnswers + blankAnswers !== totalQuestions) {
    return {
      ok: false,
      error: "A soma de acertos, erros e em branco deve ser igual ao total de questões.",
    };
  }

  const fixedPenalty = MOCK_EXAM_FIXED_PENALTIES[input.scoringMode];
  let resolvedPenalty: number;
  if (fixedPenalty !== null) {
    resolvedPenalty = fixedPenalty;
  } else {
    const normalizedPenalty = input.wrongPenaltyRaw.trim().replace(",", ".");
    const parsedPenalty =
      normalizedPenalty === "" ? Number.NaN : Number(normalizedPenalty);
    if (!Number.isFinite(parsedPenalty) || parsedPenalty < 0 || parsedPenalty > 2) {
      return {
        ok: false,
        error: "Informe uma penalidade por erro entre 0 e 2 pontos.",
      };
    }
    resolvedPenalty = roundHalfUpScale(parsedPenalty, 4);
  }

  const rawScore = correctAnswers;
  const netScore = roundHalfUpScale(
    correctAnswers - resolvedPenalty * wrongAnswers,
    2,
  );
  const netPercentage = roundHalfUpScale((netScore * 100) / totalQuestions, 2);

  return {
    ok: true,
    rawScore,
    netScore,
    netPercentage,
    resolvedPenalty,
  };
}
