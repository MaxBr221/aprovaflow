import { useCallback, useEffect, useState, type FormEvent } from "react";
import { useSearchParams } from "react-router-dom";
import {
  BookOpen,
  Calendar,
  CheckCircle2,
  GitMerge,
  Pencil,
  Plus,
  Sparkles,
  Trash2,
} from "lucide-react";
import { useAuth } from "@/auth/AuthContext";
import { getMyEntitlements } from "@/auth/entitlementsApi";
import { useProCheckout } from "@/auth/useProCheckout";
import type { PlanEntitlements } from "@/auth/types";
import { SubjectCyclePanel } from "@/components/plans/SubjectCyclePanel";
import { TopicsPanel } from "@/components/plans/TopicsPanel";
import { AiEditalExtractorPanel } from "@/components/plans/AiEditalExtractorPanel";
import { Button } from "@/components/ui/button";
import { PageLoadingSkeleton } from "@/components/ui/PageLoadingSkeleton";
import { extractApiErrorMessage } from "@/lib/api";
import { readUserStorage, writeUserStorage } from "@/lib/persistedState";
import {
  activateStudyPlan,
  createStudyPlan,
  createStudyPlanFromTemplate,
  deleteStudyPlan,
  getAiQuota,
  listStudyPlans,
  listSubjects,
  listTopics,
  mergeStudyPlans,
  updateStudyPlan,
} from "@/plans/studyPlansApi";
import type {
  AiQuotaSummary,
  ImportStudyPlanResponse,
  StudyPlan,
  StudyPlanTemplateType,
  Subject,
  Topic,
} from "@/plans/types";
import { cn } from "@/lib/utils";

const TEMPLATE_OPTIONS: ReadonlyArray<{
  type: StudyPlanTemplateType;
  buttonLabel: string;
  subtitle: string;
}> = [
  {
    type: "POLICIAL",
    buttonLabel: "Template Policial",
    subtitle: "PF, PRF e Polícias Civis (6 matérias)",
  },
  {
    type: "TRIBUNAIS",
    buttonLabel: "Template Tribunais",
    subtitle: "TRFs, TRTs, TREs e TJs (6 matérias)",
  },
  {
    type: "ADMINISTRATIVO",
    buttonLabel: "Template Administrativo",
    subtitle: "Autarquias e ministérios (6 matérias)",
  },
  {
    type: "INSS",
    buttonLabel: "Template INSS",
    subtitle: "Técnico do Seguro Social (6 matérias)",
  },
  {
    type: "BANCOS",
    buttonLabel: "Template Bancos",
    subtitle: "Banco do Brasil e Caixa (5 matérias)",
  },
  {
    type: "FISCAL",
    buttonLabel: "Template Fiscal",
    subtitle: "Receita Federal e SEFAZs (6 matérias)",
  },
  {
    type: "OAB",
    buttonLabel: "Template OAB",
    subtitle: "Exame de Ordem 1ª Fase (6 áreas)",
  },
  {
    type: "ENEM",
    buttonLabel: "Template ENEM",
    subtitle: "4 áreas + Redação (6 frentes)",
  },
];

type PlanFormMode = "closed" | "create" | "edit";

export function StudyPlansPage() {
  const { user } = useAuth();
  const [searchParams] = useSearchParams();
  const checkoutQueryStatus = searchParams.get("checkout");
  const initialSavedNav = readUserStorage<{
    selectedPlanId?: string | null;
    selectedSubjectId?: string | null;
    aiExtractorOpen?: boolean;
  }>("plans_nav", user?.id);
  const [entitlements, setEntitlements] = useState<PlanEntitlements | null>(null);
  const [plans, setPlans] = useState<StudyPlan[]>([]);
  const [loadingPlans, setLoadingPlans] = useState(true);
  const [selectedPlanId, setSelectedPlanId] = useState<string | null>(() =>
    typeof initialSavedNav?.selectedPlanId === "string" ? initialSavedNav.selectedPlanId : null,
  );

  const [subjects, setSubjects] = useState<Subject[]>([]);
  const [loadingSubjects, setLoadingSubjects] = useState(false);
  const [selectedSubjectId, setSelectedSubjectId] = useState<string | null>(() =>
    typeof initialSavedNav?.selectedSubjectId === "string" ? initialSavedNav.selectedSubjectId : null,
  );

  const [topics, setTopics] = useState<Topic[]>([]);
  const [loadingTopics, setLoadingTopics] = useState(false);

  const [errorMessage, setErrorMessage] = useState<string | null>(null);
  const { startingCheckout, startCheckout } = useProCheckout(setErrorMessage);
  const [creatingTemplate, setCreatingTemplate] = useState<StudyPlanTemplateType | null>(null);
  const [busyPlanAction, setBusyPlanAction] = useState(false);
  const [confirmDeletePlanId, setConfirmDeletePlanId] = useState<string | null>(null);

  const [planFormMode, setPlanFormMode] = useState<PlanFormMode>("closed");
  const [planNameInput, setPlanNameInput] = useState("");
  const [planDescriptionInput, setPlanDescriptionInput] = useState("");
  const [planExamDateInput, setPlanExamDateInput] = useState("");

  const [mergeFormOpen, setMergeFormOpen] = useState(false);
  const [mergeSelectedPlanIds, setMergeSelectedPlanIds] = useState<string[]>([]);
  const [mergeNameInput, setMergeNameInput] = useState("");
  const [mergeDescriptionInput, setMergeDescriptionInput] = useState("");
  const [mergeActivate, setMergeActivate] = useState(false);
  const [mergeSummaryBanner, setMergeSummaryBanner] = useState<string | null>(null);
  const [aiQuota, setAiQuota] = useState<AiQuotaSummary | null>(null);
  const [aiExtractorOpen, setAiExtractorOpen] = useState<boolean>(() =>
    Boolean(initialSavedNav?.aiExtractorOpen),
  );
  const [aiImportBanner, setAiImportBanner] = useState<string | null>(null);

  useEffect(() => {
    if (!user?.id) {
      return;
    }
    writeUserStorage("plans_nav", user.id, {
      selectedPlanId,
      selectedSubjectId,
      aiExtractorOpen,
    });
  }, [user?.id, selectedPlanId, selectedSubjectId, aiExtractorOpen]);

  const selectedPlan = plans.find((plan) => plan.id === selectedPlanId) ?? null;
  const selectedSubject =
    subjects.find((subject) => subject.id === selectedSubjectId) ?? null;
  const isFreePlan = (entitlements?.planType ?? user?.planType) !== "PRO";
  const maxFreePlans = entitlements?.maxPlans ?? 1;
  const canCreateMorePlans = !isFreePlan || plans.length < maxFreePlans;
  const isAiEmailUnverified = aiQuota
    ? !aiQuota.emailVerified
    : user?.emailVerified === false;
  const isAiUnavailable = aiQuota ? !aiQuota.aiConfigured : false;
  const isAiQuotaExhausted = aiQuota ? aiQuota.editalExtraction.remaining <= 0 : false;
  const canStartAiExtraction =
    canCreateMorePlans && !isAiEmailUnverified && !isAiUnavailable && !isAiQuotaExhausted;
  const aiExtractionBlockReason = !canCreateMorePlans
    ? "Limite de 1 edital do plano Free atingido. Exclua ou atualize para o plano Pro."
    : isAiEmailUnverified
      ? "Confirme seu e-mail para liberar a extração por IA."
      : isAiUnavailable
        ? "Extração por IA indisponível no momento no servidor."
        : isAiQuotaExhausted
          ? "Cota mensal de extrações por IA esgotada para este mês UTC."
          : null;

  const refreshAiQuota = useCallback(async (signal?: AbortSignal) => {
    try {
      const loaded = await getAiQuota(signal);
      if (!signal?.aborted) {
        setAiQuota(loaded);
      }
    } catch {
      // Mantém página utilizável mesmo se /api/v1/ai/quota não estiver disponível.
    }
  }, []);

  useEffect(() => {
    const controller = new AbortController();
    void getMyEntitlements(controller.signal)
      .then((res) => {
        if (!controller.signal.aborted) {
          setEntitlements(res);
        }
      })
      .catch(() => {
        // Usa user.planType do AuthContext caso /me/entitlements não esteja disponível.
      });
    void refreshAiQuota(controller.signal);
    return () => controller.abort();
  }, [refreshAiQuota]);

  const refreshPlans = useCallback(
    async (preferredPlanId?: string | null, signal?: AbortSignal) => {
      try {
        const loaded = await listStudyPlans(signal);
        if (signal?.aborted) {
          return;
        }
        setPlans(loaded);
        setSelectedPlanId((current) => {
          if (preferredPlanId && loaded.some((p) => p.id === preferredPlanId)) {
            return preferredPlanId;
          }
          if (current && loaded.some((p) => p.id === current)) {
            return current;
          }
          return loaded.find((p) => p.active)?.id ?? loaded[0]?.id ?? null;
        });
      } catch (err) {
        if (!signal?.aborted) {
          setErrorMessage(
            extractApiErrorMessage(err, "Não foi possível carregar seus editais."),
          );
        }
      } finally {
        if (!signal?.aborted) {
          setLoadingPlans(false);
        }
      }
    },
    [],
  );

  useEffect(() => {
    const controller = new AbortController();
    void refreshPlans(null, controller.signal);
    return () => controller.abort();
  }, [refreshPlans]);

  const refreshSubjects = useCallback(
    async (planId: string, preferredSubjectId?: string | null, signal?: AbortSignal) => {
      try {
        setLoadingSubjects(true);
        const loaded = await listSubjects(planId, signal);
        if (signal?.aborted) {
          return;
        }
        setSubjects(loaded);
        setSelectedSubjectId((current) => {
          if (preferredSubjectId && loaded.some((s) => s.id === preferredSubjectId)) {
            return preferredSubjectId;
          }
          if (current && loaded.some((s) => s.id === current)) {
            return current;
          }
          return loaded[0]?.id ?? null;
        });
      } catch (err) {
        if (!signal?.aborted) {
          setErrorMessage(
            extractApiErrorMessage(err, "Não foi possível carregar as matérias do ciclo."),
          );
        }
      } finally {
        if (!signal?.aborted) {
          setLoadingSubjects(false);
        }
      }
    },
    [],
  );

  useEffect(() => {
    if (!selectedPlanId) {
      setSubjects([]);
      setSelectedSubjectId(null);
      return;
    }
    const controller = new AbortController();
    void refreshSubjects(selectedPlanId, null, controller.signal);
    return () => controller.abort();
  }, [refreshSubjects, selectedPlanId]);

  const refreshTopics = useCallback(async (subjectId: string, signal?: AbortSignal) => {
    try {
      setLoadingTopics(true);
      const loaded = await listTopics(subjectId, signal);
      if (!signal?.aborted) {
        setTopics(loaded);
      }
    } catch (err) {
      if (!signal?.aborted) {
        setErrorMessage(
          extractApiErrorMessage(err, "Não foi possível carregar os tópicos da matéria."),
        );
      }
    } finally {
      if (!signal?.aborted) {
        setLoadingTopics(false);
      }
    }
  }, []);

  useEffect(() => {
    if (!selectedSubjectId) {
      setTopics([]);
      return;
    }
    const controller = new AbortController();
    void refreshTopics(selectedSubjectId, controller.signal);
    return () => controller.abort();
  }, [refreshTopics, selectedSubjectId]);

  function openCreatePlanForm() {
    setErrorMessage(null);
    setConfirmDeletePlanId(null);
    setAiExtractorOpen(false);
    setMergeFormOpen(false);
    setPlanNameInput("");
    setPlanDescriptionInput("");
    setPlanExamDateInput("");
    setPlanFormMode("create");
  }

  function openEditPlanForm(plan: StudyPlan) {
    setErrorMessage(null);
    setConfirmDeletePlanId(null);
    setAiExtractorOpen(false);
    setMergeFormOpen(false);
    setPlanNameInput(plan.name);
    setPlanDescriptionInput(plan.description ?? "");
    setPlanExamDateInput(plan.examDate ?? "");
    setPlanFormMode("edit");
  }

  async function handleTemplateClick(type: StudyPlanTemplateType) {
    setErrorMessage(null);
    setConfirmDeletePlanId(null);
    setAiExtractorOpen(false);
    setCreatingTemplate(type);
    try {
      const created = await createStudyPlanFromTemplate(type);
      setPlanFormMode("closed");
      await refreshPlans(created.id);
    } catch (err) {
      setErrorMessage(
        extractApiErrorMessage(err, "Não foi possível criar o edital a partir do template."),
      );
    } finally {
      setCreatingTemplate(null);
    }
  }

  async function handlePlanSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setErrorMessage(null);
    setBusyPlanAction(true);
    const payload = {
      name: planNameInput.trim(),
      description: planDescriptionInput.trim() || null,
      examDate: planExamDateInput || null,
    };

    try {
      if (planFormMode === "create") {
        const created = await createStudyPlan(payload);
        setPlanFormMode("closed");
        await refreshPlans(created.id);
      } else if (planFormMode === "edit" && selectedPlan) {
        const updated = await updateStudyPlan(selectedPlan.id, payload);
        setPlanFormMode("closed");
        await refreshPlans(updated.id);
      }
    } catch (err) {
      setErrorMessage(extractApiErrorMessage(err, "Não foi possível salvar o edital."));
    } finally {
      setBusyPlanAction(false);
    }
  }

  async function handleActivatePlan(planId: string) {
    setErrorMessage(null);
    setBusyPlanAction(true);
    try {
      const activated = await activateStudyPlan(planId);
      await refreshPlans(activated.id);
    } catch (err) {
      setErrorMessage(extractApiErrorMessage(err, "Não foi possível ativar o edital."));
    } finally {
      setBusyPlanAction(false);
    }
  }

  async function handleDeletePlan(planId: string) {
    setErrorMessage(null);
    setBusyPlanAction(true);
    try {
      await deleteStudyPlan(planId);
      setConfirmDeletePlanId(null);
      if (planFormMode === "edit" && selectedPlanId === planId) {
        setPlanFormMode("closed");
      }
      await refreshPlans(null);
    } catch (err) {
      setErrorMessage(extractApiErrorMessage(err, "Não foi possível excluir o edital."));
    } finally {
      setBusyPlanAction(false);
    }
  }

  function openMergeForm() {
    setErrorMessage(null);
    setMergeSummaryBanner(null);
    setAiImportBanner(null);
    setAiExtractorOpen(false);
    setPlanFormMode("closed");
    setMergeSelectedPlanIds([]);
    setMergeNameInput("");
    setMergeDescriptionInput("");
    setMergeActivate(false);
    setMergeFormOpen(true);
  }

  function openAiExtractor() {
    setErrorMessage(null);
    setAiImportBanner(null);
    setMergeFormOpen(false);
    setPlanFormMode("closed");
    setAiExtractorOpen(true);
  }

  async function handleAiImported(result: ImportStudyPlanResponse) {
    setAiExtractorOpen(false);
    setAiImportBanner(
      `Edital "${result.plan.name}" importado com ${result.subjectsCount} matérias e ${result.topicsCount} tópicos.`,
    );
    await refreshPlans(result.plan.id);
    await refreshAiQuota();
  }

  function toggleMergePlanSelection(planId: string) {
    setMergeSelectedPlanIds((current) =>
      current.includes(planId)
        ? current.filter((id) => id !== planId)
        : [...current, planId],
    );
  }

  async function handleMergeSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (mergeSelectedPlanIds.length < 2) {
      setErrorMessage("Selecione pelo menos 2 editais para mesclar.");
      return;
    }

    setErrorMessage(null);
    setBusyPlanAction(true);
    try {
      const result = await mergeStudyPlans({
        sourcePlanIds: mergeSelectedPlanIds,
        name: mergeNameInput.trim(),
        description: mergeDescriptionInput.trim() || null,
        examDate: null,
        activate: mergeActivate,
      });
      setMergeFormOpen(false);
      setMergeSummaryBanner(
        `Edital "${result.plan.name}" criado: ${result.mergedSubjectsCount} matérias (${result.deduplicatedSubjectsCount} unificadas) e ${result.mergedTopicsCount} tópicos (${result.deduplicatedTopicsCount} unificados).`,
      );
      await refreshPlans(result.plan.id);
    } catch (err) {
      setErrorMessage(extractApiErrorMessage(err, "Não foi possível mesclar os editais."));
    } finally {
      setBusyPlanAction(false);
    }
  }

  return (
    <div className="space-y-6">
      <div className="flex flex-wrap items-start justify-between gap-4">
        <div className="space-y-1">
          <h1 className="text-2xl font-bold tracking-tight">Meus Editais e Ciclo</h1>
          <p className="text-sm text-muted-foreground">
            Estruture seus editais, organize a ordem do ciclo de estudos e cadastre tópicos em lote.
          </p>
        </div>

        <div className="flex flex-wrap items-center gap-2">
          {plans.length >= 2 && !isFreePlan && (
            <Button
              type="button"
              variant="outline"
              onClick={openMergeForm}
              disabled={busyPlanAction}
            >
              <GitMerge className="size-4" aria-hidden="true" />
              Mesclar editais
            </Button>
          )}
          <Button
            type="button"
            variant="outline"
            onClick={openAiExtractor}
            disabled={busyPlanAction || !canStartAiExtraction}
          >
            <Sparkles className="size-4" aria-hidden="true" />
            Extrair edital com IA
          </Button>
          <Button
            type="button"
            variant="default"
            onClick={openCreatePlanForm}
            disabled={busyPlanAction || !canCreateMorePlans}
          >
            <Plus className="size-4" aria-hidden="true" />
            Novo edital
          </Button>
        </div>
      </div>

      {canCreateMorePlans && isAiEmailUnverified && (
        <div
          role="region"
          aria-label="Verificação de e-mail para IA"
          className="rounded-lg border border-amber-500/40 bg-amber-500/10 px-4 py-2.5 text-sm text-foreground"
        >
          Confirme seu e-mail para liberar a extração por IA e montar seu ciclo automaticamente.
        </div>
      )}

      {canCreateMorePlans && !isAiEmailUnverified && isAiUnavailable && (
        <div
          role="region"
          aria-label="Disponibilidade da IA"
          className="rounded-lg border border-border bg-secondary/40 px-4 py-2.5 text-sm text-muted-foreground"
        >
          Extração por IA indisponível no momento no servidor. Você pode continuar criando via template ou manualmente.
        </div>
      )}

      {canCreateMorePlans && !isAiEmailUnverified && !isAiUnavailable && isAiQuotaExhausted && (
        <div
          role="region"
          aria-label="Cota mensal de extração por IA atingida"
          className="flex flex-wrap items-center justify-between gap-3 rounded-lg border border-amber-500/40 bg-amber-500/10 px-4 py-2.5 text-sm text-foreground"
        >
          <span>
            Cota mensal de extrações por IA esgotada ({aiQuota?.editalExtraction.used}/{aiQuota?.editalExtraction.limit}). {isFreePlan ? "Faça upgrade para o plano Pro para ampliar sua cota mensal." : "Sua cota renova no próximo mês UTC."}
          </span>
          {isFreePlan && (
            <Button
              type="button"
              size="sm"
              variant="default"
              disabled={startingCheckout}
              onClick={() => void startCheckout()}
            >
              {startingCheckout ? "Abrindo checkout..." : "Assinar Pro"}
            </Button>
          )}
        </div>
      )}

      {!canCreateMorePlans && (
        <div
          role="region"
          aria-label="Limite de editais do plano Free"
          className="flex flex-wrap items-center justify-between gap-3 rounded-lg border border-amber-500/40 bg-amber-500/10 px-4 py-2.5 text-sm text-foreground"
        >
          <span>
            Plano Free: limite de 1 edital atingido ({plans.length}/{maxFreePlans}). Faça upgrade para o plano Pro para criar ou mesclar múltiplos editais.
          </span>
          <Button
            type="button"
            size="sm"
            variant="default"
            disabled={startingCheckout}
            onClick={() => void startCheckout()}
          >
            {startingCheckout ? "Abrindo checkout..." : "Assinar Pro"}
          </Button>
        </div>
      )}

      {checkoutQueryStatus === "success" && (
        <div
          role="status"
          className="rounded-lg border border-emerald-500/40 bg-emerald-500/10 px-4 py-3 text-sm text-foreground"
        >
          Assinatura iniciada! Assim que a confirmação do Stripe for processada, seu plano Pro será liberado automaticamente.
        </div>
      )}

      {checkoutQueryStatus === "cancel" && (
        <div
          role="status"
          className="rounded-lg border border-border bg-secondary/40 px-4 py-3 text-sm text-muted-foreground"
        >
          Checkout cancelado. Você continua no plano Free.
        </div>
      )}

      {aiImportBanner && (
        <div
          role="status"
          className="rounded-lg border border-emerald-500/40 bg-emerald-500/10 px-4 py-3 text-sm text-foreground"
        >
          {aiImportBanner}
        </div>
      )}

      {mergeSummaryBanner && (
        <div
          role="status"
          className="rounded-lg border border-emerald-500/40 bg-emerald-500/10 px-4 py-3 text-sm text-foreground"
        >
          {mergeSummaryBanner}
        </div>
      )}

      {errorMessage && (
        <div
          role="alert"
          className="rounded-lg border border-destructive/40 bg-destructive/10 px-4 py-3 text-sm text-destructive"
        >
          {errorMessage}
        </div>
      )}

      {aiExtractorOpen && (
        <AiEditalExtractorPanel
          userId={user?.id ?? null}
          quota={aiQuota}
          hasExistingPlans={plans.length > 0}
          canStartExtraction={canStartAiExtraction}
          extractionBlockReason={aiExtractionBlockReason}
          onQuotaChanged={() => refreshAiQuota()}
          onImported={handleAiImported}
          onClose={() => setAiExtractorOpen(false)}
          onError={setErrorMessage}
        />
      )}

      <section
        aria-label="Templates de editais prontos"
        className="rounded-xl border border-border bg-secondary/30 p-4"
      >
        <div className="mb-3 flex items-center gap-2">
          <Sparkles className="size-4 text-primary" aria-hidden="true" />
          <h2 className="text-sm font-semibold">Comece em 1 clique com um template pronto</h2>
        </div>
        <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-4">
          {TEMPLATE_OPTIONS.map((tpl) => (
            <Button
              key={tpl.type}
              type="button"
              variant="outline"
              className="h-auto flex-col items-start gap-1 p-3 text-left"
              disabled={creatingTemplate !== null || !canCreateMorePlans}
              onClick={() => void handleTemplateClick(tpl.type)}
            >
              <span className="font-semibold">
                {creatingTemplate === tpl.type ? "Criando..." : tpl.buttonLabel}
              </span>
              <span className="text-xs font-normal text-muted-foreground">
                {tpl.subtitle}
              </span>
            </Button>
          ))}
        </div>
      </section>

      {mergeFormOpen && (
        <form
          aria-label="Mesclar editais"
          onSubmit={(e) => void handleMergeSubmit(e)}
          className="space-y-4 rounded-xl border border-border bg-background p-5 shadow-xs"
        >
          <div className="space-y-1">
            <h2 className="text-base font-semibold">Mesclar editais parecidos</h2>
            <p className="text-xs text-muted-foreground">
              Cria um novo edital unificando matérias e tópicos em comum sem alterar os editais originais.
            </p>
          </div>

          <fieldset className="space-y-2">
            <legend className="text-sm font-medium">
              Selecione 2 ou mais editais ({mergeSelectedPlanIds.length} selecionados)
            </legend>
            <div className="grid gap-2 sm:grid-cols-2">
              {plans.map((plan) => (
                <label
                  key={plan.id}
                  className="flex cursor-pointer items-center gap-2 rounded-lg border border-border px-3 py-2 text-sm hover:bg-accent/40"
                >
                  <input
                    type="checkbox"
                    checked={mergeSelectedPlanIds.includes(plan.id)}
                    onChange={() => toggleMergePlanSelection(plan.id)}
                    className="size-4 rounded border-input accent-primary"
                  />
                  <span className="font-medium">{plan.name}</span>
                </label>
              ))}
            </div>
          </fieldset>

          <div className="grid gap-4 sm:grid-cols-2">
            <div className="space-y-1.5">
              <label htmlFor="merge-plan-name-input" className="block text-sm font-medium">
                Nome do edital mesclado
              </label>
              <input
                id="merge-plan-name-input"
                type="text"
                required
                maxLength={150}
                value={mergeNameInput}
                onChange={(e) => setMergeNameInput(e.target.value)}
                placeholder="Ex.: PF + PRF Unificado"
                className="flex h-9 w-full rounded-md border border-input bg-background px-3 py-1 text-sm shadow-xs outline-none focus-visible:ring-[3px] focus-visible:ring-ring/50"
              />
            </div>

            <div className="space-y-1.5">
              <label htmlFor="merge-plan-description-input" className="block text-sm font-medium">
                Descrição (opcional)
              </label>
              <input
                id="merge-plan-description-input"
                type="text"
                maxLength={500}
                value={mergeDescriptionInput}
                onChange={(e) => setMergeDescriptionInput(e.target.value)}
                placeholder="Observações do ciclo unificado"
                className="flex h-9 w-full rounded-md border border-input bg-background px-3 py-1 text-sm shadow-xs outline-none focus-visible:ring-[3px] focus-visible:ring-ring/50"
              />
            </div>
          </div>

          <label className="inline-flex cursor-pointer items-center gap-2 text-sm font-medium">
            <input
              type="checkbox"
              checked={mergeActivate}
              onChange={(e) => setMergeActivate(e.target.checked)}
              className="size-4 rounded border-input accent-primary"
            />
            Ativar novo edital imediatamente
          </label>

          <div className="flex flex-wrap items-center gap-2">
            <Button
              type="submit"
              disabled={busyPlanAction || mergeSelectedPlanIds.length < 2}
            >
              Confirmar mesclagem
            </Button>
            <Button
              type="button"
              variant="ghost"
              disabled={busyPlanAction}
              onClick={() => setMergeFormOpen(false)}
            >
              Cancelar
            </Button>
          </div>
        </form>
      )}

      {planFormMode !== "closed" && (
        <form
          onSubmit={(e) => void handlePlanSubmit(e)}
          className="space-y-4 rounded-xl border border-border bg-background p-5 shadow-xs"
        >
          <h2 className="text-base font-semibold">
            {planFormMode === "create" ? "Criar novo edital" : "Editar edital"}
          </h2>

          <div className="grid gap-4 sm:grid-cols-3">
            <div className="space-y-1.5 sm:col-span-2">
              <label htmlFor="plan-name-input" className="block text-sm font-medium">
                Nome do edital
              </label>
              <input
                id="plan-name-input"
                type="text"
                required
                maxLength={150}
                value={planNameInput}
                onChange={(e) => setPlanNameInput(e.target.value)}
                placeholder="Ex.: Polícia Federal — Agente"
                className="flex h-9 w-full rounded-md border border-input bg-background px-3 py-1 text-sm shadow-xs outline-none focus-visible:ring-[3px] focus-visible:ring-ring/50"
              />
            </div>

            <div className="space-y-1.5">
              <label htmlFor="plan-exam-date-input" className="block text-sm font-medium">
                Data da prova (opcional)
              </label>
              <input
                id="plan-exam-date-input"
                type="date"
                value={planExamDateInput}
                onChange={(e) => setPlanExamDateInput(e.target.value)}
                className="flex h-9 w-full rounded-md border border-input bg-background px-3 py-1 text-sm shadow-xs outline-none focus-visible:ring-[3px] focus-visible:ring-ring/50"
              />
            </div>
          </div>

          <div className="space-y-1.5">
            <label htmlFor="plan-description-input" className="block text-sm font-medium">
              Descrição do edital
            </label>
            <input
              id="plan-description-input"
              type="text"
              maxLength={500}
              value={planDescriptionInput}
              onChange={(e) => setPlanDescriptionInput(e.target.value)}
              placeholder="Foco principal, banca ou observações"
              className="flex h-9 w-full rounded-md border border-input bg-background px-3 py-1 text-sm shadow-xs outline-none focus-visible:ring-[3px] focus-visible:ring-ring/50"
            />
          </div>

          <div className="flex flex-wrap items-center gap-2">
            <Button type="submit" disabled={busyPlanAction}>
              {planFormMode === "create" ? "Criar edital" : "Salvar edital"}
            </Button>
            <Button
              type="button"
              variant="ghost"
              disabled={busyPlanAction}
              onClick={() => setPlanFormMode("closed")}
            >
              Cancelar
            </Button>
          </div>
        </form>
      )}

      {loadingPlans ? (
        <PageLoadingSkeleton label="Carregando editais..." cards={2} />
      ) : plans.length === 0 ? (
        <section className="space-y-3 rounded-xl border border-dashed border-border p-8 text-center">
          <BookOpen className="mx-auto size-8 text-muted-foreground" aria-hidden="true" />
          <h2 className="text-lg font-semibold">Você ainda não possui editais cadastrados</h2>
          <p className="mx-auto max-w-md text-sm text-muted-foreground">
            Escolha um dos templates prontos acima ou crie um edital personalizado para montar seu ciclo de estudos.
          </p>
        </section>
      ) : (
        <div className="grid gap-6 lg:grid-cols-12">
          <aside className="space-y-3 lg:col-span-4" aria-label="Lista de editais">
            <h2 className="text-sm font-semibold text-muted-foreground">Editais ({plans.length})</h2>
            <ul className="space-y-2">
              {plans.map((plan) => {
                const isSelected = plan.id === selectedPlan?.id;
                return (
                  <li key={plan.id}>
                    <button
                      type="button"
                      onClick={() => {
                        setSelectedPlanId(plan.id);
                        setConfirmDeletePlanId(null);
                      }}
                      className={cn(
                        "w-full rounded-xl border p-3.5 text-left transition-colors",
                        isSelected
                          ? "border-primary bg-primary/5"
                          : "border-border bg-background hover:bg-accent/50",
                      )}
                    >
                      <div className="flex items-start justify-between gap-2">
                        <span className="font-semibold">{plan.name}</span>
                        {plan.active && (
                          <span className="inline-flex shrink-0 items-center gap-1 rounded-full bg-emerald-500/15 px-2 py-0.5 text-xs font-medium text-emerald-700 dark:text-emerald-300">
                            <CheckCircle2 className="size-3" aria-hidden="true" />
                            Ativo
                          </span>
                        )}
                      </div>
                      {plan.description && (
                        <p className="mt-1 line-clamp-2 text-xs text-muted-foreground">
                          {plan.description}
                        </p>
                      )}
                      {plan.examDate && (
                        <p className="mt-2 inline-flex items-center gap-1 text-xs text-muted-foreground">
                          <Calendar className="size-3" aria-hidden="true" />
                          Prova: {plan.examDate}
                        </p>
                      )}
                    </button>
                  </li>
                );
              })}
            </ul>
          </aside>

          {selectedPlan && (
            <section className="space-y-6 lg:col-span-8">
              <div className="rounded-xl border border-border p-5">
                <div className="flex flex-wrap items-start justify-between gap-4">
                  <div className="space-y-1">
                    <div className="flex flex-wrap items-center gap-2">
                      <h2 className="text-xl font-bold tracking-tight">{selectedPlan.name}</h2>
                      {selectedPlan.active && (
                        <span className="rounded-full bg-emerald-500/15 px-2.5 py-0.5 text-xs font-medium text-emerald-700 dark:text-emerald-300">
                          Edital ativo
                        </span>
                      )}
                    </div>
                    {selectedPlan.description && (
                      <p className="text-sm text-muted-foreground">{selectedPlan.description}</p>
                    )}
                  </div>

                  <div className="flex flex-wrap items-center gap-2">
                    {!selectedPlan.active && (
                      <Button
                        type="button"
                        variant="secondary"
                        size="sm"
                        disabled={busyPlanAction}
                        onClick={() => void handleActivatePlan(selectedPlan.id)}
                      >
                        Ativar edital
                      </Button>
                    )}
                    <Button
                      type="button"
                      variant="outline"
                      size="sm"
                      disabled={busyPlanAction}
                      onClick={() => openEditPlanForm(selectedPlan)}
                    >
                      <Pencil className="size-3.5" aria-hidden="true" />
                      Editar edital
                    </Button>

                    {confirmDeletePlanId === selectedPlan.id ? (
                      <div
                        role="group"
                        aria-label="Confirmar exclusão do edital"
                        className="flex items-center gap-1.5"
                      >
                        <Button
                          type="button"
                          variant="destructive"
                          size="sm"
                          disabled={busyPlanAction}
                          onClick={() => void handleDeletePlan(selectedPlan.id)}
                        >
                          Confirmar exclusão
                        </Button>
                        <Button
                          type="button"
                          variant="ghost"
                          size="sm"
                          disabled={busyPlanAction}
                          onClick={() => setConfirmDeletePlanId(null)}
                        >
                          Cancelar
                        </Button>
                      </div>
                    ) : (
                      <Button
                        type="button"
                        variant="outline"
                        size="sm"
                        disabled={busyPlanAction}
                        onClick={() => setConfirmDeletePlanId(selectedPlan.id)}
                      >
                        <Trash2 className="size-3.5" aria-hidden="true" />
                        Excluir edital
                      </Button>
                    )}
                  </div>
                </div>
              </div>

              <div className="grid gap-6 md:grid-cols-12">
                <SubjectCyclePanel
                  key={selectedPlan.id}
                  planId={selectedPlan.id}
                  subjects={subjects}
                  loading={loadingSubjects}
                  selectedSubjectId={selectedSubject?.id ?? null}
                  onSelectSubject={setSelectedSubjectId}
                  onSubjectsChanged={(preferredId) =>
                    refreshSubjects(selectedPlan.id, preferredId)
                  }
                  onError={setErrorMessage}
                />

                <TopicsPanel
                  key={selectedSubject?.id ?? "no-subject"}
                  subject={selectedSubject}
                  topics={topics}
                  loading={loadingTopics}
                  onTopicsChanged={() =>
                    selectedSubject
                      ? refreshTopics(selectedSubject.id)
                      : Promise.resolve()
                  }
                  onError={setErrorMessage}
                />
              </div>
            </section>
          )}
        </div>
      )}
    </div>
  );
}
