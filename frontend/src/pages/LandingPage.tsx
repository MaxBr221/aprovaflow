import {
  ArrowRight,
  BarChart3,
  BookOpen,
  Check,
  CheckCircle2,
  Crown,
  Flame,
  RefreshCw,
  Sparkles,
  Timer,
} from "lucide-react";
import { Link } from "react-router-dom";
import { PublicPageShell } from "@/components/layout/PublicPageShell";
import { Button } from "@/components/ui/button";
import {
  FREE_FEATURES,
  PRO_ANNUAL_MONTHLY_PRICE,
  PRO_ANNUAL_TOTAL_PRICE,
  PRO_FEATURES,
  PRO_MONTHLY_PRICE,
} from "@/plans/planShowcase";

const HIGHLIGHTS = [
  {
    icon: BookOpen,
    title: "Ciclo automático pelo edital",
    description:
      "Importe seu edital por PDF ou texto com IA, defina pesos de 1 a 3 por matéria e siga a fila sem perder horas montando planilha.",
  },
  {
    icon: Timer,
    title: "Cronômetro Foco, Pomodoro e Zen",
    description:
      "Registre tempo líquido, questões e acertos com cronômetro persistente entre abas e integração direta com Tec Concursos e QConcursos via extensão Chrome.",
  },
  {
    icon: RefreshCw,
    title: "Semáforo + Flashcards Anki SM-2",
    description:
      "Tópicos críticos ficam no radar automático de revisão. Transforme erros e prints de questões (Ctrl+V) em flashcards com Lacuna para Lei Seca.",
  },
  {
    icon: Sparkles,
    title: "Mini-simulado Inédito com IA",
    description:
      "Gere questões inéditas estilo Cebraspe ou Múltipla Escolha focadas exatamente nos seus pontos fracos, com gabarito comentado na hora.",
  },
  {
    icon: BarChart3,
    title: "Gráficos e projeção até a prova",
    description:
      "Acompanhe evolução diária, semanal e mensal, ritmo de cobertura do edital, termômetro de fadiga e simulados com nota líquida.",
  },
  {
    icon: Flame,
    title: "Ofensiva real com dias de folga",
    description:
      "Escolha 0, 1 ou 2 dias fixos de descanso na semana sem zerar sua sequência de estudos — produtividade sustentável de verdade.",
  },
] as const;

export function LandingPage() {
  return (
    <PublicPageShell>
      <div className="space-y-16">
        <section className="mx-auto max-w-3xl space-y-6 py-6 text-center">
          <div className="inline-flex items-center gap-2 rounded-full border border-border bg-muted/40 px-3 py-1 text-xs font-medium text-muted-foreground">
            <CheckCircle2 className="size-3.5 text-primary" aria-hidden="true" />
            Ciclo por peso + Revisões adaptativas + Extensão Tec/QConcursos
          </div>

          <h1 className="text-3xl font-bold tracking-tight sm:text-5xl">
            Aprove sua vaga com ciclo inteligente e revisões sem achismo
          </h1>

          <p className="mx-auto max-w-2xl text-base text-muted-foreground sm:text-lg">
            O AprovaFlow organiza seu edital em fila contínua por peso, mede suas horas líquidas e acertos, agenda revisões no semáforo e transforma seus erros em flashcards Anki e mini-simulados com IA.
          </p>

          <div className="flex flex-wrap items-center justify-center gap-3 pt-2">
            <Button asChild size="lg">
              <Link to="/register">
                Começar grátis agora
                <ArrowRight className="size-4" aria-hidden="true" />
              </Link>
            </Button>
            <Button asChild variant="outline" size="lg">
              <Link to="/login">Já tenho conta</Link>
            </Button>
            <Button asChild variant="ghost" size="lg">
              <Link to="/ajuda">Tirar dúvidas</Link>
            </Button>
          </div>
        </section>

        <section aria-label="Principais funcionalidades" className="space-y-6">
          <div className="text-center">
            <h2 className="text-2xl font-bold tracking-tight">
              Tudo o que o concurseiro precisa em um único fluxo
            </h2>
            <p className="mt-1 text-sm text-muted-foreground">
              Do edital verticalizado até a revisão da véspera, sem planilhas quebradas.
            </p>
          </div>

          <div className="grid gap-4 md:grid-cols-2 lg:grid-cols-3">
            {HIGHLIGHTS.map(({ icon: Icon, title, description }) => (
              <article
                key={title}
                className="space-y-2.5 rounded-xl border border-border bg-card p-5 shadow-xs"
              >
                <div className="inline-flex size-9 items-center justify-center rounded-lg bg-primary/10 text-primary">
                  <Icon className="size-4" aria-hidden="true" />
                </div>
                <h3 className="text-base font-semibold tracking-tight">{title}</h3>
                <p className="text-sm leading-relaxed text-muted-foreground">{description}</p>
              </article>
            ))}
          </div>
        </section>

        <section aria-label="Comparativo de planos" className="space-y-6">
          <div className="text-center">
            <h2 className="text-2xl font-bold tracking-tight">Comece grátis e evolua quando quiser</h2>
            <p className="mt-1 text-sm text-muted-foreground">
              Sem cartão de crédito para testar o ciclo e as revisões no plano Free.
            </p>
          </div>

          <div className="grid gap-6 lg:grid-cols-2">
            <div className="flex flex-col justify-between space-y-6 rounded-xl border border-border p-6">
              <div className="space-y-4">
                <div>
                  <h3 className="text-lg font-semibold">Plano Free</h3>
                  <p className="mt-1 text-3xl font-bold">
                    R$ 0 <span className="text-xs font-normal text-muted-foreground">/mês</span>
                  </p>
                </div>
                <ul className="space-y-2 text-sm">
                  {FREE_FEATURES.map((item) => (
                    <li key={item} className="flex items-start gap-2">
                      <Check className="mt-0.5 size-4 shrink-0 text-emerald-600 dark:text-emerald-400" aria-hidden="true" />
                      <span>{item}</span>
                    </li>
                  ))}
                </ul>
              </div>
              <Button asChild variant="outline" className="w-full">
                <Link to="/register">Criar conta gratuita</Link>
              </Button>
            </div>

            <div className="flex flex-col justify-between space-y-6 rounded-xl border-2 border-primary bg-primary/[0.03] p-6">
              <div className="space-y-4">
                <div className="flex items-center justify-between gap-2">
                  <div>
                    <h3 className="flex items-center gap-2 text-lg font-semibold">
                      <Crown className="size-4 text-amber-500" aria-hidden="true" />
                      Plano Pro
                    </h3>
                    <p className="mt-1 text-3xl font-bold">
                      {PRO_ANNUAL_MONTHLY_PRICE}{" "}
                      <span className="text-xs font-normal text-muted-foreground">/mês no anual</span>
                    </p>
                    <p className="text-xs text-muted-foreground">
                      {PRO_ANNUAL_TOTAL_PRICE}/ano (40% de desconto) ou {PRO_MONTHLY_PRICE}/mês sem fidelidade.
                    </p>
                  </div>
                </div>
                <ul className="space-y-2 text-sm">
                  {PRO_FEATURES.map((item) => (
                    <li key={item} className="flex items-start gap-2">
                      <Check className="mt-0.5 size-4 shrink-0 text-primary" aria-hidden="true" />
                      <span>{item}</span>
                    </li>
                  ))}
                </ul>
              </div>
              <Button asChild className="w-full">
                <Link to="/register">Começar e assinar quando quiser</Link>
              </Button>
            </div>
          </div>
        </section>
      </div>
    </PublicPageShell>
  );
}
