import type { StudySession, StudyType } from "@/study/types";

const STUDY_TYPE_PT_BR: Record<StudyType, string> = {
  THEORY: "Teoria",
  REVIEW: "Revisão",
  QUESTIONS: "Questões",
  LAW: "Lei Seca",
};

function csvCell(value: string | number | null | undefined): string {
  const raw = value === null || value === undefined ? "" : String(value);
  if (/[;"\r\n]/.test(raw)) {
    return `"${raw.replace(/"/g, '""')}"`;
  }
  return raw;
}

function addDaysIso(isoDate: string, deltaDays: number): string {
  const parsed = new Date(`${isoDate}T12:00:00Z`);
  if (Number.isNaN(parsed.getTime())) {
    return isoDate;
  }
  parsed.setUTCDate(parsed.getUTCDate() + deltaDays);
  return parsed.toISOString().slice(0, 10);
}

export function extractSessionDateKey(isoTimestamp: string): string {
  const parsed = new Date(isoTimestamp);
  if (Number.isNaN(parsed.getTime())) {
    return isoTimestamp.slice(0, 10);
  }
  const year = parsed.getFullYear();
  const month = String(parsed.getMonth() + 1).padStart(2, "0");
  const day = String(parsed.getDate()).padStart(2, "0");
  return `${year}-${month}-${day}`;
}

function formatTimePtBr(isoTimestamp: string): string {
  const parsed = new Date(isoTimestamp);
  if (Number.isNaN(parsed.getTime())) {
    return "";
  }
  return parsed.toLocaleTimeString("pt-BR", {
    hour: "2-digit",
    minute: "2-digit",
  });
}

function formatDateBr(dateKey: string): string {
  const [year, month, day] = dateKey.split("-");
  if (!year || !month || !day) {
    return dateKey;
  }
  return `${day}/${month}/${year}`;
}

export interface ExportCsvOptions {
  isPro: boolean;
  referenceEndDate: string;
  startDate?: string;
  endDate?: string;
  subjectId?: string;
  rangeKey: string;
}

export interface ExportCsvResult {
  exportedCount: number;
  filename: string;
}

export function exportStudySessionsCsv(
  sessions: StudySession[],
  options: ExportCsvOptions,
): ExportCsvResult {
  const freeFloorDate = addDaysIso(options.referenceEndDate, -6);

  const filtered = sessions.filter((session) => {
    const dateKey = extractSessionDateKey(session.finishedAt || session.startedAt);
    if (!options.isPro) {
      if (dateKey < freeFloorDate || dateKey > options.referenceEndDate) {
        return false;
      }
    } else if (options.rangeKey !== "all") {
      if (options.startDate && dateKey < options.startDate) {
        return false;
      }
      if (options.endDate && dateKey > options.endDate) {
        return false;
      }
    }
    if (options.subjectId && session.subjectId !== options.subjectId) {
      return false;
    }
    return true;
  });

  const headers = [
    "Data",
    "Horário",
    "Matéria",
    "Tópico",
    "Tipo de Estudo",
    "Duração (min)",
    "Questões",
    "Acertos",
    "Taxa de Acerto (%)",
  ];

  const rows = filtered.map((session) => {
    const dateKey = extractSessionDateKey(session.finishedAt || session.startedAt);
    const minutes = Math.max(0, Math.round(session.durationSeconds / 60));
    const accuracy =
      session.questionsAttempted > 0
        ? ((session.questionsCorrect * 100) / session.questionsAttempted)
            .toFixed(1)
            .replace(".", ",")
        : "";
    return [
      formatDateBr(dateKey),
      formatTimePtBr(session.finishedAt || session.startedAt),
      session.subjectName ?? "",
      session.topicName ?? "",
      STUDY_TYPE_PT_BR[session.studyType] ?? session.studyType,
      minutes,
      session.questionsAttempted,
      session.questionsCorrect,
      accuracy,
    ]
      .map(csvCell)
      .join(";");
  });

  const csvBody = "\uFEFF" + [headers.map(csvCell).join(";"), ...rows].join("\r\n");
  const blob = new Blob([csvBody], { type: "text/csv;charset=utf-8;" });
  const url = URL.createObjectURL(blob);
  const filename = `aprovaflow-sessoes-${options.endDate ?? options.referenceEndDate}.csv`;

  const link = document.createElement("a");
  link.href = url;
  link.setAttribute("download", filename);
  document.body.appendChild(link);
  link.click();
  document.body.removeChild(link);
  URL.revokeObjectURL(url);

  return {
    exportedCount: filtered.length,
    filename,
  };
}
