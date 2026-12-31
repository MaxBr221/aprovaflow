import type { FlashcardRating, TopicErrorNote } from "./errorNotesApi";

export interface ClozeSegment {
  text: string;
  isBlank: boolean;
}

const CLOZE_MARKER_REGEX = /\{\{([^{}]+)\}\}/g;

export function hasClozeMarker(text: string): boolean {
  return /\{\{[^{}]+\}\}/.test(text);
}

export function splitClozeSegments(text: string): ClozeSegment[] {
  const segments: ClozeSegment[] = [];
  let lastIndex = 0;

  for (const match of text.matchAll(CLOZE_MARKER_REGEX)) {
    const start = match.index ?? 0;
    if (start > lastIndex) {
      segments.push({ text: text.slice(lastIndex, start), isBlank: false });
    }
    segments.push({ text: match[1], isBlank: true });
    lastIndex = start + match[0].length;
  }

  if (lastIndex < text.length) {
    segments.push({ text: text.slice(lastIndex), isBlank: false });
  }

  return segments.length > 0 ? segments : [{ text, isBlank: false }];
}

export function previewSm2IntervalDays(
  note: Pick<TopicErrorNote, "easeFactor" | "intervalDays" | "repetitions">,
  rating: FlashcardRating,
): number {
  if (rating === "AGAIN") {
    return 0;
  }
  const safeEase = Math.max(1.3, note.easeFactor ?? 2.5);
  const safeInterval = Math.max(0, note.intervalDays ?? 0);
  const safeReps = Math.max(0, note.repetitions ?? 0);

  if (rating === "HARD") {
    return safeReps === 0
      ? 1
      : safeReps === 1
        ? 3
        : Math.max(safeInterval + 1, Math.round(safeInterval * 1.2));
  }
  if (rating === "GOOD") {
    return safeReps === 0
      ? 1
      : safeReps === 1
        ? 6
        : Math.max(safeInterval + 1, Math.round(safeInterval * safeEase));
  }
  return safeReps === 0
    ? 4
    : safeReps === 1
      ? 8
      : Math.max(safeInterval + 2, Math.round(safeInterval * safeEase * 1.3));
}

export function formatSm2IntervalLabel(days: number): string {
  if (days <= 0) {
    return "Hoje";
  }
  if (days >= 30) {
    const months = Math.round(days / 30);
    return `${months} ${months === 1 ? "mês" : "meses"}`;
  }
  return `${days}d`;
}
