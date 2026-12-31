export type QuestionMetricsValidationResult =
  | { ok: true; attempted: number; correct: number }
  | { ok: false; error: string };

export function formatDurationLabel(durationSeconds: number): string {
  if (durationSeconds < 60) {
    return `${durationSeconds}s`;
  }
  const totalMinutes = Math.round(durationSeconds / 60);
  const hours = Math.floor(totalMinutes / 60);
  const minutes = totalMinutes % 60;
  if (hours === 0) {
    return `${minutes} min`;
  }
  return minutes > 0 ? `${hours}h ${minutes}min` : `${hours}h`;
}

export function formatDateTimePtBr(isoTimestamp: string): string {
  const date = new Date(isoTimestamp);
  if (Number.isNaN(date.getTime())) {
    return isoTimestamp;
  }
  return date.toLocaleString("pt-BR", {
    day: "2-digit",
    month: "2-digit",
    hour: "2-digit",
    minute: "2-digit",
  });
}

export function toLocalDateTimeInputValue(isoTimestamp: string): string {
  const date = new Date(isoTimestamp);
  if (Number.isNaN(date.getTime())) {
    return "";
  }
  const pad = (value: number) => String(value).padStart(2, "0");
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}T${pad(date.getHours())}:${pad(date.getMinutes())}`;
}

export function validateQuestionMetrics(
  attemptedRaw: string,
  correctRaw: string,
  options: { emptyAsZero?: boolean } = {},
): QuestionMetricsValidationResult {
  const emptyAsZero = options.emptyAsZero ?? false;
  const normalizedAttempted =
    emptyAsZero && attemptedRaw.trim() === "" ? "0" : attemptedRaw.trim();
  const normalizedCorrect =
    emptyAsZero && correctRaw.trim() === "" ? "0" : correctRaw.trim();

  const attempted =
    normalizedAttempted === "" ? Number.NaN : Number(normalizedAttempted);
  const correct =
    normalizedCorrect === "" ? Number.NaN : Number(normalizedCorrect);

  if (
    !Number.isInteger(attempted) ||
    attempted < 0 ||
    !Number.isInteger(correct) ||
    correct < 0
  ) {
    return {
      ok: false,
      error: "Informe quantidades inteiras não negativas de questões resolvidas e acertos.",
    };
  }

  if (correct > attempted) {
    return {
      ok: false,
      error: "A quantidade de acertos não pode ser maior que questões resolvidas.",
    };
  }

  return { ok: true, attempted, correct };
}
