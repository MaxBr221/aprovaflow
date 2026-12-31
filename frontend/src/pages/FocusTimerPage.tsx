import { useCallback, useEffect, useState, type FormEvent } from "react";
import {
  AlertTriangle,
  CalendarPlus,
  CheckCircle2,
  Download,
  ExternalLink,
  Maximize2,
  Minimize2,
  Pause,
  Play,
  RotateCcw,
  Square,
  Timer,
} from "lucide-react";
import { Link, useSearchParams } from "react-router-dom";
import { useAuth } from "@/auth/AuthContext";
import { getMyEntitlements } from "@/auth/entitlementsApi";
import type { PlanEntitlements } from "@/auth/types";
import { Button } from "@/components/ui/button";
import { PageLoadingSkeleton } from "@/components/ui/PageLoadingSkeleton";
import { useOptionalToast } from "@/components/ui/ToastContext";
import { extractApiErrorMessage } from "@/lib/api";
import { cn } from "@/lib/utils";
import { listStudyPlans, listSubjects, listTopics } from "@/plans/studyPlansApi";
import { isSafeExternalUrl, type StudyPlan, type Subject, type Topic } from "@/plans/types";
import {
  PomodoroActionControls,
  PomodoroControlsPanel,
} from "@/study/PomodoroControlsPanel";
import { SessionHistoryPanel } from "@/study/SessionHistoryPanel";
import { formatCountdownDisplay } from "@/study/pomodoro";
import { validateQuestionMetrics } from "@/study/sessionFormHelpers";
import { StudyTypeSelector } from "@/study/StudyTypeSelector";
import { ManualSessionModal } from "@/study/ManualSessionModal";
import { createTopicErrorNote } from "@/study/errorNotesApi";
import { listStudySessions, recordStudySession } from "@/study/sessionsApi";
import {
  FATIGUE_LEVEL_METADATA,
  formatAccuracyOrDash,
  formatDropPoints,
  formatOneDecimalPtBr,
} from "@/study/fatigue";
import {
  IMPORTED_SOURCE_LABELS,
  normalizeQuestionsUrlForMatch,
  parseImportedScoreboardFromSearch,
} from "@/study/scoreboardImport";
import {
  computeElapsedMs,
  computeSessionDurationSeconds,
  formatTimerDisplay,
} from "@/study/timer";
import { useFocusTimer } from "@/study/FocusTimerContext";
import {
  REVIEW_STATUS_LABELS,
  type DeletedStudySessionResponse,
  type RecordedStudySessionResponse,
  type StudySession,
  type StudyType,
} from "@/study/types";

export function FocusTimerPage() {
  const [searchParams] = useSearchParams();
  const requestedTopicId = searchParams.get("topicId");
  const requestedManualMode = searchParams.get("mode") === "manual";
  const searchParamsKey = searchParams.toString();
  const { updateStudyStreak } = useAuth();

  const [plans, setPlans] = useState<StudyPlan[]>([]);
  const [subjects, setSubjects] = useState<Subject[]>([]);
  const [topics, setTopics] = useState<Topic[]>([]);
  const [selectedPlanId, setSelectedPlanId] = useState<string>("");
  const [selectedSubjectId, setSelectedSubjectId] = useState<string>("");
  const [selectedTopicId, setSelectedTopicId] = useState<string>("");

  const [loadingCatalog, setLoadingCatalog] = useState(true);
  const [loadError, setLoadError] = useState<string | null>(null);
  const [historySessions, setHistorySessions] = useState<StudySession[]>([]);
  const [historyLoading, setHistoryLoading] = useState(true);
  const [historyError, setHistoryError] = useState<string | null>(null);
  const [entitlements, setEntitlements] = useState<PlanEntitlements | null>(null);

  const {
    timerState,
    displayElapsedMs,
    activeSelection,
    importedScoreboard,
    preferences,
    pomodoroState,
    remainingPhaseMs,
    fatigueGuidance,
    start,
    pause,
    resume,
    discard,
    setActiveSelection,
    setImportedScoreboard,
    setMode,
    selectPreset,
    enableCustomMode,
    updateCustomDurations,
    toggleSound,
    startBreak,
    toggleBreakPause,
    skipBreakToReadyFocus,
    zenMode,
    toggleZenMode,
  } = useFocusTimer();
  const { showToast } = useOptionalToast();

  const [modalOpen, setModalOpen] = useState(false);
  const [manualModalOpen, setManualModalOpen] = useState(false);
  const [finalFinishedAtMs, setFinalFinishedAtMs] = useState<number | null>(null);
  const [studyType, setStudyType] = useState<StudyType>("QUESTIONS");
  const [questionsAttemptedInput, setQuestionsAttemptedInput] = useState("0");
  const [questionsCorrectInput, setQuestionsCorrectInput] = useState("0");
  const [errorNoteSummaryInput, setErrorNoteSummaryInput] = useState("");
  const [errorNoteDetailsInput, setErrorNoteDetailsInput] = useState("");
  const [submitting, setSubmitting] = useState(false);
  const [modalError, setModalError] = useState<string | null>(null);
  const [lastRecorded, setLastRecorded] = useState<RecordedStudySessionResponse | null>(null);
  const [hasInvalidPomodoroCustom, setHasInvalidPomodoroCustom] = useState(false);

  const selectedTopic = topics.find((topic) => topic.id === selectedTopicId) ?? null;
  const selectedSubject =
    subjects.find((subject) => subject.id === selectedSubjectId) ?? null;
  const isTimerActive =
    timerState.status !== "idle" || pomodoroState.phase !== "idle" || modalOpen;

  useEffect(() => {
    if (requestedManualMode && !loadingCatalog && selectedTopic && timerState.status === "idle") {
      setManualModalOpen(true);
    }
  }, [requestedManualMode, loadingCatalog, selectedTopic, timerState.status]);

  // Aplica placar importado via query string da URL
  useEffect(() => {
    const importedFromUrl = parseImportedScoreboardFromSearch(searchParamsKey);
    if (!importedFromUrl) {
      return;
    }
    setImportedScoreboard(importedFromUrl);
  }, [searchParamsKey, setImportedScoreboard]);

  // Sincroniza campos locais quando um placar é importado (URL ou postMessage)
  useEffect(() => {
    if (!importedScoreboard) {
      return;
    }
    setStudyType("QUESTIONS");
    setQuestionsAttemptedInput(String(importedScoreboard.attempted));
    setQuestionsCorrectInput(String(importedScoreboard.correct));
  }, [importedScoreboard]);

  // Carrega editais iniciais preservando tópico do cronômetro ativo ou resolvendo ?topicId= / ?sourceUrl=
  useEffect(() => {
    const controller = new AbortController();
    const lockedSelection = timerState.status !== "idle" ? activeSelection : null;
    const urlImportedSource = parseImportedScoreboardFromSearch(searchParamsKey)?.sourceUrl ?? null;
    const normalizedTargetUrl =
      !lockedSelection && !requestedTopicId
        ? normalizeQuestionsUrlForMatch(urlImportedSource)
        : null;

    async function loadInitial() {
      try {
        setLoadingCatalog(true);
        setLoadError(null);
        const loadedPlans = await listStudyPlans(controller.signal);
        if (controller.signal.aborted) {
          return;
        }
        setPlans(loadedPlans);

        if (loadedPlans.length === 0) {
          setSubjects([]);
          setTopics([]);
          return;
        }

        if (lockedSelection && loadedPlans.some((plan) => plan.id === lockedSelection.planId)) {
          const planSubjects = await listSubjects(lockedSelection.planId, controller.signal);
          if (controller.signal.aborted) {
            return;
          }
          if (planSubjects.some((subject) => subject.id === lockedSelection.subjectId)) {
            const subjectTopics = await listTopics(lockedSelection.subjectId, controller.signal);
            if (controller.signal.aborted) {
              return;
            }
            if (subjectTopics.some((topic) => topic.id === lockedSelection.topicId)) {
              setSelectedPlanId(lockedSelection.planId);
              setSubjects(planSubjects);
              setSelectedSubjectId(lockedSelection.subjectId);
              setTopics(subjectTopics);
              setSelectedTopicId(lockedSelection.topicId);
              return;
            }
          }
        }

        const orderedPlans = [...loadedPlans].sort(
          (a, b) => Number(b.active) - Number(a.active),
        );

        if (requestedTopicId || normalizedTargetUrl) {
          for (const plan of orderedPlans) {
            const planSubjects = await listSubjects(plan.id, controller.signal);
            for (const subject of planSubjects) {
              const subjectTopics = await listTopics(subject.id, controller.signal);
              const matchedTopic = subjectTopics.find((topic) =>
                requestedTopicId
                  ? topic.id === requestedTopicId
                  : normalizeQuestionsUrlForMatch(topic.externalQuestionsUrl) ===
                    normalizedTargetUrl,
              );
              if (matchedTopic) {
                if (controller.signal.aborted) {
                  return;
                }
                setSelectedPlanId(plan.id);
                setSubjects(planSubjects);
                setSelectedSubjectId(subject.id);
                setTopics(subjectTopics);
                setSelectedTopicId(matchedTopic.id);
                setActiveSelection({
                  planId: plan.id,
                  subjectId: subject.id,
                  topicId: matchedTopic.id,
                  topicName: matchedTopic.name,
                });
                return;
              }
            }
          }
        }

        const defaultPlan = orderedPlans[0];
        const planSubjects = await listSubjects(defaultPlan.id, controller.signal);
        if (controller.signal.aborted) {
          return;
        }
        setSelectedPlanId(defaultPlan.id);
        setSubjects(planSubjects);

        const defaultSubject = planSubjects[0];
        if (!defaultSubject) {
          setSelectedSubjectId("");
          setTopics([]);
          setSelectedTopicId("");
          return;
        }

        const subjectTopics = await listTopics(defaultSubject.id, controller.signal);
        if (controller.signal.aborted) {
          return;
        }
        setSelectedSubjectId(defaultSubject.id);
        setTopics(subjectTopics);
        const defaultTopic = subjectTopics[0] ?? null;
        setSelectedTopicId(defaultTopic?.id ?? "");
        if (defaultTopic) {
          setActiveSelection({
            planId: defaultPlan.id,
            subjectId: defaultSubject.id,
            topicId: defaultTopic.id,
            topicName: defaultTopic.name,
          });
        }
      } catch (err) {
        if (!controller.signal.aborted) {
          setLoadError(
            extractApiErrorMessage(err, "Não foi possível carregar editais e tópicos."),
          );
        }
      } finally {
        if (!controller.signal.aborted) {
          setLoadingCatalog(false);
        }
      }
    }

    void loadInitial();
    return () => controller.abort();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [requestedTopicId, searchParamsKey]);

  const loadHistory = useCallback(async (signal?: AbortSignal) => {
    setHistoryLoading(true);
    setHistoryError(null);
    try {
      const [loadedSessions, loadedEntitlements] = await Promise.all([
        listStudySessions(signal),
        getMyEntitlements(signal).catch(() => null),
      ]);
      if (signal?.aborted) {
        return;
      }
      setHistorySessions(loadedSessions);
      setEntitlements(loadedEntitlements);
    } catch (err) {
      if (!signal?.aborted) {
        setHistoryError(
          extractApiErrorMessage(err, "Não foi possível carregar o histórico de sessões."),
        );
      }
    } finally {
      if (!signal?.aborted) {
        setHistoryLoading(false);
      }
    }
  }, []);

  useEffect(() => {
    const controller = new AbortController();
    void loadHistory(controller.signal);
    return () => controller.abort();
  }, [loadHistory]);

  function handleSessionUpdated(recorded: RecordedStudySessionResponse) {
    updateStudyStreak(recorded.currentStreakDays, recorded.lastStudyDate);
    setHistorySessions((previous) =>
      previous
        .map((item) => (item.id === recorded.session.id ? recorded.session : item))
        .sort((a, b) => Date.parse(b.finishedAt) - Date.parse(a.finishedAt)),
    );
  }

  function handleSessionDeleted(deleted: DeletedStudySessionResponse) {
    updateStudyStreak(deleted.currentStreakDays, deleted.lastStudyDate);
    setHistorySessions((previous) =>
      previous.filter((item) => item.id !== deleted.deletedSessionId),
    );
  }

  async function handlePlanChange(planId: string) {
    setSelectedPlanId(planId);
    setSelectedSubjectId("");
    setSelectedTopicId("");
    setSubjects([]);
    setTopics([]);

    if (!planId) {
      return;
    }

    try {
      const loadedSubjects = await listSubjects(planId);
      setSubjects(loadedSubjects);
      const firstSubject = loadedSubjects[0];
      if (!firstSubject) {
        return;
      }
      setSelectedSubjectId(firstSubject.id);
      const loadedTopics = await listTopics(firstSubject.id);
      setTopics(loadedTopics);
      const firstTopic = loadedTopics[0] ?? null;
      setSelectedTopicId(firstTopic?.id ?? "");
      if (firstTopic) {
        setActiveSelection({
          planId,
          subjectId: firstSubject.id,
          topicId: firstTopic.id,
          topicName: firstTopic.name,
        });
      }
    } catch (err) {
      setLoadError(extractApiErrorMessage(err, "Não foi possível carregar as matérias do edital."));
    }
  }

  async function handleSubjectChange(subjectId: string) {
    setSelectedSubjectId(subjectId);
    setSelectedTopicId("");
    setTopics([]);

    if (!subjectId) {
      return;
    }

    try {
      const loadedTopics = await listTopics(subjectId);
      setTopics(loadedTopics);
      const firstTopic = loadedTopics[0] ?? null;
      setSelectedTopicId(firstTopic?.id ?? "");
      if (firstTopic) {
        setActiveSelection({
          planId: selectedPlanId,
          subjectId,
          topicId: firstTopic.id,
          topicName: firstTopic.name,
        });
      }
    } catch (err) {
      setLoadError(extractApiErrorMessage(err, "Não foi possível carregar os tópicos da matéria."));
    }
  }

  function handleStart() {
    setLastRecorded(null);
    start(
      selectedTopic
        ? {
            planId: selectedPlanId,
            subjectId: selectedSubjectId,
            topicId: selectedTopic.id,
            topicName: selectedTopic.name,
          }
        : undefined,
    );
  }

  function handlePause() {
    pause();
  }

  function handleResume() {
    resume();
  }

  function handleDiscard() {
    discard();
    setModalOpen(false);
    setFinalFinishedAtMs(null);
    setModalError(null);
  }

  // Atalho de teclado: Espaço pausa ou retoma cronômetro ativo fora de inputs e modais
  useEffect(() => {
    function handleWindowKeyDown(event: globalThis.KeyboardEvent) {
      if (event.code !== "Space" && event.key !== " ") {
        return;
      }
      if (modalOpen || timerState.status === "idle") {
        return;
      }
      const target = event.target;
      if (
        target instanceof HTMLElement &&
        (["INPUT", "TEXTAREA", "SELECT", "BUTTON", "A"].includes(target.tagName) ||
          target.isContentEditable)
      ) {
        return;
      }
      event.preventDefault();
      if (timerState.status === "running") {
        pause();
      } else if (timerState.status === "paused") {
        resume();
      }
    }

    window.addEventListener("keydown", handleWindowKeyDown);
    return () => window.removeEventListener("keydown", handleWindowKeyDown);
  }, [modalOpen, pause, resume, timerState.status]);

  function handleOpenFinishModal() {
    const now = Date.now();
    pause();
    if (
      preferences.mode === "POMODORO" &&
      pomodoroState.phase === "break" &&
      !pomodoroState.breakPaused
    ) {
      toggleBreakPause();
    }
    setFinalFinishedAtMs(now);
    setModalError(null);
    setErrorNoteSummaryInput("");
    setErrorNoteDetailsInput("");
    if (importedScoreboard) {
      setStudyType("QUESTIONS");
      setQuestionsAttemptedInput(String(importedScoreboard.attempted));
      setQuestionsCorrectInput(String(importedScoreboard.correct));
    } else {
      setQuestionsAttemptedInput("0");
      setQuestionsCorrectInput("0");
    }
    setModalOpen(true);
  }

  function handleClearImportedScoreboard() {
    setImportedScoreboard(null);
    setQuestionsAttemptedInput("0");
    setQuestionsCorrectInput("0");
  }

  async function handleSubmitSession(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!selectedTopic) {
      return;
    }

    const metrics = validateQuestionMetrics(
      questionsAttemptedInput,
      questionsCorrectInput,
      { emptyAsZero: true },
    );
    if (!metrics.ok) {
      setModalError(metrics.error);
      return;
    }

    const finishedMs = finalFinishedAtMs ?? Date.now();
    const elapsedMs = computeElapsedMs(timerState, finishedMs);
    const durationSeconds = computeSessionDurationSeconds(elapsedMs);
    const startedMs = timerState.firstStartedAtMs ?? finishedMs - durationSeconds * 1000;

    setModalError(null);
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
      updateStudyStreak(response.currentStreakDays, response.lastStudyDate);
      setLastRecorded(response);
      setHistorySessions((previous) => [response.session, ...previous]);
      setImportedScoreboard(null);

      const trimmedErrorSummary = errorNoteSummaryInput.trim();
      let errorNoteBlockedMessage: string | null = null;
      if (trimmedErrorSummary.length > 0) {
        try {
          await createTopicErrorNote(selectedTopic.id, {
            summary: trimmedErrorSummary,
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

      setErrorNoteSummaryInput("");
      setErrorNoteDetailsInput("");
      handleDiscard();
      void loadHistory();
      if (errorNoteBlockedMessage) {
        showToast({
          title: "Estudo salvo (erro não anotado)",
          description: errorNoteBlockedMessage,
        });
      } else {
        showToast({
          title: "Estudo salvo no histórico",
          description: `${selectedTopic.name} salvo com sucesso.`,
        });
      }
    } catch (err) {
      setModalError(extractApiErrorMessage(err, "Não foi possível registrar a sessão de estudo."));
    } finally {
      setSubmitting(false);
    }
  }

  return (
    <div className="space-y-6">
      <div className="space-y-1">
        <h1 className="text-2xl font-bold tracking-tight">Foco / Cronômetro</h1>
        <p className="text-sm text-muted-foreground">
          Cronômetro líquido preciso por timestamp com registro rápido de sessão e revisão.
        </p>
      </div>

      {loadError && (
        <div
          role="alert"
          className="rounded-lg border border-destructive/40 bg-destructive/10 px-4 py-3 text-sm text-destructive"
        >
          {loadError}
        </div>
      )}

      {importedScoreboard && (
        <div
          role="status"
          aria-label="Placar importado da extensão"
          className="flex flex-wrap items-center justify-between gap-3 rounded-xl border border-blue-500/40 bg-blue-500/10 p-4 text-sm"
        >
          <div className="flex items-start gap-2.5">
            <Download className="mt-0.5 size-5 shrink-0 text-blue-600" aria-hidden="true" />
            <div>
              <p className="font-semibold text-foreground">
                Placar importado via extensão ({IMPORTED_SOURCE_LABELS[importedScoreboard.source]})
              </p>
              <p className="text-xs text-muted-foreground">
                <span className="font-medium text-foreground">
                  {importedScoreboard.attempted} resolvidas
                </span>{" "}
                ·{" "}
                <span className="font-medium text-foreground">
                  {importedScoreboard.correct} acertos
                </span>{" "}
                ({formatOneDecimalPtBr((importedScoreboard.correct * 100) / importedScoreboard.attempted)}
                %) — estes valores já estão pré-preenchidos para o registro ao finalizar.
              </p>
            </div>
          </div>
          <Button
            type="button"
            variant="ghost"
            size="sm"
            onClick={handleClearImportedScoreboard}
          >
            Limpar importação
          </Button>
        </div>
      )}

      {lastRecorded && (
        <div className="space-y-3">
          <div
            role="status"
            className="flex flex-wrap items-center justify-between gap-3 rounded-xl border border-emerald-500/40 bg-emerald-500/10 p-4 text-sm"
          >
            <div className="flex items-center gap-2.5">
              <CheckCircle2 className="size-5 shrink-0 text-emerald-600" aria-hidden="true" />
              <div>
                <p className="font-semibold text-foreground">Sessão registrada com sucesso!</p>
                <p className="text-xs text-muted-foreground">
                  Revisão Inteligente:{" "}
                  <span className="font-medium text-foreground">
                    {REVIEW_STATUS_LABELS[lastRecorded.reviewSchedule.status]}
                  </span>{" "}
                  — próxima em {lastRecorded.reviewSchedule.nextReviewDate}.
                </p>
              </div>
            </div>
            <Link to="/revisoes" className="text-xs font-medium text-primary hover:underline">
              Ver revisões
            </Link>
          </div>

          {lastRecorded.fatigueAlert && (() => {
            const alert = lastRecorded.fatigueAlert;
            const meta = FATIGUE_LEVEL_METADATA[alert.level];
            return (
              <div
                role="alert"
                aria-label="Alerta de fadiga"
                className={cn("flex flex-col gap-2 rounded-xl border p-4 text-sm", meta.bannerClass)}
              >
                <div className="flex flex-wrap items-center justify-between gap-2">
                  <div className="flex items-center gap-2">
                    <AlertTriangle
                      className="size-4 shrink-0 text-amber-600"
                      aria-hidden="true"
                    />
                    <span className="font-semibold text-foreground">
                      Termômetro de Fadiga: {meta.label}
                    </span>
                  </div>
                  <span
                    className={cn(
                      "inline-flex items-center rounded-full border px-2.5 py-0.5 text-xs font-medium",
                      meta.badgeClass,
                    )}
                  >
                    {alert.continuousMinutes} min contínuos
                  </span>
                </div>
                <p className="text-xs text-foreground">{alert.message}</p>
                <p className="text-xs text-muted-foreground">
                  Comparativo: antes de 60 min{" "}
                  <strong className="text-foreground">
                    {formatAccuracyOrDash(alert.baselineAccuracyRate)}
                  </strong>{" "}
                  → após 60 min{" "}
                  <strong className="text-foreground">
                    {formatAccuracyOrDash(alert.currentAccuracyRate)}
                  </strong>{" "}
                  ({formatDropPoints(alert.accuracyDropPoints)})
                </p>
              </div>
            );
          })()}
        </div>
      )}

      {loadingCatalog ? (
        <PageLoadingSkeleton label="Carregando cronômetro e tópicos..." cards={2} />
      ) : plans.length === 0 || (subjects.length === 0 && topics.length === 0) ? (
        <section className="space-y-4 rounded-xl border border-dashed border-border p-8 text-center">
          <Timer className="mx-auto size-8 text-muted-foreground" aria-hidden="true" />
          <div className="space-y-1">
            <h2 className="text-lg font-semibold">
              Cadastre um edital e tópicos para iniciar o cronômetro
            </h2>
            <p className="mx-auto max-w-md text-sm text-muted-foreground">
              Escolha um template pronto ou adicione suas matérias e tópicos em Meus Editais.
            </p>
          </div>
          <Button asChild>
            <Link to="/editais">Ir para Meus Editais</Link>
          </Button>
        </section>
      ) : (
        <div className="grid gap-6 lg:grid-cols-12">
          {!zenMode && (
            <section
              aria-label="Seleção de tópico para estudo"
              className="space-y-4 rounded-xl border border-border p-5 lg:col-span-5"
            >
            <h2 className="text-base font-semibold">O que você vai estudar agora?</h2>

            <div className="space-y-1.5">
              <label htmlFor="focus-plan-select" className="block text-sm font-medium">
                Edital
              </label>
              <select
                id="focus-plan-select"
                value={selectedPlanId}
                disabled={isTimerActive}
                onChange={(e) => void handlePlanChange(e.target.value)}
                className="flex h-9 w-full rounded-md border border-input bg-background px-3 py-1 text-sm outline-none focus-visible:ring-[3px] focus-visible:ring-ring/50 disabled:opacity-60"
              >
                {plans.map((plan) => (
                  <option key={plan.id} value={plan.id}>
                    {plan.name}
                    {plan.active ? " (Ativo)" : ""}
                  </option>
                ))}
              </select>
            </div>

            <div className="space-y-1.5">
              <label htmlFor="focus-subject-select" className="block text-sm font-medium">
                Matéria
              </label>
              <select
                id="focus-subject-select"
                value={selectedSubjectId}
                disabled={isTimerActive || subjects.length === 0}
                onChange={(e) => void handleSubjectChange(e.target.value)}
                className="flex h-9 w-full rounded-md border border-input bg-background px-3 py-1 text-sm outline-none focus-visible:ring-[3px] focus-visible:ring-ring/50 disabled:opacity-60"
              >
                {subjects.map((subject) => (
                  <option key={subject.id} value={subject.id}>
                    {subject.name}
                  </option>
                ))}
              </select>
            </div>

            <div className="space-y-1.5">
              <label htmlFor="focus-topic-select" className="block text-sm font-medium">
                Tópico de estudo
              </label>
              <select
                id="focus-topic-select"
                value={selectedTopicId}
                disabled={isTimerActive || topics.length === 0}
                onChange={(e) => {
                  const nextTopicId = e.target.value;
                  setSelectedTopicId(nextTopicId);
                  const nextTopic = topics.find((t) => t.id === nextTopicId) ?? null;
                  setActiveSelection({
                    planId: selectedPlanId,
                    subjectId: selectedSubjectId,
                    topicId: nextTopicId,
                    topicName: nextTopic?.name ?? null,
                  });
                }}
                className="flex h-9 w-full rounded-md border border-input bg-background px-3 py-1 text-sm outline-none focus-visible:ring-[3px] focus-visible:ring-ring/50 disabled:opacity-60"
              >
                {topics.length === 0 ? (
                  <option value="">Nenhum tópico cadastrado nesta matéria</option>
                ) : (
                  topics.map((topic) => (
                    <option key={topic.id} value={topic.id}>
                      {topic.name}
                    </option>
                  ))
                )}
              </select>
            </div>

            {selectedTopic && isSafeExternalUrl(selectedTopic.externalQuestionsUrl) && (
              <div className="pt-2">
                <Button asChild variant="outline" className="w-full">
                  <a
                    href={selectedTopic.externalQuestionsUrl}
                    target="_blank"
                    rel="noopener noreferrer"
                  >
                    Abrir Caderno no Tec/QC
                    <ExternalLink className="size-4" aria-hidden="true" />
                  </a>
                </Button>
              </div>
            )}
          </section>
          )}

          <section
            aria-label="Cronômetro da sessão de estudo"
            className={cn(
              "flex flex-col items-center justify-center space-y-6 rounded-xl border border-border p-8 text-center",
              zenMode ? "lg:col-span-12" : "lg:col-span-7",
            )}
          >
            <div className="flex w-full justify-end">
              <Button
                type="button"
                size="sm"
                variant="ghost"
                aria-pressed={zenMode}
                onClick={toggleZenMode}
              >
                {zenMode ? (
                  <Minimize2 className="size-3.5" aria-hidden="true" />
                ) : (
                  <Maximize2 className="size-3.5" aria-hidden="true" />
                )}
                {zenMode ? "Sair do Modo Zen" : "Modo Zen"}
              </Button>
            </div>
            <PomodoroControlsPanel
              preferences={preferences}
              pomodoroState={pomodoroState}
              displayElapsedMs={displayElapsedMs}
              fatigueGuidance={fatigueGuidance}
              isSessionActive={isTimerActive}
              onModeChange={setMode}
              onSelectPreset={selectPreset}
              onEnableCustomMode={enableCustomMode}
              onUpdateCustomDurations={updateCustomDurations}
              onCustomErrorChange={setHasInvalidPomodoroCustom}
              onToggleSound={toggleSound}
            />

            <div className="space-y-1">
              {selectedSubject && (
                <span className="inline-flex items-center gap-2 rounded-full border border-border px-3 py-1 text-xs font-medium">
                  <span
                    className="size-2.5 rounded-full"
                    style={{ backgroundColor: selectedSubject.colorHex }}
                    aria-hidden="true"
                  />
                  {selectedSubject.name}
                </span>
              )}
              <h2 className="text-lg font-semibold">
                {selectedTopic ? selectedTopic.name : "Selecione um tópico"}
              </h2>
              {preferences.mode === "POMODORO" && pomodoroState.phase !== "idle" && (
                <p className="text-xs font-medium text-muted-foreground">
                  {pomodoroState.phase === "focus" &&
                    `Etapa de foco #${pomodoroState.completedFocusCycles + 1}`}
                  {pomodoroState.phase === "awaiting_break" &&
                    `Pomodoro #${pomodoroState.completedFocusCycles} concluído — escolha como continuar`}
                  {pomodoroState.phase === "break" &&
                    `Em pausa (${Math.round(pomodoroState.breakDurationMs / 60_000)} min) — não conta no tempo líquido`}
                  {pomodoroState.phase === "awaiting_focus" &&
                    "Pausa encerrada — pronto para retomar o foco"}
                </p>
              )}
            </div>

            <div
              aria-live="off"
              className="font-mono text-5xl font-bold tracking-tight tabular-nums sm:text-6xl"
            >
              {preferences.mode === "POMODORO"
                ? formatCountdownDisplay(remainingPhaseMs)
                : formatTimerDisplay(displayElapsedMs)}
            </div>

            <div className="flex flex-wrap items-center justify-center gap-3">
              {preferences.mode === "FREE" ? (
                <>
                  {timerState.status === "idle" && (
                    <Button
                      type="button"
                      size="lg"
                      disabled={!selectedTopic}
                      onClick={handleStart}
                    >
                      <Play className="size-4" aria-hidden="true" />
                      Iniciar
                    </Button>
                  )}

                  {timerState.status === "running" && (
                    <>
                      <Button type="button" size="lg" variant="secondary" onClick={handlePause}>
                        <Pause className="size-4" aria-hidden="true" />
                        Pausar
                      </Button>
                      <Button type="button" size="lg" onClick={handleOpenFinishModal}>
                        <Square className="size-4" aria-hidden="true" />
                        Finalizar
                      </Button>
                    </>
                  )}

                  {timerState.status === "paused" && (
                    <>
                      <Button type="button" size="lg" variant="secondary" onClick={handleResume}>
                        <Play className="size-4" aria-hidden="true" />
                        Retomar
                      </Button>
                      <Button type="button" size="lg" onClick={handleOpenFinishModal}>
                        <Square className="size-4" aria-hidden="true" />
                        Finalizar
                      </Button>
                      <Button type="button" size="lg" variant="ghost" onClick={handleDiscard}>
                        <RotateCcw className="size-4" aria-hidden="true" />
                        Descartar
                      </Button>
                    </>
                  )}
                </>
              ) : (
                <PomodoroActionControls
                  timerState={timerState}
                  pomodoroState={pomodoroState}
                  preferences={preferences}
                  fatigueGuidance={fatigueGuidance}
                  canStart={Boolean(selectedTopic) && !hasInvalidPomodoroCustom}
                  onStart={handleStart}
                  onPause={handlePause}
                  onResume={handleResume}
                  onDiscard={handleDiscard}
                  onFinish={handleOpenFinishModal}
                  onStartBreak={startBreak}
                  onToggleBreakPause={toggleBreakPause}
                  onSkipBreak={skipBreakToReadyFocus}
                />
              )}
            </div>

            {timerState.status === "idle" && !zenMode && (
              <Button
                type="button"
                size="sm"
                variant="outline"
                disabled={!selectedTopic}
                onClick={() => setManualModalOpen(true)}
              >
                <CalendarPlus className="size-4" aria-hidden="true" />
                Registrar estudo manual
              </Button>
            )}

            {timerState.status !== "idle" && (
              <p className="text-[11px] text-muted-foreground">
                Atalho: pressione <kbd className="rounded border border-border px-1.5 py-0.5 font-mono">Espaço</kbd> para pausar ou retomar.
              </p>
            )}
          </section>
        </div>
      )}

      {!loadingCatalog && (
        <SessionHistoryPanel
          sessions={historySessions}
          loading={historyLoading}
          error={historyError}
          entitlements={entitlements}
          onRetryLoad={() => void loadHistory()}
          onSessionUpdated={handleSessionUpdated}
          onSessionDeleted={handleSessionDeleted}
        />
      )}

      {manualModalOpen && selectedTopic && (
        <ManualSessionModal
          open={manualModalOpen}
          selectedTopic={selectedTopic}
          selectedSubject={selectedSubject}
          onClose={() => setManualModalOpen(false)}
          onSaved={(response, errorNoteBlockedMessage) => {
            updateStudyStreak(response.currentStreakDays, response.lastStudyDate);
            setLastRecorded(response);
            setHistorySessions((previous) => [response.session, ...previous]);
            setManualModalOpen(false);
            void loadHistory();
            if (errorNoteBlockedMessage) {
              showToast({
                title: "Estudo salvo (erro não anotado)",
                description: errorNoteBlockedMessage,
              });
            } else {
              showToast({
                title: "Estudo salvo no histórico",
                description: `${selectedTopic.name} registrado manualmente.`,
              });
            }
          }}
        />
      )}

      {modalOpen && selectedTopic && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/50 px-4">
          <div
            role="dialog"
            aria-modal="true"
            aria-labelledby="session-modal-title"
            className="w-full max-w-md space-y-5 rounded-xl border border-border bg-background p-6 shadow-lg"
          >
            <div className="space-y-1">
              <h2 id="session-modal-title" className="text-lg font-semibold">
                Registrar sessão de estudo
              </h2>
              <p className="text-xs text-muted-foreground">
                {selectedTopic.name} — Tempo líquido:{" "}
                <span className="font-mono font-semibold text-foreground">
                  {formatTimerDisplay(displayElapsedMs)}
                </span>
              </p>
            </div>

            {modalError && (
              <div
                role="alert"
                className="rounded-md border border-destructive/40 bg-destructive/10 px-3 py-2 text-sm text-destructive"
              >
                {modalError}
              </div>
            )}

            <form onSubmit={(e) => void handleSubmitSession(e)} className="space-y-4">
              <StudyTypeSelector value={studyType} onChange={setStudyType} />

              <div className="grid grid-cols-2 gap-3">
                <div className="space-y-1.5">
                  <label htmlFor="session-attempted-input" className="block text-sm font-medium">
                    Questões resolvidas
                  </label>
                  <input
                    id="session-attempted-input"
                    type="number"
                    min={0}
                    step={1}
                    value={questionsAttemptedInput}
                    onChange={(e) => setQuestionsAttemptedInput(e.target.value)}
                    className="flex h-9 w-full rounded-md border border-input bg-background px-3 py-1 text-sm outline-none focus-visible:ring-[3px] focus-visible:ring-ring/50"
                  />
                </div>

                <div className="space-y-1.5">
                  <label htmlFor="session-correct-input" className="block text-sm font-medium">
                    Acertos
                  </label>
                  <input
                    id="session-correct-input"
                    type="number"
                    min={0}
                    step={1}
                    value={questionsCorrectInput}
                    onChange={(e) => setQuestionsCorrectInput(e.target.value)}
                    className="flex h-9 w-full rounded-md border border-input bg-background px-3 py-1 text-sm outline-none focus-visible:ring-[3px] focus-visible:ring-ring/50"
                  />
                </div>
              </div>

              <div className="space-y-2 rounded-lg border border-border/80 bg-muted/20 p-3">
                <div className="space-y-1">
                  <label htmlFor="session-error-summary" className="block text-xs font-medium">
                    Anotar erro ou pegadinha (frente do flashcard, opcional)
                  </label>
                  <input
                    id="session-error-summary"
                    type="text"
                    maxLength={600}
                    placeholder="Pergunta / Frente (ex: Dolo eventual x culpa consciente)"
                    value={errorNoteSummaryInput}
                    onChange={(e) => setErrorNoteSummaryInput(e.target.value)}
                    className="flex h-8 w-full rounded-md border border-input bg-background px-2.5 text-xs outline-none focus-visible:ring-[3px] focus-visible:ring-ring/50"
                  />
                </div>
                <div className="space-y-1">
                  <label htmlFor="session-error-details" className="block text-[11px] text-muted-foreground">
                    Detalhes do erro e explicação (verso do flashcard, opcional)
                  </label>
                  <input
                    id="session-error-details"
                    type="text"
                    maxLength={2000}
                    placeholder="Resposta correta, artigo ou justificativa"
                    value={errorNoteDetailsInput}
                    onChange={(e) => setErrorNoteDetailsInput(e.target.value)}
                    className="flex h-8 w-full rounded-md border border-input bg-background px-2.5 text-xs outline-none focus-visible:ring-[3px] focus-visible:ring-ring/50"
                  />
                </div>
              </div>

              <div className="flex flex-wrap items-center justify-end gap-2 pt-2">
                <Button
                  type="button"
                  variant="ghost"
                  disabled={submitting}
                  onClick={() => setModalOpen(false)}
                >
                  Continuar cronômetro
                </Button>
                <Button type="submit" disabled={submitting}>
                  {submitting ? "Registrando..." : "Registrar sessão"}
                </Button>
              </div>
            </form>
          </div>
        </div>
      )}
    </div>
  );
}
