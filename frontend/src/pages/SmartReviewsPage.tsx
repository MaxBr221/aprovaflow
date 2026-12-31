import { useEffect, useMemo, useRef, useState, type FormEvent } from "react";
import {
  BookMarked,
  CalendarClock,
  CheckCircle2,
  ExternalLink,
  Layers,
  Play,
  Plus,
  RefreshCw,
  Sparkles,
} from "lucide-react";
import { Link, useLocation, useNavigate } from "react-router-dom";
import { generateCriticalTopicSummary } from "@/ai/aiApi";
import { getAiAnalysisBlockState } from "@/ai/aiQuotaHelpers";
import type { CriticalTopicSummary } from "@/ai/types";
import { useAiQuota } from "@/ai/useAiQuota";
import { useAuth } from "@/auth/AuthContext";
import { useProCheckout } from "@/auth/useProCheckout";
import { AiAnalysisQuotaBar } from "@/components/ai/AiAnalysisQuotaBar";
import { CriticalTopicChecklistCard } from "@/components/study/CriticalTopicChecklistCard";
import { ErrorNotesFlashcardsModal } from "@/components/study/ErrorNotesFlashcardsModal";
import { MiniSimuladoAiModal } from "@/components/study/MiniSimuladoAiModal";
import {
  TopicErrorNotesPanel,
  type ErrorNoteQuotaInfo,
} from "@/components/study/TopicErrorNotesPanel";
import { Button } from "@/components/ui/button";
import { PageLoadingSkeleton } from "@/components/ui/PageLoadingSkeleton";
import { extractApiErrorMessage } from "@/lib/api";
import { readUserStorage, writeUserStorage } from "@/lib/persistedState";
import { cn } from "@/lib/utils";
import { listStudyPlans, listSubjects, listTopics } from "@/plans/studyPlansApi";
import { isSafeExternalUrl, type StudyPlan, type Subject, type Topic } from "@/plans/types";
import { listErrorNotesOverview, type TopicErrorNote } from "@/study/errorNotesApi";
import {
  parseImportedFlashcardFromSearch,
  parseImportedFlashcardMessage,
  type ImportedFlashcardDraft,
} from "@/study/flashcardImport";
import { IMPORTED_SOURCE_LABELS } from "@/study/scoreboardImport";
import { listReviews, scheduleManualReview } from "@/study/reviewsApi";
import type { ReviewItem, ReviewStatus, ReviewsResponse } from "@/study/types";

const SEMAPHORE_TABS: ReadonlyArray<{
  status: ReviewStatus;
  label: string;
  countKey: "critical" | "attention" | "mastered";
  dotClass: string;
  activeTabClass: string;
  emptyText: string;
}> = [
  {
    status: "CRITICAL",
    label: "Crítico",
    countKey: "critical",
    dotClass: "bg-red-500",
    activeTabClass: "border-red-500 bg-red-500/10 text-red-700 dark:text-red-300",
    emptyText: "Nenhum tópico em estado Crítico neste filtro.",
  },
  {
    status: "ATTENTION",
    label: "Atenção",
    countKey: "attention",
    dotClass: "bg-amber-500",
    activeTabClass: "border-amber-500 bg-amber-500/10 text-amber-800 dark:text-amber-300",
    emptyText: "Nenhum tópico em estado Atenção neste filtro.",
  },
  {
    status: "MASTERED",
    label: "Dominado",
    countKey: "mastered",
    dotClass: "bg-emerald-500",
    activeTabClass: "border-emerald-500 bg-emerald-500/10 text-emerald-700 dark:text-emerald-300",
    emptyText: "Nenhum tópico em estado Dominado neste filtro.",
  },
];

function formatBrDate(isoDate: string): string {
  const parts = isoDate.split("-");
  if (parts.length !== 3) {
    return isoDate;
  }
  return `${parts[2]}/${parts[1]}/${parts[0]}`;
}

function formatAccuracyRate(accuracyRate: number | null): string {
  if (accuracyRate === null) {
    return "Sem questões";
  }
  return `${accuracyRate.toFixed(1).replace(".", ",")}%`;
}

function isValidReviewStatus(value: unknown): value is ReviewStatus {
  return value === "CRITICAL" || value === "ATTENTION" || value === "MASTERED";
}

interface PersistedReviewsUiState {
  activeStatus?: ReviewStatus;
  hasExplicitTab?: boolean;
  dueTodayOnly?: boolean;
  criticalSummaries?: Record<string, CriticalTopicSummary>;
  openErrorNotesTopicId?: string | null;
}

const REVIEWS_UI_NAMESPACE = "reviews";

export function SmartReviewsPage() {
  const { user } = useAuth();
  const initialPersisted = useMemo(
    () => readUserStorage<PersistedReviewsUiState>(REVIEWS_UI_NAMESPACE, user?.id),
    // Hidrata inicialmente a partir do cache do usuário autenticado na montagem da página.
    // eslint-disable-next-line react-hooks/exhaustive-deps
    [user?.id],
  );
  const [activeStatus, setActiveStatus] = useState<ReviewStatus>(() =>
    initialPersisted?.hasExplicitTab && isValidReviewStatus(initialPersisted.activeStatus)
      ? initialPersisted.activeStatus
      : "CRITICAL",
  );
  const [hasExplicitTab, setHasExplicitTab] = useState<boolean>(
    () => Boolean(initialPersisted?.hasExplicitTab && isValidReviewStatus(initialPersisted.activeStatus)),
  );
  const [dueTodayOnly, setDueTodayOnly] = useState<boolean>(
    () => Boolean(initialPersisted?.dueTodayOnly),
  );
  const [data, setData] = useState<ReviewsResponse | null>(null);
  const [loading, setLoading] = useState(true);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);
  const [successMessage, setSuccessMessage] = useState<string | null>(null);
  const [reloadNonce, setReloadNonce] = useState(0);
  const userPickedTabRef = useRef(
    Boolean(initialPersisted?.hasExplicitTab && isValidReviewStatus(initialPersisted.activeStatus)),
  );

  const [scheduleOpen, setScheduleOpen] = useState(false);
  const [loadingCatalog, setLoadingCatalog] = useState(false);
  const [plans, setPlans] = useState<StudyPlan[]>([]);
  const [subjects, setSubjects] = useState<Subject[]>([]);
  const [topics, setTopics] = useState<Topic[]>([]);
  const [selectedPlanId, setSelectedPlanId] = useState("");
  const [selectedSubjectId, setSelectedSubjectId] = useState("");
  const [selectedTopicId, setSelectedTopicId] = useState("");
  const [manualStatus, setManualStatus] = useState<ReviewStatus>("ATTENTION");
  const [manualDate, setManualDate] = useState(() => new Date().toISOString().slice(0, 10));
  const [scheduleError, setScheduleError] = useState<string | null>(null);
  const [savingSchedule, setSavingSchedule] = useState(false);

  const { quota: aiQuota, quotaLoadFailed: aiQuotaLoadFailed, refreshAiQuota } = useAiQuota();
  const [criticalSummaries, setCriticalSummaries] = useState<
    Record<string, CriticalTopicSummary>
  >(() =>
    initialPersisted?.criticalSummaries &&
    typeof initialPersisted.criticalSummaries === "object"
      ? initialPersisted.criticalSummaries
      : {},
  );
  const [generatingTopicId, setGeneratingTopicId] = useState<string | null>(null);
  const [aiErrorMessage, setAiErrorMessage] = useState<string | null>(null);
  const [errorNotesByTopic, setErrorNotesByTopic] = useState<Record<string, TopicErrorNote[]>>({});
  const [errorNoteQuota, setErrorNoteQuota] = useState<ErrorNoteQuotaInfo | null>(null);
  const [openErrorNotesTopicId, setOpenErrorNotesTopicId] = useState<string | null>(() =>
    typeof initialPersisted?.openErrorNotesTopicId === "string"
      ? initialPersisted.openErrorNotesTopicId
      : null,
  );
  const [flashcardsOpen, setFlashcardsOpen] = useState(false);
  const [importedFlashcardDraft, setImportedFlashcardDraft] =
    useState<ImportedFlashcardDraft | null>(null);
  const [miniSimuladoOpen, setMiniSimuladoOpen] = useState(false);
  const { startingCheckout, startCheckout } = useProCheckout(setErrorMessage);
  const location = useLocation();
  const navigate = useNavigate();

  useEffect(() => {
    if (!user?.id) {
      return;
    }
    writeUserStorage(REVIEWS_UI_NAMESPACE, user.id, {
      activeStatus,
      hasExplicitTab,
      dueTodayOnly,
      criticalSummaries,
      openErrorNotesTopicId,
    } satisfies PersistedReviewsUiState);
  }, [user?.id, activeStatus, hasExplicitTab, dueTodayOnly, criticalSummaries, openErrorNotesTopicId]);

  useEffect(() => {
    const controller = new AbortController();

    async function load() {
      try {
        setLoading(true);
        setErrorMessage(null);
        const [reviewsResponse, notesOverviewResult] = await Promise.all([
          listReviews({ dueToday: dueTodayOnly }, controller.signal),
          listErrorNotesOverview(undefined, controller.signal).catch(() => null),
        ]);
        if (!controller.signal.aborted) {
          setData(reviewsResponse);
          if (notesOverviewResult) {
            const groupedNotes: Record<string, TopicErrorNote[]> = {};
            for (const note of notesOverviewResult.items) {
              if (!groupedNotes[note.topicId]) {
                groupedNotes[note.topicId] = [];
              }
              groupedNotes[note.topicId].push(note);
            }
            setErrorNotesByTopic(groupedNotes);
            setErrorNoteQuota({
              totalCount: notesOverviewResult.totalCount,
              maxNotes: notesOverviewResult.maxNotes,
              canCreateMore: notesOverviewResult.canCreateMore,
            });
          }
          if (!userPickedTabRef.current) {
            const firstNonEmpty = SEMAPHORE_TABS.find(
              (tab) => reviewsResponse.counts[tab.countKey] > 0,
            );
            if (firstNonEmpty && reviewsResponse.counts.critical === 0) {
              setActiveStatus(firstNonEmpty.status);
            }
          }
        }
      } catch (err) {
        if (!controller.signal.aborted) {
          setErrorMessage(
            extractApiErrorMessage(err, "Não foi possível carregar as revisões inteligentes."),
          );
        }
      } finally {
        if (!controller.signal.aborted) {
          setLoading(false);
        }
      }
    }

    void load();
    return () => controller.abort();
  }, [dueTodayOnly, reloadNonce]);

  useEffect(() => {
    const parsed = parseImportedFlashcardFromSearch(location.search);
    if (!parsed) {
      return;
    }
    setImportedFlashcardDraft(parsed);
    setFlashcardsOpen(true);
    void ensureTopicCatalogLoaded();
    navigate(location.pathname, { replace: true });
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [location.search, location.pathname, navigate]);

  useEffect(() => {
    function handleWindowMessage(event: MessageEvent) {
      if (event.source !== window || event.origin !== window.location.origin) {
        return;
      }
      const parsed = parseImportedFlashcardMessage(event.data);
      if (!parsed) {
        return;
      }
      setImportedFlashcardDraft(parsed);
      setFlashcardsOpen(true);
      void ensureTopicCatalogLoaded();
    }

    window.addEventListener("message", handleWindowMessage);
    return () => window.removeEventListener("message", handleWindowMessage);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  async function ensureTopicCatalogLoaded() {
    if (plans.length > 0) {
      return;
    }

    try {
      setLoadingCatalog(true);
      const loadedPlans = await listStudyPlans();
      setPlans(loadedPlans);
      if (loadedPlans.length === 0) {
        setSubjects([]);
        setTopics([]);
        setSelectedPlanId("");
        setSelectedSubjectId("");
        setSelectedTopicId("");
        return;
      }

      const defaultPlan = [...loadedPlans].sort((a, b) => Number(b.active) - Number(a.active))[0];
      setSelectedPlanId(defaultPlan.id);

      const loadedSubjects = await listSubjects(defaultPlan.id);
      setSubjects(loadedSubjects);
      const firstSubject = loadedSubjects[0];
      if (!firstSubject) {
        setSelectedSubjectId("");
        setTopics([]);
        setSelectedTopicId("");
        return;
      }

      setSelectedSubjectId(firstSubject.id);
      const loadedTopics = await listTopics(firstSubject.id);
      setTopics(loadedTopics);
      setSelectedTopicId(loadedTopics[0]?.id ?? "");
    } catch (err) {
      setScheduleError(
        extractApiErrorMessage(err, "Não foi possível carregar seus editais e tópicos."),
      );
    } finally {
      setLoadingCatalog(false);
    }
  }

  async function openScheduleForm() {
    setScheduleOpen(true);
    setScheduleError(null);
    setSuccessMessage(null);
    await ensureTopicCatalogLoaded();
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
      setSelectedTopicId(loadedTopics[0]?.id ?? "");
    } catch (err) {
      setScheduleError(extractApiErrorMessage(err, "Não foi possível carregar matérias."));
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
      setSelectedTopicId(loadedTopics[0]?.id ?? "");
    } catch (err) {
      setScheduleError(extractApiErrorMessage(err, "Não foi possível carregar tópicos."));
    }
  }

  async function handleSubmitManualReview(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!selectedTopicId) {
      setScheduleError("Selecione um tópico para agendar a revisão.");
      return;
    }
    if (!manualDate) {
      setScheduleError("Informe a data da revisão.");
      return;
    }

    setScheduleError(null);
    setSavingSchedule(true);
    try {
      const saved = await scheduleManualReview({
        topicId: selectedTopicId,
        nextReviewDate: manualDate,
        status: manualStatus,
      });
      userPickedTabRef.current = true;
      setHasExplicitTab(true);
      setActiveStatus(saved.status);
      setScheduleOpen(false);
      setSuccessMessage("Revisão agendada com sucesso!");
      setReloadNonce((prev) => prev + 1);
    } catch (err) {
      setScheduleError(
        extractApiErrorMessage(err, "Não foi possível agendar a revisão manual."),
      );
    } finally {
      setSavingSchedule(false);
    }
  }

  const activeTabConfig =
    SEMAPHORE_TABS.find((tab) => tab.status === activeStatus) ?? SEMAPHORE_TABS[0];
  const activeItems: ReviewItem[] = data ? data.grouped[activeStatus] ?? [] : [];
  const analysisBlockState = getAiAnalysisBlockState(aiQuota, null, aiQuotaLoadFailed);
  const isProUser = user?.planType === "PRO" || errorNoteQuota?.maxNotes === null;

  const modalInitialDraft = useMemo(
    () =>
      importedFlashcardDraft
        ? {
            summary: importedFlashcardDraft.summary,
            answer: importedFlashcardDraft.answer,
            details: importedFlashcardDraft.details,
            questionUrl: importedFlashcardDraft.sourceUrl,
            sourceLabel: IMPORTED_SOURCE_LABELS[importedFlashcardDraft.source],
          }
        : null,
    [importedFlashcardDraft],
  );

  function handleErrorNoteCreated(createdNote: TopicErrorNote) {
    setErrorNotesByTopic((prev) => ({
      ...prev,
      [createdNote.topicId]: [createdNote, ...(prev[createdNote.topicId] ?? [])],
    }));
    setErrorNoteQuota((prev) =>
      prev
        ? {
            ...prev,
            totalCount: prev.totalCount + 1,
            canCreateMore: prev.maxNotes === null || prev.totalCount + 1 < prev.maxNotes,
          }
        : prev,
    );
  }

  async function handleGenerateCriticalChecklist(topicId: string) {
    if (!analysisBlockState.canGenerate || generatingTopicId !== null || criticalSummaries[topicId]) {
      return;
    }

    setGeneratingTopicId(topicId);
    setAiErrorMessage(null);
    try {
      const summary = await generateCriticalTopicSummary(topicId);
      setCriticalSummaries((prev) => ({ ...prev, [topicId]: summary }));
      await refreshAiQuota();
    } catch (err) {
      setAiErrorMessage(
        extractApiErrorMessage(err, "Não foi possível gerar o checklist rápido com IA."),
      );
    } finally {
      setGeneratingTopicId(null);
    }
  }
  const totalScheduled = data
    ? data.counts.critical + data.counts.attention + data.counts.mastered
    : 0;

  return (
    <div className="space-y-6">
      <div className="flex flex-wrap items-start justify-between gap-4">
        <div className="space-y-1">
          <h1 className="text-2xl font-bold tracking-tight">Revisões Inteligentes</h1>
          <p className="text-sm text-muted-foreground">
            Semáforo adaptativo baseado no seu aproveitamento em questões e data sugerida.
          </p>
        </div>

        <div className="flex flex-wrap items-center gap-3">
          <label className="inline-flex cursor-pointer items-center gap-2 rounded-lg border border-border px-3 py-2 text-sm font-medium">
            <input
              type="checkbox"
              checked={dueTodayOnly}
              onChange={(e) => setDueTodayOnly(e.target.checked)}
              className="size-4 rounded border-input accent-primary"
            />
            Somente para hoje / vencidas
          </label>
          <Button
            type="button"
            size="sm"
            variant="outline"
            onClick={() => setFlashcardsOpen(true)}
          >
            <Layers className="size-4" aria-hidden="true" />
            Treinar em Flashcards (
            {
              Object.values(errorNotesByTopic)
                .flat()
                .filter((note) => !note.resolved && note.dueToday !== false).length
            }
            )
          </Button>
          <Button
            type="button"
            size="sm"
            variant="outline"
            onClick={() => setMiniSimuladoOpen(true)}
          >
            <Sparkles className="size-4 text-primary" aria-hidden="true" />
            Mini-simulado IA
          </Button>
          <Button
            type="button"
            size="sm"
            onClick={() => void openScheduleForm()}
          >
            <Plus className="size-4" aria-hidden="true" />
            Agendar revisão
          </Button>
        </div>
      </div>

      {successMessage && (
        <div
          role="status"
          className="flex items-center gap-2 rounded-lg border border-emerald-500/40 bg-emerald-500/10 px-4 py-3 text-sm text-emerald-800"
        >
          <CheckCircle2 className="size-4 shrink-0 text-emerald-600" aria-hidden="true" />
          <span>{successMessage}</span>
        </div>
      )}

      {scheduleOpen && (
        <form
          aria-label="Agendar revisão manual"
          onSubmit={(e) => void handleSubmitManualReview(e)}
          className="space-y-4 rounded-xl border border-border bg-muted/20 p-5"
        >
          <div className="flex items-center justify-between gap-2">
            <div>
              <h2 className="text-base font-semibold">Agendar revisão manual</h2>
              <p className="text-xs text-muted-foreground">
                Escolha o tópico, a prioridade no semáforo e a data desejada sem precisar iniciar o cronômetro.
              </p>
            </div>
            <Button
              type="button"
              variant="ghost"
              size="sm"
              onClick={() => setScheduleOpen(false)}
            >
              Cancelar
            </Button>
          </div>

          {scheduleError && (
            <div
              role="alert"
              className="rounded-md border border-destructive/40 bg-destructive/10 px-3 py-2 text-sm text-destructive"
            >
              {scheduleError}
            </div>
          )}

          {loadingCatalog ? (
            <p className="text-sm text-muted-foreground">Carregando seus editais e tópicos...</p>
          ) : plans.length === 0 ? (
            <p className="text-sm text-muted-foreground">
              Cadastre primeiro um edital e tópicos em{" "}
              <Link to="/editais" className="font-medium text-primary underline">
                Meus Editais
              </Link>
              .
            </p>
          ) : (
            <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-5">
              <div className="space-y-1">
                <label htmlFor="manual-review-plan" className="block text-xs font-medium">
                  Edital
                </label>
                <select
                  id="manual-review-plan"
                  value={selectedPlanId}
                  onChange={(e) => void handlePlanChange(e.target.value)}
                  className="flex h-9 w-full rounded-md border border-input bg-background px-3 py-1 text-sm"
                >
                  {plans.map((plan) => (
                    <option key={plan.id} value={plan.id}>
                      {plan.name}
                    </option>
                  ))}
                </select>
              </div>

              <div className="space-y-1">
                <label htmlFor="manual-review-subject" className="block text-xs font-medium">
                  Matéria
                </label>
                <select
                  id="manual-review-subject"
                  value={selectedSubjectId}
                  onChange={(e) => void handleSubjectChange(e.target.value)}
                  className="flex h-9 w-full rounded-md border border-input bg-background px-3 py-1 text-sm"
                >
                  {subjects.map((subject) => (
                    <option key={subject.id} value={subject.id}>
                      {subject.name}
                    </option>
                  ))}
                </select>
              </div>

              <div className="space-y-1">
                <label htmlFor="manual-review-topic" className="block text-xs font-medium">
                  Tópico
                </label>
                <select
                  id="manual-review-topic"
                  value={selectedTopicId}
                  onChange={(e) => setSelectedTopicId(e.target.value)}
                  className="flex h-9 w-full rounded-md border border-input bg-background px-3 py-1 text-sm"
                >
                  {topics.length === 0 ? (
                    <option value="">Sem tópicos</option>
                  ) : (
                    topics.map((topic) => (
                      <option key={topic.id} value={topic.id}>
                        {topic.name}
                      </option>
                    ))
                  )}
                </select>
              </div>

              <div className="space-y-1">
                <label htmlFor="manual-review-status" className="block text-xs font-medium">
                  Prioridade
                </label>
                <select
                  id="manual-review-status"
                  value={manualStatus}
                  onChange={(e) => setManualStatus(e.target.value as ReviewStatus)}
                  className="flex h-9 w-full rounded-md border border-input bg-background px-3 py-1 text-sm"
                >
                  <option value="CRITICAL">Crítico</option>
                  <option value="ATTENTION">Atenção</option>
                  <option value="MASTERED">Dominado</option>
                </select>
              </div>

              <div className="space-y-1">
                <label htmlFor="manual-review-date" className="block text-xs font-medium">
                  Data da revisão
                </label>
                <input
                  id="manual-review-date"
                  type="date"
                  min={new Date().toISOString().slice(0, 10)}
                  value={manualDate}
                  onChange={(e) => setManualDate(e.target.value)}
                  className="flex h-9 w-full rounded-md border border-input bg-background px-3 py-1 text-sm"
                />
              </div>
            </div>
          )}

          {plans.length > 0 && !loadingCatalog && (
            <div className="flex justify-end">
              <Button type="submit" size="sm" disabled={savingSchedule || !selectedTopicId}>
                {savingSchedule ? "Salvando..." : "Salvar agendamento"}
              </Button>
            </div>
          )}
        </form>
      )}

      {errorMessage && (
        <div
          role="alert"
          className="rounded-lg border border-destructive/40 bg-destructive/10 px-4 py-3 text-sm text-destructive"
        >
          {errorMessage}
        </div>
      )}

      {loading && !data ? (
        <PageLoadingSkeleton label="Carregando agenda de revisões..." />
      ) : data && totalScheduled === 0 && !dueTodayOnly ? (
        <section className="space-y-4 rounded-xl border border-dashed border-border p-8 text-center">
          <RefreshCw className="mx-auto size-8 text-muted-foreground" aria-hidden="true" />
          <div className="space-y-1">
            <h2 className="text-lg font-semibold">Nenhuma revisão inteligente agendada ainda</h2>
            <p className="mx-auto max-w-md text-sm text-muted-foreground">
              Registre sua primeira sessão no cronômetro para calcular automaticamente sua próxima data de revisão.
            </p>
          </div>
          <Button asChild>
            <Link to="/foco">Iniciar sessão no Foco</Link>
          </Button>
        </section>
      ) : (
        <div className="space-y-4">
          <div
            role="tablist"
            aria-label="Semáforo de revisões"
            className="grid gap-3 sm:grid-cols-3"
          >
            {SEMAPHORE_TABS.map((tab) => {
              const isSelected = activeStatus === tab.status;
              const count = data ? data.counts[tab.countKey] : 0;
              return (
                <button
                  key={tab.status}
                  id={`review-tab-${tab.status}`}
                  type="button"
                  role="tab"
                  aria-selected={isSelected}
                  aria-controls={`review-panel-${tab.status}`}
                  onClick={() => {
                    userPickedTabRef.current = true;
                    setHasExplicitTab(true);
                    setActiveStatus(tab.status);
                  }}
                  className={cn(
                    "flex items-center justify-between rounded-xl border px-4 py-3 text-left text-sm font-semibold transition-colors",
                    isSelected
                      ? tab.activeTabClass
                      : "border-border bg-background text-muted-foreground hover:bg-accent/50",
                  )}
                >
                  <span className="inline-flex items-center gap-2">
                    <span
                      className={cn("size-2.5 rounded-full", tab.dotClass)}
                      aria-hidden="true"
                    />
                    {tab.label}
                  </span>
                  <span className="rounded-full bg-background/80 px-2.5 py-0.5 text-xs font-bold text-foreground">
                    {count}
                  </span>
                </button>
              );
            })}
          </div>

          <section
            id={`review-panel-${activeTabConfig.status}`}
            role="tabpanel"
            aria-labelledby={`review-tab-${activeTabConfig.status}`}
            className="space-y-3"
          >
            {activeItems.length === 0 ? (
              <div className="rounded-xl border border-dashed border-border p-8 text-center text-sm text-muted-foreground">
                {activeTabConfig.emptyText}
              </div>
            ) : (
              <div className="space-y-3">
                {activeStatus === "CRITICAL" && (
                  <div
                    role="region"
                    aria-label="Análise de tópicos críticos com IA"
                    className="rounded-xl border border-border p-4 space-y-2"
                  >
                    <AiAnalysisQuotaBar
                      quota={aiQuota}
                      blockState={analysisBlockState}
                      startingCheckout={startingCheckout}
                      onUpgradeToPro={() => void startCheckout()}
                    />
                    {aiErrorMessage && (
                      <div
                        role="alert"
                        className="rounded-lg border border-destructive/40 bg-destructive/10 px-3 py-2 text-xs text-destructive"
                      >
                        {aiErrorMessage}
                      </div>
                    )}
                  </div>
                )}

                <ul className="space-y-3">
                  {activeItems.map((item) => {
                    const topicSummary = criticalSummaries[item.topicId];
                    const isCritical = item.status === "CRITICAL";
                    const topicNotes = errorNotesByTopic[item.topicId] ?? [];
                    const pendingNotesCount = topicNotes.filter((n) => !n.resolved).length;
                    const errorPanelOpen = openErrorNotesTopicId === item.topicId;

                    return (
                      <li
                        key={item.id}
                        className="rounded-xl border border-border p-4 space-y-3"
                      >
                        <div className="flex flex-wrap items-center justify-between gap-4">
                          <div className="min-w-0 flex-1 space-y-1.5">
                            <div className="flex flex-wrap items-center gap-2 text-xs text-muted-foreground">
                              <span className="inline-flex items-center gap-1.5 font-medium text-foreground">
                                <span
                                  className="size-2.5 rounded-full"
                                  style={{ backgroundColor: item.subjectColorHex }}
                                  aria-hidden="true"
                                />
                                {item.subjectName}
                              </span>
                              <span>•</span>
                              <span>{item.planName}</span>
                              {item.overdue && (
                                <span className="rounded-full bg-destructive/15 px-2 py-0.5 font-semibold text-destructive">
                                  Atrasada
                                </span>
                              )}
                              {!item.overdue && item.dueToday && (
                                <span className="rounded-full bg-amber-500/15 px-2 py-0.5 font-semibold text-amber-800 dark:text-amber-300">
                                  Para hoje
                                </span>
                              )}
                            </div>

                            <h2 className="text-base font-semibold tracking-tight">
                              {item.topicName}
                            </h2>

                            <div className="flex flex-wrap items-center gap-x-4 gap-y-1 text-xs text-muted-foreground">
                              <span>
                                Acerto:{" "}
                                <strong className="text-foreground">
                                  {formatAccuracyRate(item.accuracyRate)}
                                </strong>
                              </span>
                              <span>
                                Total:{" "}
                                <strong className="text-foreground">
                                  {item.totalQuestionsAttempted} questões
                                </strong>
                              </span>
                              <span className="inline-flex items-center gap-1">
                                <CalendarClock className="size-3.5" aria-hidden="true" />
                                Data sugerida:{" "}
                                <strong className="text-foreground">
                                  {formatBrDate(item.nextReviewDate)}
                                </strong>
                              </span>
                            </div>
                          </div>

                          <div className="flex flex-wrap items-center gap-2">
                            {isCritical && (
                              <Button
                                type="button"
                                size="sm"
                                variant="secondary"
                                disabled={
                                  !analysisBlockState.canGenerate ||
                                  generatingTopicId !== null ||
                                  Boolean(topicSummary)
                                }
                                onClick={() => void handleGenerateCriticalChecklist(item.topicId)}
                              >
                                <Sparkles className="size-3.5" aria-hidden="true" />
                                {generatingTopicId === item.topicId
                                  ? "Gerando checklist..."
                                  : topicSummary
                                    ? "Checklist gerado"
                                    : "Gerar checklist rápido"}
                              </Button>
                            )}
                            <Button
                              type="button"
                              size="sm"
                              variant={errorPanelOpen ? "secondary" : "outline"}
                              onClick={() =>
                                setOpenErrorNotesTopicId((prev) =>
                                  prev === item.topicId ? null : item.topicId,
                                )
                              }
                            >
                              <BookMarked className="size-3.5" aria-hidden="true" />
                              {pendingNotesCount > 0
                                ? `Caderno de erros (${pendingNotesCount})`
                                : "Caderno de erros"}
                            </Button>
                            {isSafeExternalUrl(item.externalQuestionsUrl) && (
                              <Button asChild size="sm" variant="outline">
                                <a
                                  href={item.externalQuestionsUrl}
                                  target="_blank"
                                  rel="noopener noreferrer"
                                >
                                  Caderno
                                  <ExternalLink className="size-3.5" aria-hidden="true" />
                                </a>
                              </Button>
                            )}
                            <Button asChild size="sm">
                              <Link to={`/foco?topicId=${item.topicId}`}>
                                <Play className="size-3.5" aria-hidden="true" />
                                Revisar agora
                              </Link>
                            </Button>
                          </div>
                        </div>

                        {isCritical && topicSummary && (
                          <CriticalTopicChecklistCard summary={topicSummary} />
                        )}

                        {errorPanelOpen && (
                          <TopicErrorNotesPanel
                            topicId={item.topicId}
                            topicName={item.topicName}
                            isPro={
                              user?.planType === "PRO" || errorNoteQuota?.maxNotes === null
                            }
                            initialNotes={topicNotes}
                            initialQuota={errorNoteQuota}
                            onNotesChanged={(topicId, nextNotes, deltaTotal = 0) => {
                              setErrorNotesByTopic((prev) => ({
                                ...prev,
                                [topicId]: nextNotes,
                              }));
                              if (deltaTotal !== 0) {
                                setErrorNoteQuota((prev) =>
                                  prev
                                    ? {
                                        ...prev,
                                        totalCount: Math.max(0, prev.totalCount + deltaTotal),
                                        canCreateMore:
                                          prev.maxNotes === null ||
                                          Math.max(0, prev.totalCount + deltaTotal) < prev.maxNotes,
                                      }
                                    : prev,
                                );
                              }
                            }}
                          />
                        )}
                      </li>
                    );
                  })}
                </ul>
              </div>
            )}
          </section>
        </div>
      )}

      <ErrorNotesFlashcardsModal
        open={flashcardsOpen}
        isPro={isProUser}
        notes={Object.values(errorNotesByTopic).flat()}
        topicOptions={(() => {
          const map = new Map<string, { topicId: string; topicName: string; subjectName?: string | null }>();
          for (const item of data?.items ?? []) {
            map.set(item.topicId, {
              topicId: item.topicId,
              topicName: item.topicName,
              subjectName: item.subjectName,
            });
          }
          for (const topic of topics) {
            if (!map.has(topic.id)) {
              const subj = subjects.find((s) => s.id === topic.subjectId);
              map.set(topic.id, {
                topicId: topic.id,
                topicName: topic.name,
                subjectName: subj?.name ?? null,
              });
            }
          }
          return Array.from(map.values());
        })()}
        aiQuota={aiQuota}
        aiQuotaLoadFailed={aiQuotaLoadFailed}
        startingCheckout={startingCheckout}
        initialDraft={modalInitialDraft}
        onInitialDraftConsumed={() => setImportedFlashcardDraft(null)}
        onUpgradeToPro={() => void startCheckout()}
        onQuotaUpdated={refreshAiQuota}
        onEnsureTopicsLoaded={ensureTopicCatalogLoaded}
        onClose={() => {
          setFlashcardsOpen(false);
          setImportedFlashcardDraft(null);
        }}
        onNoteUpdated={(updatedNote) => {
          setErrorNotesByTopic((prev) => ({
            ...prev,
            [updatedNote.topicId]: (prev[updatedNote.topicId] ?? []).map((item) =>
              item.id === updatedNote.id ? updatedNote : item,
            ),
          }));
        }}
        onNoteCreated={handleErrorNoteCreated}
      />

      <MiniSimuladoAiModal
        open={miniSimuladoOpen}
        userId={user?.id ?? null}
        isPro={isProUser}
        subjectOptions={(() => {
          const map = new Map<string, string>();
          for (const item of data?.items ?? []) {
            if (item.subjectId && item.subjectName) {
              map.set(item.subjectId, item.subjectName);
            }
          }
          for (const s of subjects) {
            map.set(s.id, s.name);
          }
          return Array.from(map.entries()).map(([subjectId, subjectName]) => ({
            subjectId,
            subjectName,
          }));
        })()}
        aiQuota={aiQuota}
        aiQuotaLoadFailed={aiQuotaLoadFailed}
        startingCheckout={startingCheckout}
        onUpgradeToPro={() => void startCheckout()}
        onQuotaUpdated={refreshAiQuota}
        onClose={() => setMiniSimuladoOpen(false)}
        onNoteCreated={handleErrorNoteCreated}
      />
    </div>
  );
}
