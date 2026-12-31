import { useEffect, useState, type FormEvent } from "react";
import { Button } from "@/components/ui/button";
import { extractApiErrorMessage } from "@/lib/api";
import { listStudyPlans, listSubjects, listTopics } from "@/plans/studyPlansApi";
import { updateStudySession } from "./sessionsApi";
import {
  toLocalDateTimeInputValue,
  validateQuestionMetrics,
} from "./sessionFormHelpers";
import { StudyTypeSelector } from "./StudyTypeSelector";
import type {
  RecordedStudySessionResponse,
  StudySession,
  StudyType,
  UpdateStudySessionPayload,
} from "./types";

interface CatalogTopicOption {
  id: string;
  label: string;
}

export interface EditSessionModalProps {
  session: StudySession;
  onClose: () => void;
  onSaved: (recorded: RecordedStudySessionResponse) => void;
}

function computePreviewStartedAt(
  finishedAtInput: string,
  minutesInput: string,
): string | null {
  const parsedMinutes = Number(minutesInput);
  if (!Number.isInteger(parsedMinutes) || parsedMinutes < 1) {
    return null;
  }
  const finishedDate = new Date(finishedAtInput);
  if (!finishedAtInput || Number.isNaN(finishedDate.getTime())) {
    return null;
  }
  const startedIso = new Date(
    finishedDate.getTime() - parsedMinutes * 60_000,
  ).toISOString();
  return toLocalDateTimeInputValue(startedIso);
}

export function EditSessionModal({
  session,
  onClose,
  onSaved,
}: EditSessionModalProps) {
  const initialMinutes = Math.max(1, Math.round(session.durationSeconds / 60));
  const initialFinishedAtInput = toLocalDateTimeInputValue(session.finishedAt);

  const [topicId, setTopicId] = useState(session.topicId);
  const [studyType, setStudyType] = useState<StudyType>(session.studyType);
  const [minutesInput, setMinutesInput] = useState(String(initialMinutes));
  const [attemptedInput, setAttemptedInput] = useState(
    String(session.questionsAttempted),
  );
  const [correctInput, setCorrectInput] = useState(
    String(session.questionsCorrect),
  );
  const [startedAtInput, setStartedAtInput] = useState(() =>
    toLocalDateTimeInputValue(session.startedAt),
  );
  const [finishedAtInput, setFinishedAtInput] = useState(
    initialFinishedAtInput,
  );
  const [startedAtManuallyEdited, setStartedAtManuallyEdited] = useState(false);

  const [catalogTopics, setCatalogTopics] = useState<CatalogTopicOption[]>([]);
  const [loadingCatalogTopics, setLoadingCatalogTopics] = useState(true);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    const controller = new AbortController();
    let active = true;

    async function loadFullCatalogTopics() {
      setLoadingCatalogTopics(true);
      try {
        const plans = await listStudyPlans(controller.signal);
        const subjectsPerPlan = await Promise.all(
          plans.map(async (plan) => ({
            plan,
            subjects: await listSubjects(plan.id, controller.signal),
          })),
        );
        const topicGroups = await Promise.all(
          subjectsPerPlan.flatMap(({ plan, subjects }) =>
            subjects.map(async (subject) => ({
              plan,
              subject,
              topics: await listTopics(subject.id, controller.signal),
            })),
          ),
        );
        if (!active) {
          return;
        }
        setCatalogTopics(
          topicGroups.flatMap(({ plan, subject, topics }) =>
            topics.map((topic) => ({
              id: topic.id,
              label:
                plans.length > 1
                  ? `${plan.name} · ${subject.name} — ${topic.name}`
                  : `${subject.name} — ${topic.name}`,
            })),
          ),
        );
      } catch (err) {
        if (err instanceof DOMException && err.name === "AbortError") {
          return;
        }
        // Fallback keeps the current topic selectable if catalog lookup fails.
      } finally {
        if (active) {
          setLoadingCatalogTopics(false);
        }
      }
    }

    void loadFullCatalogTopics();

    return () => {
      active = false;
      controller.abort();
    };
  }, []);

  const fallbackLabel =
    [session.planName, session.subjectName, session.topicName]
      .filter(Boolean)
      .join(" · ") || "Tópico atual";
  const topicOptions = catalogTopics.some(
    (option) => option.id === session.topicId,
  )
    ? catalogTopics
    : [{ id: session.topicId, label: fallbackLabel }, ...catalogTopics];

  function handleMinutesChange(nextMinutes: string) {
    setMinutesInput(nextMinutes);
    if (!startedAtManuallyEdited) {
      const preview = computePreviewStartedAt(finishedAtInput, nextMinutes);
      if (preview !== null) {
        setStartedAtInput(preview);
      }
    }
  }

  function handleFinishedAtChange(nextFinished: string) {
    setFinishedAtInput(nextFinished);
    if (!startedAtManuallyEdited) {
      const preview = computePreviewStartedAt(nextFinished, minutesInput);
      if (preview !== null) {
        setStartedAtInput(preview);
      }
    }
  }

  function handleStartedAtChange(nextStarted: string) {
    setStartedAtManuallyEdited(true);
    setStartedAtInput(nextStarted);
  }

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();

    const parsedMinutes = Number(minutesInput);
    if (!Number.isInteger(parsedMinutes) || parsedMinutes < 1) {
      setError("Informe uma duração válida de pelo menos 1 minuto.");
      return;
    }

    const metrics = validateQuestionMetrics(attemptedInput, correctInput);
    if (!metrics.ok) {
      setError(metrics.error);
      return;
    }

    const startedDate = new Date(startedAtInput);
    const finishedDate = new Date(finishedAtInput);
    if (
      !startedAtInput ||
      !finishedAtInput ||
      Number.isNaN(startedDate.getTime()) ||
      Number.isNaN(finishedDate.getTime())
    ) {
      setError("Informe datas e horários válidos de início e término.");
      return;
    }
    if (finishedDate.getTime() < startedDate.getTime()) {
      setError("O término da sessão não pode ser anterior ao horário de início.");
      return;
    }

    const resolvedDurationSeconds =
      parsedMinutes === initialMinutes && session.durationSeconds % 60 !== 0
        ? session.durationSeconds
        : parsedMinutes * 60;

    const payload: UpdateStudySessionPayload = {
      topicId: topicId || session.topicId,
      studyType,
      durationSeconds: resolvedDurationSeconds,
      questionsAttempted: metrics.attempted,
      questionsCorrect: metrics.correct,
    };

    if (startedAtManuallyEdited) {
      payload.startedAt = startedDate.toISOString();
    }
    if (finishedAtInput !== initialFinishedAtInput) {
      payload.finishedAt = finishedDate.toISOString();
      if (!startedAtManuallyEdited) {
        payload.startedAt = new Date(
          finishedDate.getTime() - resolvedDurationSeconds * 1000,
        ).toISOString();
      }
    }

    setSaving(true);
    setError(null);

    try {
      const recorded = await updateStudySession(session.id, payload);
      onSaved(recorded);
    } catch (err) {
      setError(
        extractApiErrorMessage(err, "Não foi possível atualizar a sessão."),
      );
    } finally {
      setSaving(false);
    }
  }

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/50 px-4">
      <div
        role="dialog"
        aria-modal="true"
        aria-labelledby="edit-session-modal-title"
        className="w-full max-w-md space-y-5 rounded-xl border border-border bg-background p-6 shadow-lg"
      >
        <div className="space-y-1">
          <h2 id="edit-session-modal-title" className="text-lg font-semibold">
            Editar sessão
          </h2>
          <p className="text-xs text-muted-foreground">
            Revisões e ofensiva são recalculadas automaticamente após salvar.
          </p>
        </div>

        {error && (
          <div
            role="alert"
            className="rounded-md border border-destructive/40 bg-destructive/10 px-3 py-2 text-sm text-destructive"
          >
            {error}
          </div>
        )}

        <form onSubmit={(e) => void handleSubmit(e)} className="space-y-4">
          <div className="space-y-1.5">
            <label htmlFor="edit-session-topic" className="block text-sm font-medium">
              Tópico
            </label>
            <select
              id="edit-session-topic"
              value={topicId}
              onChange={(e) => setTopicId(e.target.value)}
              className="flex h-9 w-full rounded-md border border-input bg-background px-3 py-1 text-sm outline-none focus-visible:ring-[3px] focus-visible:ring-ring/50"
            >
              {topicOptions.map((option) => (
                <option key={option.id} value={option.id}>
                  {option.label}
                </option>
              ))}
            </select>
            {loadingCatalogTopics && (
              <p className="text-[11px] text-muted-foreground">
                Carregando tópicos de outras matérias e editais...
              </p>
            )}
          </div>

          <StudyTypeSelector
            value={studyType}
            onChange={setStudyType}
            disabled={saving}
          />

          <div className="grid grid-cols-3 gap-3">
            <div className="space-y-1.5">
              <label htmlFor="edit-session-minutes" className="block text-sm font-medium">
                Duração (minutos)
              </label>
              <input
                id="edit-session-minutes"
                type="number"
                min={1}
                step={1}
                value={minutesInput}
                onChange={(e) => handleMinutesChange(e.target.value)}
                className="flex h-9 w-full rounded-md border border-input bg-background px-3 py-1 text-sm outline-none focus-visible:ring-[3px] focus-visible:ring-ring/50"
              />
            </div>

            <div className="space-y-1.5">
              <label htmlFor="edit-session-attempted" className="block text-sm font-medium">
                Resolvidas
              </label>
              <input
                id="edit-session-attempted"
                type="number"
                min={0}
                step={1}
                value={attemptedInput}
                onChange={(e) => setAttemptedInput(e.target.value)}
                className="flex h-9 w-full rounded-md border border-input bg-background px-3 py-1 text-sm outline-none focus-visible:ring-[3px] focus-visible:ring-ring/50"
              />
            </div>

            <div className="space-y-1.5">
              <label htmlFor="edit-session-correct" className="block text-sm font-medium">
                Acertos
              </label>
              <input
                id="edit-session-correct"
                type="number"
                min={0}
                step={1}
                value={correctInput}
                onChange={(e) => setCorrectInput(e.target.value)}
                className="flex h-9 w-full rounded-md border border-input bg-background px-3 py-1 text-sm outline-none focus-visible:ring-[3px] focus-visible:ring-ring/50"
              />
            </div>
          </div>

          <div className="grid grid-cols-1 gap-3 sm:grid-cols-2">
            <div className="space-y-1.5">
              <label htmlFor="edit-session-started-at" className="block text-sm font-medium">
                Data e hora de início
              </label>
              <input
                id="edit-session-started-at"
                type="datetime-local"
                value={startedAtInput}
                onChange={(e) => handleStartedAtChange(e.target.value)}
                className="flex h-9 w-full rounded-md border border-input bg-background px-3 py-1 text-sm outline-none focus-visible:ring-[3px] focus-visible:ring-ring/50"
              />
            </div>

            <div className="space-y-1.5">
              <label htmlFor="edit-session-finished-at" className="block text-sm font-medium">
                Data e hora de término
              </label>
              <input
                id="edit-session-finished-at"
                type="datetime-local"
                value={finishedAtInput}
                onChange={(e) => handleFinishedAtChange(e.target.value)}
                className="flex h-9 w-full rounded-md border border-input bg-background px-3 py-1 text-sm outline-none focus-visible:ring-[3px] focus-visible:ring-ring/50"
              />
            </div>
          </div>

          <div className="flex flex-wrap items-center justify-end gap-2 pt-2">
            <Button
              type="button"
              variant="ghost"
              disabled={saving}
              onClick={onClose}
            >
              Cancelar
            </Button>
            <Button type="submit" disabled={saving}>
              {saving ? "Salvando..." : "Salvar alterações"}
            </Button>
          </div>
        </form>
      </div>
    </div>
  );
}
