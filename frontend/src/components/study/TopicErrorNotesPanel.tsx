import { useEffect, useState } from "react";
import { Check, ExternalLink, RotateCcw, Trash2 } from "lucide-react";
import { Link } from "react-router-dom";
import { FlashcardFieldsForm } from "@/components/study/FlashcardFieldsForm";
import { Button } from "@/components/ui/button";
import { extractApiErrorMessage } from "@/lib/api";
import { cn } from "@/lib/utils";
import { isSafeExternalUrl } from "@/plans/types";
import {
  createTopicErrorNote,
  deleteTopicErrorNote,
  listErrorNotesOverview,
  listTopicErrorNotes,
  toggleErrorNoteResolved,
  type SaveTopicErrorNotePayload,
  type TopicErrorNote,
} from "@/study/errorNotesApi";

export interface ErrorNoteQuotaInfo {
  totalCount: number;
  maxNotes: number | null;
  canCreateMore: boolean;
}

interface TopicErrorNotesPanelProps {
  topicId: string;
  topicName: string;
  isPro?: boolean;
  initialNotes?: TopicErrorNote[];
  initialQuota?: ErrorNoteQuotaInfo | null;
  onNotesChanged?: (topicId: string, nextNotes: TopicErrorNote[], deltaTotal?: number) => void;
}

function formatShortBrDate(isoDate: string): string {
  const parts = isoDate.split("-");
  if (parts.length !== 3) {
    return isoDate;
  }
  return `${parts[2]}/${parts[1]}`;
}

export function TopicErrorNotesPanel({
  topicId,
  topicName,
  isPro,
  initialNotes,
  initialQuota = null,
  onNotesChanged,
}: TopicErrorNotesPanelProps) {
  const [notes, setNotes] = useState<TopicErrorNote[]>(initialNotes ?? []);
  const [quota, setQuota] = useState<ErrorNoteQuotaInfo | null>(initialQuota);
  const [loading, setLoading] = useState(initialNotes === undefined);
  const [busy, setBusy] = useState(false);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);

  useEffect(() => {
    if (initialNotes !== undefined) {
      setNotes(initialNotes);
      setLoading(false);
      return;
    }

    const controller = new AbortController();
    async function loadNotes() {
      setLoading(true);
      setErrorMessage(null);
      try {
        const [topicNotes, overviewResult] = await Promise.allSettled([
          listTopicErrorNotes(topicId, controller.signal),
          listErrorNotesOverview(undefined, controller.signal),
        ]);
        if (controller.signal.aborted) {
          return;
        }
        if (topicNotes.status === "fulfilled") {
          setNotes(topicNotes.value);
        } else {
          setErrorMessage(
            extractApiErrorMessage(topicNotes.reason, "Não foi possível carregar o caderno de erros."),
          );
        }
        if (overviewResult.status === "fulfilled") {
          setQuota({
            totalCount: overviewResult.value.totalCount,
            maxNotes: overviewResult.value.maxNotes,
            canCreateMore: overviewResult.value.canCreateMore,
          });
        }
      } finally {
        if (!controller.signal.aborted) {
          setLoading(false);
        }
      }
    }

    void loadNotes();
    return () => controller.abort();
  }, [topicId, initialNotes]);

  useEffect(() => {
    if (initialQuota !== undefined) {
      setQuota(initialQuota);
    }
  }, [initialQuota]);

  const resolvedIsPro = isPro ?? (quota !== null && quota.maxNotes === null);
  const freeLimitReached =
    quota !== null && quota.maxNotes !== null && quota.totalCount >= quota.maxNotes;

  async function handleCreate(payload: SaveTopicErrorNotePayload): Promise<boolean> {
    setErrorMessage(null);
    setBusy(true);
    try {
      const created = await createTopicErrorNote(topicId, payload);
      const nextNotes = [created, ...notes];
      setNotes(nextNotes);
      setQuota((prev) =>
        prev
          ? {
              ...prev,
              totalCount: prev.totalCount + 1,
              canCreateMore: prev.maxNotes === null || prev.totalCount + 1 < prev.maxNotes,
            }
          : prev,
      );
      onNotesChanged?.(topicId, nextNotes, 1);
      return true;
    } catch (err) {
      setErrorMessage(extractApiErrorMessage(err, "Não foi possível salvar a anotação."));
      return false;
    } finally {
      setBusy(false);
    }
  }

  async function handleToggleResolved(noteId: string) {
    setErrorMessage(null);
    setBusy(true);
    try {
      const updated = await toggleErrorNoteResolved(noteId);
      const nextNotes = notes.map((item) => (item.id === noteId ? updated : item));
      setNotes(nextNotes);
      onNotesChanged?.(topicId, nextNotes, 0);
    } catch (err) {
      setErrorMessage(extractApiErrorMessage(err, "Não foi possível atualizar a anotação."));
    } finally {
      setBusy(false);
    }
  }

  async function handleDelete(noteId: string) {
    setErrorMessage(null);
    setBusy(true);
    try {
      await deleteTopicErrorNote(noteId);
      const nextNotes = notes.filter((item) => item.id !== noteId);
      setNotes(nextNotes);
      setQuota((prev) =>
        prev
          ? {
              ...prev,
              totalCount: Math.max(0, prev.totalCount - 1),
              canCreateMore:
                prev.maxNotes === null || Math.max(0, prev.totalCount - 1) < prev.maxNotes,
            }
          : prev,
      );
      onNotesChanged?.(topicId, nextNotes, -1);
    } catch (err) {
      setErrorMessage(extractApiErrorMessage(err, "Não foi possível excluir a anotação."));
    } finally {
      setBusy(false);
    }
  }

  return (
    <section
      aria-label={`Caderno de erros de ${topicName}`}
      className="space-y-3 rounded-lg border border-border bg-muted/20 p-3.5 text-xs"
    >
      <div className="flex flex-wrap items-center justify-between gap-2">
        <span className="font-semibold text-foreground">
          Caderno de Erros — {topicName}
        </span>
        {quota?.maxNotes !== null && quota !== null && (
          <span className="text-[11px] text-muted-foreground">
            {quota.totalCount}/{quota.maxNotes} anotações no Free
          </span>
        )}
      </div>

      {freeLimitReached && quota?.maxNotes !== null && (
        <div className="flex flex-wrap items-center justify-between gap-2 rounded-md border border-amber-500/40 bg-amber-500/10 px-3 py-2 text-xs text-foreground">
          <span>
            {quota.totalCount}/{quota.maxNotes} anotações do plano Free utilizadas.
          </span>
          <Link to="/planos" className="font-semibold text-primary hover:underline">
            Ver plano Pro
          </Link>
        </div>
      )}

      {errorMessage && (
        <div
          role="alert"
          className="rounded-md border border-destructive/40 bg-destructive/10 px-3 py-2 text-xs text-destructive"
        >
          {errorMessage}
        </div>
      )}

      <FlashcardFieldsForm
        isPro={resolvedIsPro}
        busy={busy}
        disabled={freeLimitReached}
        submitLabel="Adicionar anotação"
        onValidationError={setErrorMessage}
        onSubmit={handleCreate}
      />

      {loading ? (
        <p className="text-muted-foreground">Carregando anotações...</p>
      ) : notes.length === 0 ? (
        <p className="text-muted-foreground">
          Nenhuma anotação de erro registrada neste tópico ainda.
        </p>
      ) : (
        <ul className="space-y-2">
          {notes.map((note) => (
            <li
              key={note.id}
              className={cn(
                "flex flex-wrap items-start justify-between gap-2 rounded-md border border-border bg-background p-2.5",
                note.resolved && "opacity-75",
              )}
            >
              <div className="min-w-0 flex-1 space-y-1">
                <div className="flex flex-wrap items-center gap-1.5">
                  <p
                    className={cn(
                      "font-medium text-foreground",
                      note.resolved && "line-through text-muted-foreground",
                    )}
                  >
                    {note.summary}
                  </p>
                  {note.cardType === "CLOZE" && (
                    <span className="rounded border border-primary/30 bg-primary/10 px-1.5 py-0.5 text-[10px] font-medium text-primary">
                      Lacuna
                    </span>
                  )}
                </div>

                {note.answer && (
                  <p className="text-[11px] font-medium text-emerald-700 dark:text-emerald-300">
                    Gabarito: {note.answer}
                  </p>
                )}

                {note.details && (
                  <p className="text-[11px] text-muted-foreground">{note.details}</p>
                )}

                <div className="flex flex-wrap items-center gap-3">
                  {isSafeExternalUrl(note.questionUrl) && (
                    <a
                      href={note.questionUrl}
                      target="_blank"
                      rel="noopener noreferrer"
                      className="inline-flex items-center gap-1 text-[11px] font-medium text-primary hover:underline"
                    >
                      Questão vinculada
                      <ExternalLink className="size-3" aria-hidden="true" />
                    </a>
                  )}
                  {!note.resolved && note.intervalDays !== undefined && note.intervalDays > 0 && note.nextReviewDate && (
                    <span className="text-[10px] text-muted-foreground">
                      Próx. revisão: {formatShortBrDate(note.nextReviewDate)}
                    </span>
                  )}
                </div>
              </div>

              <div className="flex shrink-0 items-center gap-1">
                <Button
                  type="button"
                  size="sm"
                  variant={note.resolved ? "ghost" : "outline"}
                  className="h-7 px-2 text-[11px]"
                  disabled={busy}
                  onClick={() => void handleToggleResolved(note.id)}
                >
                  {note.resolved ? (
                    <>
                      <RotateCcw className="size-3" aria-hidden="true" />
                      Reabrir
                    </>
                  ) : (
                    <>
                      <Check className="size-3" aria-hidden="true" />
                      Marcar revisado
                    </>
                  )}
                </Button>
                <Button
                  type="button"
                  size="icon"
                  variant="ghost"
                  className="size-7"
                  aria-label="Excluir anotação"
                  disabled={busy}
                  onClick={() => void handleDelete(note.id)}
                >
                  <Trash2 className="size-3.5" aria-hidden="true" />
                </Button>
              </div>
            </li>
          ))}
        </ul>
      )}
    </section>
  );
}
