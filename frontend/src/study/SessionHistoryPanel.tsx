import { useState } from "react";
import { CalendarClock, CheckCircle2, History, Pencil, Sparkles, Trash2 } from "lucide-react";
import type { PlanEntitlements } from "@/auth/types";
import { useProCheckout } from "@/auth/useProCheckout";
import { Button } from "@/components/ui/button";
import { extractApiErrorMessage } from "@/lib/api";
import { EditSessionModal } from "./EditSessionModal";
import { formatAccuracyOrDash } from "./fatigue";
import { formatDateTimePtBr, formatDurationLabel } from "./sessionFormHelpers";
import { deleteStudySession } from "./sessionsApi";
import {
  REVIEW_STATUS_LABELS,
  STUDY_TYPE_LABELS,
  type DeletedStudySessionResponse,
  type RecordedStudySessionResponse,
  type StudySession,
} from "./types";

export interface SessionHistoryPanelProps {
  sessions: StudySession[];
  loading: boolean;
  error: string | null;
  entitlements: PlanEntitlements | null;
  onRetryLoad: () => void;
  onSessionUpdated: (recorded: RecordedStudySessionResponse) => void;
  onSessionDeleted: (deleted: DeletedStudySessionResponse) => void;
}

export function SessionHistoryPanel({
  sessions,
  loading,
  error,
  entitlements,
  onRetryLoad,
  onSessionUpdated,
  onSessionDeleted,
}: SessionHistoryPanelProps) {
  const [feedback, setFeedback] = useState<string | null>(null);
  const [actionError, setActionError] = useState<string | null>(null);
  const { startingCheckout, startCheckout } = useProCheckout(setActionError);

  const [pendingDeleteId, setPendingDeleteId] = useState<string | null>(null);
  const [deletingId, setDeletingId] = useState<string | null>(null);
  const [editingSession, setEditingSession] = useState<StudySession | null>(null);

  const isProPlan =
    entitlements?.planType === "PRO" || entitlements?.sessionHistoryDays === null;
  const freeWindowDays = entitlements?.sessionHistoryDays ?? 7;

  function handleSavedEdit(recorded: RecordedStudySessionResponse) {
    onSessionUpdated(recorded);
    setFeedback(
      `Sessão atualizada — revisão recalculada para ${REVIEW_STATUS_LABELS[recorded.reviewSchedule.status]}.`,
    );
    setEditingSession(null);
  }

  async function handleConfirmDelete(sessionId: string) {
    setDeletingId(sessionId);
    setActionError(null);
    setFeedback(null);
    try {
      const deleted = await deleteStudySession(sessionId);
      setPendingDeleteId(null);
      onSessionDeleted(deleted);
      setFeedback("Sessão excluída — revisão e ofensiva recalculadas.");
    } catch (err) {
      setActionError(extractApiErrorMessage(err, "Não foi possível excluir a sessão."));
    } finally {
      setDeletingId(null);
    }
  }

  return (
    <section
      aria-label="Histórico de Sessões"
      className="space-y-4 rounded-xl border border-border p-5"
    >
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div className="space-y-1">
          <div className="flex items-center gap-2">
            <History className="size-4 text-primary" aria-hidden="true" />
            <h2 className="text-lg font-semibold tracking-tight">Histórico de Sessões</h2>
            <span className="rounded-full bg-muted px-2 py-0.5 text-xs font-medium text-muted-foreground">
              {sessions.length}
            </span>
          </div>
          <p className="text-xs text-muted-foreground">
            {isProPlan
              ? "Histórico completo liberado (plano Pro)."
              : `Exibindo sessões dos últimos ${freeWindowDays} dias (plano Free).`}
          </p>
        </div>

        {!isProPlan && (
          <Button
            type="button"
            variant="outline"
            size="sm"
            disabled={startingCheckout}
            onClick={() => void startCheckout()}
          >
            <Sparkles className="size-3.5" aria-hidden="true" />
            {startingCheckout ? "Abrindo checkout..." : "Desbloquear histórico completo (Pro)"}
          </Button>
        )}
      </div>

      {feedback && (
        <div
          role="status"
          className="flex items-center gap-2 rounded-lg border border-emerald-500/40 bg-emerald-500/10 px-3 py-2 text-xs text-foreground"
        >
          <CheckCircle2 className="size-4 shrink-0 text-emerald-600" aria-hidden="true" />
          <span>{feedback}</span>
        </div>
      )}

      {actionError && (
        <div
          role="alert"
          className="rounded-lg border border-destructive/40 bg-destructive/10 px-3 py-2 text-xs text-destructive"
        >
          {actionError}
        </div>
      )}

      {loading ? (
        <p role="status" className="text-sm text-muted-foreground">
          Carregando histórico de sessões...
        </p>
      ) : error ? (
        <div className="flex flex-wrap items-center justify-between gap-2 rounded-lg border border-border bg-muted/30 px-3 py-2.5 text-xs text-muted-foreground">
          <span>{error}</span>
          <Button type="button" size="sm" variant="outline" onClick={onRetryLoad}>
            Tentar novamente
          </Button>
        </div>
      ) : sessions.length === 0 ? (
        <p className="rounded-lg border border-dashed border-border p-4 text-center text-sm text-muted-foreground">
          Nenhuma sessão registrada neste período. Use o cronômetro acima para criar seu histórico.
        </p>
      ) : (
        <ul className="divide-y divide-border rounded-lg border border-border">
          {sessions.map((session) => {
            const subjectLabel = session.subjectName ?? "Matéria";
            const topicLabel = session.topicName ?? "Tópico estudado";
            const isDeletingThis = deletingId === session.id;
            const awaitingDeleteConfirm = pendingDeleteId === session.id;

            return (
              <li
                key={session.id}
                className="flex flex-col gap-3 p-4 sm:flex-row sm:items-center sm:justify-between"
              >
                <div className="min-w-0 space-y-1">
                  <div className="flex flex-wrap items-center gap-2">
                    <span
                      className="size-2.5 shrink-0 rounded-full"
                      style={{ backgroundColor: session.subjectColorHex ?? "#64748b" }}
                      aria-hidden="true"
                    />
                    <span className="truncate font-medium text-foreground">
                      {subjectLabel} · {topicLabel}
                    </span>
                    {session.planName && (
                      <span className="rounded bg-muted px-1.5 py-0.5 text-[11px] text-muted-foreground">
                        {session.planName}
                      </span>
                    )}
                  </div>

                  <div className="flex flex-wrap items-center gap-x-3 gap-y-1 text-xs text-muted-foreground">
                    <span className="rounded border border-border px-1.5 py-0.5 font-medium text-foreground">
                      {STUDY_TYPE_LABELS[session.studyType]}
                    </span>
                    <span>{formatDurationLabel(session.durationSeconds)}</span>
                    <span>
                      {session.questionsAttempted > 0
                        ? `${session.questionsCorrect}/${session.questionsAttempted} questões (${formatAccuracyOrDash(session.accuracyRate)})`
                        : "Sem questões"}
                    </span>
                    <span className="inline-flex items-center gap-1">
                      <CalendarClock className="size-3.5" aria-hidden="true" />
                      {formatDateTimePtBr(session.finishedAt)}
                    </span>
                  </div>
                </div>

                <div className="flex shrink-0 flex-wrap items-center gap-2">
                  {awaitingDeleteConfirm ? (
                    <>
                      <Button
                        type="button"
                        size="sm"
                        variant="destructive"
                        disabled={isDeletingThis}
                        onClick={() => void handleConfirmDelete(session.id)}
                      >
                        {isDeletingThis ? "Excluindo..." : "Confirmar exclusão"}
                      </Button>
                      <Button
                        type="button"
                        size="sm"
                        variant="ghost"
                        disabled={isDeletingThis}
                        onClick={() => setPendingDeleteId(null)}
                      >
                        Cancelar
                      </Button>
                    </>
                  ) : (
                    <>
                      <Button
                        type="button"
                        size="sm"
                        variant="outline"
                        onClick={() => {
                          setActionError(null);
                          setFeedback(null);
                          setEditingSession(session);
                        }}
                      >
                        <Pencil className="size-3.5" aria-hidden="true" />
                        Editar
                      </Button>
                      <Button
                        type="button"
                        size="sm"
                        variant="ghost"
                        onClick={() => {
                          setPendingDeleteId(session.id);
                          setActionError(null);
                        }}
                      >
                        <Trash2 className="size-3.5" aria-hidden="true" />
                        Excluir
                      </Button>
                    </>
                  )}
                </div>
              </li>
            );
          })}
        </ul>
      )}

      {editingSession && (
        <EditSessionModal
          key={editingSession.id}
          session={editingSession}
          onClose={() => setEditingSession(null)}
          onSaved={handleSavedEdit}
        />
      )}
    </section>
  );
}
