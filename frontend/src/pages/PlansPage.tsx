import { useEffect, useState } from "react";
import { Check, Crown, Sparkles } from "lucide-react";
import { Link } from "react-router-dom";
import { useAuth } from "@/auth/AuthContext";
import { getSubscriptionStatus, type SubscriptionStatusResponse } from "@/auth/billingApi";
import { getMyEntitlements } from "@/auth/entitlementsApi";
import type { PlanEntitlements } from "@/auth/types";
import { useProCheckout } from "@/auth/useProCheckout";
import { Button } from "@/components/ui/button";
import { useAiQuota } from "@/ai/useAiQuota";
import { cn } from "@/lib/utils";

type BillingCycle = "annual" | "monthly";

const FREE_FEATURES: ReadonlyArray<string> = [
  "Até 1 edital ativo com ciclo de estudos por peso",
  "Cronômetro Foco, Pomodoro, Modo Zen e extensão Tec/QC",
  "Revisões Inteligentes no semáforo + Flashcards Anki SM-2",
  "Histórico de desempenho dos últimos 7 dias",
  "Até 10 anotações no Caderno de Erros",
  "1 extração de edital com IA e 3 análises/gerações por mês",
];

const PRO_FEATURES: ReadonlyArray<string> = [
  "Editais ilimitados com mesclagem inteligente entre concursos",
  "Histórico completo (30, 90, 365 dias, Total, Customizar e CSV)",
  "Flashcards Anki ilimitados com Lacuna (Cloze) para Lei Seca",
  "Extrator de Editais por PDF/texto: até 20 extrações por mês com IA",
  "Gerador de Flashcards Anki e checklists críticos com IA: 60/mês",
  "Simulados com nota líquida Cebraspe/Custom e linha de nota de corte",
];

function formatSubscriptionEnd(iso: string | null): string | null {
  if (!iso) {
    return null;
  }
  const date = new Date(iso);
  if (Number.isNaN(date.getTime())) {
    return null;
  }
  return new Intl.DateTimeFormat("pt-BR").format(date);
}

export function PlansPage() {
  const { user } = useAuth();
  const [cycle, setCycle] = useState<BillingCycle>("annual");
  const [entitlements, setEntitlements] = useState<PlanEntitlements | null>(null);
  const [subscription, setSubscription] = useState<SubscriptionStatusResponse | null>(null);
  const [checkoutError, setCheckoutError] = useState<string | null>(null);
  const { quota: aiQuota } = useAiQuota();
  const { startingCheckout, startCheckout } = useProCheckout(setCheckoutError);

  useEffect(() => {
    const controller = new AbortController();

    async function loadPlanDetails() {
      const [entResult, subResult] = await Promise.allSettled([
        getMyEntitlements(controller.signal),
        getSubscriptionStatus(controller.signal),
      ]);
      if (controller.signal.aborted) {
        return;
      }
      if (entResult.status === "fulfilled") {
        setEntitlements(entResult.value);
      }
      if (subResult.status === "fulfilled") {
        setSubscription(subResult.value);
      }
    }

    void loadPlanDetails();
    return () => {
      controller.abort();
    };
  }, []);

  const isPro = (entitlements?.planType ?? user?.planType) === "PRO";
  const periodEndLabel = formatSubscriptionEnd(subscription?.currentPeriodEnd ?? null);

  return (
    <div className="space-y-6">
      <div className="flex flex-wrap items-start justify-between gap-4">
        <div className="space-y-1">
          <div className="flex items-center gap-2">
            <Crown className="size-6 text-amber-500" aria-hidden="true" />
            <h1 className="text-2xl font-bold tracking-tight">Planos e assinatura</h1>
          </div>
          <p className="text-sm text-muted-foreground">
            Compare o plano gratuito com o AprovaFlow Pro para gerenciar múltiplos editais, histórico estendido e IA.
          </p>
        </div>

        <div
          role="group"
          aria-label="Ciclo de cobrança"
          className="inline-flex rounded-lg border border-border bg-muted/40 p-1"
        >
          <button
            type="button"
            aria-pressed={cycle === "annual"}
            onClick={() => setCycle("annual")}
            className={cn(
              "inline-flex items-center gap-1.5 rounded-md px-3 py-1.5 text-xs font-medium transition-colors",
              cycle === "annual"
                ? "bg-background text-foreground shadow-xs"
                : "text-muted-foreground hover:text-foreground",
            )}
          >
            Anual
            <span className="rounded-full bg-emerald-500/15 px-1.5 py-0.5 text-[10px] font-semibold text-emerald-700 dark:text-emerald-300">
              -40%
            </span>
          </button>
          <button
            type="button"
            aria-pressed={cycle === "monthly"}
            onClick={() => setCycle("monthly")}
            className={cn(
              "rounded-md px-3 py-1.5 text-xs font-medium transition-colors",
              cycle === "monthly"
                ? "bg-background text-foreground shadow-xs"
                : "text-muted-foreground hover:text-foreground",
            )}
          >
            Mensal
          </button>
        </div>
      </div>

      {checkoutError && (
        <div
          role="alert"
          className="rounded-lg border border-destructive/40 bg-destructive/10 px-4 py-3 text-sm text-destructive"
        >
          {checkoutError}
        </div>
      )}

      <div className="grid gap-6 lg:grid-cols-2">
        <section
          aria-label="Plano Free"
          className="flex flex-col justify-between space-y-6 rounded-xl border border-border p-6"
        >
          <div className="space-y-4">
            <div className="flex items-start justify-between gap-2">
              <div>
                <h2 className="text-lg font-semibold tracking-tight">Plano Free</h2>
                <p className="text-xs text-muted-foreground">
                  Ideal para começar seu ciclo em 1 edital com constância diária.
                </p>
              </div>
              {!isPro && (
                <span className="rounded-full border border-border bg-secondary px-2.5 py-0.5 text-xs font-medium text-secondary-foreground">
                  Plano atual
                </span>
              )}
            </div>

            <div className="flex items-baseline gap-1">
              <span className="text-3xl font-bold tracking-tight">R$ 0</span>
              <span className="text-xs text-muted-foreground">/mês</span>
            </div>

            <ul className="space-y-2.5 text-sm">
              {FREE_FEATURES.map((feature) => (
                <li key={feature} className="flex items-start gap-2.5">
                  <Check className="mt-0.5 size-4 shrink-0 text-emerald-600 dark:text-emerald-400" aria-hidden="true" />
                  <span>{feature}</span>
                </li>
              ))}
            </ul>
          </div>

          <div className="border-t border-border pt-4">
            <Button asChild variant="outline" className="w-full">
              <Link to="/editais">Continuar no meu edital</Link>
            </Button>
          </div>
        </section>

        <section
          aria-label="Plano Pro"
          className="flex flex-col justify-between space-y-6 rounded-xl border-2 border-primary bg-primary/[0.03] p-6"
        >
          <div className="space-y-4">
            <div className="flex items-start justify-between gap-2">
              <div>
                <div className="flex items-center gap-2">
                  <h2 className="text-lg font-semibold tracking-tight">Plano Pro</h2>
                  <span className="inline-flex items-center gap-1 rounded-full bg-amber-500/15 px-2 py-0.5 text-[11px] font-semibold text-amber-800 dark:text-amber-300">
                    <Sparkles className="size-3" aria-hidden="true" />
                    Recomendado
                  </span>
                </div>
                <p className="text-xs text-muted-foreground">
                  Para quem estuda para múltiplos concursos e quer IA tática sem travas.
                </p>
              </div>
              {isPro && (
                <span className="rounded-full border border-emerald-500/30 bg-emerald-500/10 px-2.5 py-0.5 text-xs font-medium text-emerald-700 dark:text-emerald-300">
                  Ativo
                </span>
              )}
            </div>

            <div className="space-y-1">
              <div className="flex items-baseline gap-1.5">
                <span className="text-3xl font-bold tracking-tight">
                  {cycle === "annual" ? "R$ 17,90" : "R$ 29,90"}
                </span>
                <span className="text-xs text-muted-foreground">/mês</span>
              </div>
              <p className="text-xs text-muted-foreground">
                {cycle === "annual"
                  ? "Equivalente a R$ 214,80 no plano anual (40% de economia vs mensal)."
                  : "Cobrança mensal flexível sem fidelidade."}
              </p>
            </div>

            <ul className="space-y-2.5 text-sm">
              {PRO_FEATURES.map((feature) => (
                <li key={feature} className="flex items-start gap-2.5">
                  <Check className="mt-0.5 size-4 shrink-0 text-primary" aria-hidden="true" />
                  <span>{feature}</span>
                </li>
              ))}
            </ul>
          </div>

          <div className="space-y-2 border-t border-border pt-4">
            {isPro ? (
              <div className="rounded-lg border border-emerald-500/30 bg-emerald-500/10 px-4 py-3 text-center text-sm font-medium text-emerald-800 dark:text-emerald-300">
                Seu plano Pro está ativo
                {periodEndLabel ? ` (vigência até ${periodEndLabel})` : ""}.
              </div>
            ) : (
              <Button
                type="button"
                className="w-full"
                disabled={startingCheckout}
                onClick={() => void startCheckout()}
              >
                <Crown className="size-4" aria-hidden="true" />
                {startingCheckout ? "Abrindo checkout..." : "Assinar Pro agora"}
              </Button>
            )}
          </div>
        </section>
      </div>

      <section
        aria-label="Resumo do seu consumo atual"
        className="rounded-xl border border-border bg-muted/20 p-5"
      >
        <div className="grid gap-4 text-xs sm:grid-cols-3">
          <div>
            <p className="text-muted-foreground">Editais cadastrados</p>
            <p className="mt-1 text-base font-semibold text-foreground">
              {entitlements
                ? entitlements.maxPlans === null
                  ? `${entitlements.currentPlansCount} (ilimitado)`
                  : `${entitlements.currentPlansCount} de ${entitlements.maxPlans}`
                : "—"}
            </p>
          </div>
          <div>
            <p className="text-muted-foreground">Extrações de edital por IA neste mês</p>
            <p className="mt-1 text-base font-semibold text-foreground">
              {aiQuota?.editalExtraction
                ? `${aiQuota.editalExtraction.remaining} de ${aiQuota.editalExtraction.limit} restantes`
                : "—"}
            </p>
          </div>
          <div>
            <p className="text-muted-foreground">Análises táticas e checklists IA</p>
            <p className="mt-1 text-base font-semibold text-foreground">
              {aiQuota?.analysis
                ? `${aiQuota.analysis.remaining} de ${aiQuota.analysis.limit} restantes`
                : "—"}
            </p>
          </div>
        </div>
      </section>
    </div>
  );
}
