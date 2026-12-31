import { useState, type FormEvent } from "react";
import { CalendarPlus, X } from "lucide-react";
import { Button } from "@/components/ui/button";
import { extractApiErrorMessage } from "@/lib/api";
import type { Subject, Topic } from "@/plans/types";
import { createTopicErrorNote } from "@/study/errorNotesApi";
import { validateQuestionMetrics } from "@/study/sessionFormHelpers";
import { recordStudySession } from "@/study/sessionsApi";
import { StudyTypeSelector } from "@/study/StudyTypeSelector";
import type { RecordedStudySessionResponse, StudyType } from "@/study/types";

interface ManualSessionModalProps {
  open: boolean;
  selectedTopic: Topic | null;
  selectedSubject: Subject | null;
  onClose: () => void;
  onSaved: (
    response: RecordedStudySessionResponse,
    errorNoteBlockedMessage?: string | null,
  ) => void;
}

function todayLocalIsoDate(): string {
  const now = new Date();
  const y = now.getFullYear();
  const m = String(now.getMonth() + 1).padStart(2, "0");
  const d = String(now.getDate()).padStart(2, "0");
  return `${y}-${m}-${d}`;
}

export function ManualSessionModal({
  open,
  selectedTopic,
  selectedSubject,
  onClose,
  onSaved,
}: ManualSessionModalProps) {
  const [dateInput, setDateInput] = useState(todayLocalIsoDate);
  const [timeInput, setTimeInput] = useState("09:00");
  const [hoursInput, setHoursInput] = useState("1");
  const [minutesInput, setMinutesInput] = useState("0");
  const [studyType, setStudyType] = useState<StudyType>("THEORY");
  const [questionsAttemptedInput, setQuestionsAttemptedInput] = useState("0");
  const [questionsCorrectInput, setQuestionsCorrectInput] = useState("0");
  const [errorNoteSummaryInput, setErrorNoteSummaryInput] = useState("");
  const [errorNoteDetailsInput, setErrorNoteDetailsInput] = useState("");
  const [submitting, setSubmitting] = useState(false);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);

  if (!open || !selectedTopic) {
    return null;
  }

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!selectedTopic) {
      return;
    }

    const parsedHours = Number(hoursInput);
    const parsedMinutes = Number(minutesInput);
    if (
      !Number.isInteger(parsedHours) ||
      !Number.isInteger(parsedMinutes) ||
      parsedHours < 0 ||
      parsedMinutes < 0 ||
      parsedHours > 24 ||
      parsedMinutes > 59
    ) {
      setErrorMessage("Informe horas (0 a 24) e minutos (0 a 59) inteiros.");
      return;
    }

    const durationSeconds = parsedHours * 3600 + parsedMinutes * 60;
    if (durationSeconds <= 0) {
      setErrorMessage("A duração do estudo manual deve ser maior que zero.");
      return;
    }

    const startedMs = new Date(`${dateInput}T${timeInput}:00`).getTime();
    if (!Number.isFinite(startedMs)) {
      setErrorMessage("Informe data e hora de início válidas.");
      return;
    }

    const metrics = validateQuestionMetrics(
      questionsAttemptedInput,
      questionsCorrectInput,
      { emptyAsZero: true },
    );
    if (!metrics.ok) {
      setErrorMessage(metrics.error);
      return;
    }

    const finishedMs = startedMs + durationSeconds * 1000;
    setErrorMessage(null);
    setSubmitting(true);
    try {
      const response = await recordStudySession({
        topicId: selectedTopic.id,
        studyType,
        durationSeconds,
        questionsAttempted: metrics.attempted,
        questionsCorrect: metrics.correct,
        startedAt: new Date(startedMs).toISOString(),
        finishedAt: new Date(finishedMs).toISOString(),
      });

      const trimmedSummary = errorNoteSummaryInput.trim();
      let errorNoteBlockedMessage: string | null = null;
      if (trimmedSummary.length > 0) {
        try {
          await createTopicErrorNote(selectedTopic.id, {
            summary: trimmedSummary,
            details: errorNoteDetailsInput.trim() || null,
            questionUrl: selectedTopic.externalQuestionsUrl,
          });
        } catch (noteErr) {
          errorNoteBlockedMessage = extractApiErrorMessage(
            noteErr,
            "Não foi possível salvar a anotação no Caderno de Erros.",
          );
        }
      }

      onSaved(response, errorNoteBlockedMessage);
    } catch (err) {
      setErrorMessage(
        extractApiErrorMessage(err, "Não foi possível registrar o estudo manual."),
      );
    } finally {
      setSubmitting(false);
    }
  }

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/50 px-4">
      <div
        role="dialog"
        aria-modal="true"
        aria-labelledby="manual-session-title"
        className="w-full max-w-md space-y-4 rounded-xl border border-border bg-background p-6 shadow-lg"
      >
        <div className="flex items-start justify-between gap-3">
          <div className="space-y-1">
            <h2 id="manual-session-title" className="flex items-center gap-2 text-lg font-semibold">
              <CalendarPlus className="size-5 text-primary" aria-hidden="true" />
              Registrar estudo manual
            </h2>
            <p className="text-xs text-muted-foreground">
              {selectedSubject ? `${selectedSubject.name} • ` : ""}
              {selectedTopic.name}
            </p>
          </div>
          <button
            type="button"
            aria-label="Fechar estudo manual"
            onClick={onClose}
            className="rounded-md p-1 text-muted-foreground hover:bg-accent hover:text-foreground"
          >
            <X className="size-4" aria-hidden="true" />
          </button>
        </div>

        {errorMessage && (
          <div
            role="alert"
            className="rounded-md border border-destructive/40 bg-destructive/10 px-3 py-2 text-sm text-destructive"
          >
            {errorMessage}
          </div>
        )}

        <form onSubmit={(e) => void handleSubmit(e)} className="space-y-4">
          <div className="grid grid-cols-2 gap-3">
            <div className="space-y-1">
              <label htmlFor="manual-date-input" className="block text-xs font-medium">
                Data
              </label>
              <input
                id="manual-date-input"
                type="date"
                required
                value={dateInput}
                onChange={(e) => setDateInput(e.target.value)}
                className="flex h-9 w-full rounded-md border border-input bg-background px-2.5 text-sm outline-none focus-visible:ring-[3px] focus-visible:ring-ring/50"
              />
            </div>
            <div className="space-y-1">
              <label htmlFor="manual-time-input" className="block text-xs font-medium">
                Hora de início
              </label>
              <input
                id="manual-time-input"
                type="time"
                required
                value={timeInput}
                onChange={(e) => setTimeInput(e.target.value)}
                className="flex h-9 w-full rounded-md border border-input bg-background px-2.5 text-sm outline-none focus-visible:ring-[3px] focus-visible:ring-ring/50"
              />
            </div>
          </div>

          <div className="grid grid-cols-2 gap-3">
            <div className="space-y-1">
              <label htmlFor="manual-hours-input" className="block text-xs font-medium">
                Horas
              </label>
              <input
                id="manual-hours-input"
                type="number"
                min={0}
                max={24}
                step={1}
                required
                value={hoursInput}
                onChange={(e) => setHoursInput(e.target.value)}
                className="flex h-9 w-full rounded-md border border-input bg-background px-2.5 text-sm outline-none focus-visible:ring-[3px] focus-visible:ring-ring/50"
              />
            </div>
            <div className="space-y-1">
              <label htmlFor="manual-minutes-input" className="block text-xs font-medium">
                Minutos
              </label>
              <input
                id="manual-minutes-input"
                type="number"
                min={0}
                max={59}
                step={1}
                required
                value={minutesInput}
                onChange={(e) => setMinutesInput(e.target.value)}
                className="flex h-9 w-full rounded-md border border-input bg-background px-2.5 text-sm outline-none focus-visible:ring-[3px] focus-visible:ring-ring/50"
              />
            </div>
          </div>

          <StudyTypeSelector value={studyType} onChange={setStudyType} />

          <div className="grid grid-cols-2 gap-3">
            <div className="space-y-1">
              <label htmlFor="manual-attempted-input" className="block text-xs font-medium">
                Questões resolvidas
              </label>
              <input
                id="manual-attempted-input"
                type="number"
                min={0}
                step={1}
                value={questionsAttemptedInput}
                onChange={(e) => setQuestionsAttemptedInput(e.target.value)}
                className="flex h-9 w-full rounded-md border border-input bg-background px-2.5 text-sm outline-none focus-visible:ring-[3px] focus-visible:ring-ring/50"
              />
            </div>
            <div className="space-y-1">
              <label htmlFor="manual-correct-input" className="block text-xs font-medium">
                Acertos
              </label>
              <input
                id="manual-correct-input"
                type="number"
                min={0}
                step={1}
                value={questionsCorrectInput}
                onChange={(e) => setQuestionsCorrectInput(e.target.value)}
                className="flex h-9 w-full rounded-md border border-input bg-background px-2.5 text-sm outline-none focus-visible:ring-[3px] focus-visible:ring-ring/50"
              />
            </div>
          </div>

          <div className="space-y-2 rounded-lg border border-border/80 bg-muted/20 p-3">
            <input
              aria-label="Anotar erro ou pegadinha (opcional)"
              type="text"
              maxLength={600}
              placeholder="Pergunta / Frente do flashcard (opcional)"
              value={errorNoteSummaryInput}
              onChange={(e) => setErrorNoteSummaryInput(e.target.value)}
              className="flex h-8 w-full rounded-md border border-input bg-background px-2.5 text-xs outline-none focus-visible:ring-[3px] focus-visible:ring-ring/50"
            />
            <input
              aria-label="Detalhes do erro (opcional)"
              type="text"
              maxLength={2000}
              placeholder="Resposta correta / explicação (verso, opcional)"
              value={errorNoteDetailsInput}
              onChange={(e) => setErrorNoteDetailsInput(e.target.value)}
              className="flex h-8 w-full rounded-md border border-input bg-background px-2.5 text-xs outline-none focus-visible:ring-[3px] focus-visible:ring-ring/50"
            />
          </div>

          <div className="flex flex-wrap justify-end gap-2 pt-1">
            <Button type="button" variant="ghost" disabled={submitting} onClick={onClose}>
              Cancelar
            </Button>
            <Button type="submit" disabled={submitting}>
              {submitting ? "Salvando..." : "Salvar estudo manual"}
            </Button>
          </div>
        </form>
      </div>
    </div>
  );
}
