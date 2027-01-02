import { ChevronDown, ExternalLink, LifeBuoy, MailCheck, Send } from "lucide-react";
import { useEffect, useState, type FormEvent } from "react";
import { useLocation } from "react-router-dom";
import { useAuth } from "@/auth/AuthContext";
import { PublicPageShell } from "@/components/layout/PublicPageShell";
import { Button } from "@/components/ui/button";
import { extractApiErrorMessage } from "@/lib/api";
import { CHROME_EXTENSION_STORE_URL, SUPPORT_CONTACT_EMAIL } from "@/lib/brand";
import { cn } from "@/lib/utils";
import {
  createSupportTicket,
  listMySupportTickets,
  SUPPORT_CATEGORY_LABELS,
  SUPPORT_STATUS_LABELS,
  type SupportTicketCategory,
  type SupportTicketItem,
} from "@/support/supportApi";

interface FaqItem {
  question: string;
  answer: string;
  steps?: ReadonlyArray<string>;
  externalLink?: {
    label: string;
    href: string;
  } | null;
}

const FAQS: ReadonlyArray<FaqItem> = [
  {
    question: "Como funciona a diferença entre o Plano Free e o Plano Pro?",
    answer:
      "O Free permite 1 edital ativo com ciclo completo, revisões no semáforo, flashcards Anki SM-2, 1 extração de edital com IA e 3 análises/mês. O Pro libera múltiplos editais com mesclagem, histórico completo + CSV, flashcards ilimitados com Lacuna (Cloze) e print Ctrl+V, Mini-simulado Inédito IA e cotas ampliadas de IA.",
  },
  {
    question: "Como usar a extensão do Chrome no Tec Concursos e QConcursos?",
    answer:
      "A extensão evita digitação manual enquanto você resolve baterias de questões. Depois de instalar e fixar o ícone do AprovaFlow na barra do Chrome:",
    steps: [
      "Modo Placar (/foco): terminou a bateria no Tec ou QConcursos? Clique no ícone da extensão naquela mesma aba, confira Questões resolvidas e Acertos preenchidos automaticamente e clique em \"Enviar para o AprovaFlow\" para jogar direto no seu cronômetro sem perder o tempo.",
      "Modo Capturar Erro: errou uma questão importante? Clique na extensão e troque a chavinha superior para \"Capturar Erro\". Ela lê enunciado, gabarito e comentário da página e abre /revisoes com o Novo flashcard pré-preenchido para você escolher o tópico e salvar.",
      "URL do AprovaFlow: no primeiro uso, confira se o campo de URL aponta para este site (o endereço fica salvo para os próximos envios).",
    ],
    externalLink: CHROME_EXTENSION_STORE_URL
      ? {
          label: "Instalar extensão na Chrome Web Store",
          href: CHROME_EXTENSION_STORE_URL,
        }
      : null,
  },
  {
    question: "Como configuro dias de folga sem zerar minha ofensiva?",
    answer:
      "No menu lateral ou topo, clique em 'Conta e meta semanal'. Primeiro escolha quantos dias de folga você tem na semana (0, 1 ou 2) e depois marque os dias fixos. Essa proteção funciona tanto no plano Free quanto no Pro.",
  },
  {
    question: "Como cancelo ou altero o cartão da minha assinatura Pro?",
    answer:
      "Acesse a tela 'Planos' ('Assinatura Pro' no menu) e clique em 'Gerenciar ou cancelar assinatura'. Você será levado ao Portal oficial da Stripe para atualizar pagamento, baixar faturas ou cancelar quando quiser.",
  },
];

function formatTicketDate(iso: string): string {
  const date = new Date(iso);
  if (Number.isNaN(date.getTime())) {
    return "";
  }
  return new Intl.DateTimeFormat("pt-BR", {
    dateStyle: "short",
    timeStyle: "short",
  }).format(date);
}

export function SupportHelpContent() {
  const { status, user } = useAuth();
  const isAuthenticated = status === "authenticated" && user !== null;
  const location = useLocation();

  const [requesterName, setRequesterName] = useState("");
  const [requesterEmail, setRequesterEmail] = useState("");
  const [category, setCategory] = useState<SupportTicketCategory>("QUESTION");
  const [subject, setSubject] = useState("");
  const [message, setMessage] = useState("");
  const [submitting, setSubmitting] = useState(false);
  const [submitError, setSubmitError] = useState<string | null>(null);
  const [submittedTicket, setSubmittedTicket] = useState<SupportTicketItem | null>(null);

  const [myTickets, setMyTickets] = useState<SupportTicketItem[]>([]);
  const [loadingTickets, setLoadingTickets] = useState(false);

  useEffect(() => {
    if (!isAuthenticated) {
      setMyTickets([]);
      return;
    }
    if (user?.name && !requesterName) {
      setRequesterName(user.name);
    }

    const controller = new AbortController();
    setLoadingTickets(true);
    void listMySupportTickets(controller.signal)
      .then((tickets) => {
        if (!controller.signal.aborted) {
          setMyTickets(tickets);
        }
      })
      .catch(() => {
        // Falha silenciosa ao listar histórico para não bloquear envio de novo chamado.
      })
      .finally(() => {
        if (!controller.signal.aborted) {
          setLoadingTickets(false);
        }
      });

    return () => controller.abort();
  }, [isAuthenticated, user?.name]);

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setSubmitError(null);
    setSubmittedTicket(null);
    setSubmitting(true);

    try {
      const created = await createSupportTicket({
        requesterName: requesterName.trim() || undefined,
        requesterEmail: isAuthenticated ? undefined : requesterEmail.trim(),
        category,
        subject: subject.trim(),
        message: message.trim(),
        pageUrl: `${location.pathname}${location.search}`,
      });
      setSubmittedTicket(created);
      setSubject("");
      setMessage("");
      if (!isAuthenticated) {
        setRequesterName("");
        setRequesterEmail("");
      } else {
        setMyTickets((prev) => [created, ...prev]);
      }
    } catch (error) {
      setSubmitError(
        extractApiErrorMessage(
          error,
          "Não foi possível enviar sua mensagem agora. Tente novamente em instantes.",
        ),
      );
    } finally {
      setSubmitting(false);
    }
  }

  return (
    <div className="space-y-8">
      <div className="space-y-1">
        <div className="flex items-center gap-2">
          <LifeBuoy className="size-6 text-primary" aria-hidden="true" />
          <h1 className="text-2xl font-bold tracking-tight">Ajuda e Suporte</h1>
        </div>
        <p className="text-sm text-muted-foreground">
          Tire dúvidas, relate algum problema ou envie sugestões diretamente para a equipe do AprovaFlow.
        </p>
      </div>

      <div className="grid gap-6 lg:grid-cols-5">
        <section
          aria-label="Formulário de contato com suporte"
          className="space-y-4 rounded-xl border border-border bg-card p-6 lg:col-span-3"
        >
          <div className="space-y-1">
            <h2 className="text-lg font-semibold tracking-tight">Enviar mensagem</h2>
            <p className="text-xs text-muted-foreground">
              {isAuthenticated
                ? `Responderemos no e-mail da sua conta (${user?.email}).`
                : `Você também pode enviar sem login ou falar direto em ${SUPPORT_CONTACT_EMAIL}.`}
            </p>
          </div>

          {submitError && (
            <div
              role="alert"
              className="rounded-lg border border-destructive/40 bg-destructive/10 px-3 py-2 text-sm text-destructive"
            >
              {submitError}
            </div>
          )}

          {submittedTicket && (
            <div
              role="status"
              className="flex items-start gap-2.5 rounded-lg border border-emerald-500/40 bg-emerald-500/10 px-3.5 py-3 text-sm text-emerald-800 dark:text-emerald-300"
            >
              <MailCheck className="mt-0.5 size-4 shrink-0" aria-hidden="true" />
              <div>
                <p className="font-medium">
                  Mensagem enviada com sucesso! Protocolo {submittedTicket.id.slice(0, 8)}.
                </p>
                <p className="text-xs opacity-90">
                  Retornaremos para {submittedTicket.requesterEmail} assim que possível.
                </p>
              </div>
            </div>
          )}

          <form onSubmit={handleSubmit} className="space-y-4">
            {!isAuthenticated && (
              <div className="grid gap-4 sm:grid-cols-2">
                <div className="space-y-1.5">
                  <label htmlFor="support-name" className="block text-sm font-medium">
                    Seu nome
                  </label>
                  <input
                    id="support-name"
                    type="text"
                    required
                    maxLength={120}
                    value={requesterName}
                    onChange={(e) => setRequesterName(e.target.value)}
                    placeholder="Ex.: Ana Silva"
                    className="flex h-9 w-full rounded-md border border-input bg-background px-3 py-1 text-sm shadow-xs outline-none focus-visible:ring-[3px] focus-visible:ring-ring/50"
                  />
                </div>
                <div className="space-y-1.5">
                  <label htmlFor="support-email" className="block text-sm font-medium">
                    Seu e-mail
                  </label>
                  <input
                    id="support-email"
                    type="email"
                    required
                    maxLength={254}
                    value={requesterEmail}
                    onChange={(e) => setRequesterEmail(e.target.value)}
                    placeholder="voce@exemplo.com"
                    className="flex h-9 w-full rounded-md border border-input bg-background px-3 py-1 text-sm shadow-xs outline-none focus-visible:ring-[3px] focus-visible:ring-ring/50"
                  />
                </div>
              </div>
            )}

            <div className="grid gap-4 sm:grid-cols-2">
              <div className="space-y-1.5">
                <label htmlFor="support-category" className="block text-sm font-medium">
                  Categoria
                </label>
                <select
                  id="support-category"
                  value={category}
                  onChange={(e) => setCategory(e.target.value as SupportTicketCategory)}
                  className="flex h-9 w-full rounded-md border border-input bg-background px-3 py-1 text-sm shadow-xs outline-none focus-visible:ring-[3px] focus-visible:ring-ring/50"
                >
                  {(Object.keys(SUPPORT_CATEGORY_LABELS) as SupportTicketCategory[]).map((key) => (
                    <option key={key} value={key}>
                      {SUPPORT_CATEGORY_LABELS[key]}
                    </option>
                  ))}
                </select>
              </div>

              <div className="space-y-1.5">
                <label htmlFor="support-subject" className="block text-sm font-medium">
                  Assunto
                </label>
                <input
                  id="support-subject"
                  type="text"
                  required
                  maxLength={160}
                  value={subject}
                  onChange={(e) => setSubject(e.target.value)}
                  placeholder="Resumo rápido do pedido"
                  className="flex h-9 w-full rounded-md border border-input bg-background px-3 py-1 text-sm shadow-xs outline-none focus-visible:ring-[3px] focus-visible:ring-ring/50"
                />
              </div>
            </div>

            <div className="space-y-1.5">
              <label htmlFor="support-message" className="block text-sm font-medium">
                Mensagem
              </label>
              <textarea
                id="support-message"
                required
                rows={5}
                maxLength={3000}
                value={message}
                onChange={(e) => setMessage(e.target.value)}
                placeholder="Descreva sua dúvida, sugestão ou passo a passo do erro..."
                className="flex w-full rounded-md border border-input bg-background px-3 py-2 text-sm shadow-xs outline-none focus-visible:ring-[3px] focus-visible:ring-ring/50"
              />
            </div>

            <Button type="submit" disabled={submitting} className="w-full sm:w-auto">
              <Send className="size-4" aria-hidden="true" />
              {submitting ? "Enviando..." : "Enviar mensagem"}
            </Button>
          </form>
        </section>

        <section aria-label="Dúvidas frequentes" className="space-y-3 lg:col-span-2">
          <h2 className="text-lg font-semibold tracking-tight">Perguntas frequentes</h2>
          <div className="space-y-3">
            {FAQS.map((faq) => (
              <details
                key={faq.question}
                className="group rounded-xl border border-border bg-card p-4 text-sm"
              >
                <summary className="flex cursor-pointer list-none items-center justify-between gap-2 font-medium text-foreground">
                  <span>{faq.question}</span>
                  <ChevronDown
                    className="size-4 shrink-0 text-muted-foreground transition-transform group-open:rotate-180"
                    aria-hidden="true"
                  />
                </summary>
                <div className="mt-2.5 space-y-2 leading-relaxed text-muted-foreground">
                  <p>{faq.answer}</p>
                  {faq.steps && (
                    <ol className="list-decimal space-y-1.5 pl-4">
                      {faq.steps.map((step) => (
                        <li key={step}>{step}</li>
                      ))}
                    </ol>
                  )}
                  {faq.externalLink && (
                    <a
                      href={faq.externalLink.href}
                      target="_blank"
                      rel="noopener noreferrer"
                      className="inline-flex items-center gap-1.5 text-xs font-medium text-primary underline underline-offset-4"
                    >
                      {faq.externalLink.label}
                      <ExternalLink className="size-3.5" aria-hidden="true" />
                    </a>
                  )}
                </div>
              </details>
            ))}
          </div>
        </section>
      </div>

      {isAuthenticated && (
        <section
          aria-label="Meus chamados enviados"
          className="space-y-3 rounded-xl border border-border bg-card p-6"
        >
          <h2 className="text-lg font-semibold tracking-tight">Meus chamados enviados</h2>
          {loadingTickets ? (
            <p className="text-sm text-muted-foreground">Carregando seu histórico...</p>
          ) : myTickets.length === 0 ? (
            <p className="text-sm text-muted-foreground">
              Você ainda não enviou nenhuma dúvida ou solicitação por aqui.
            </p>
          ) : (
            <ul className="divide-y divide-border">
              {myTickets.map((ticket) => (
                <li key={ticket.id} className="space-y-1 py-3 first:pt-0 last:pb-0">
                  <div className="flex flex-wrap items-center justify-between gap-2">
                    <span className="font-medium text-foreground">{ticket.subject}</span>
                    <div className="flex items-center gap-2 text-xs">
                      <span className="rounded bg-secondary px-2 py-0.5 text-secondary-foreground">
                        {SUPPORT_CATEGORY_LABELS[ticket.category]}
                      </span>
                      <span
                        className={cn(
                          "rounded px-2 py-0.5 font-medium",
                          ticket.status === "RESOLVED"
                            ? "bg-emerald-500/15 text-emerald-700 dark:text-emerald-300"
                            : ticket.status === "IN_PROGRESS"
                              ? "bg-amber-500/15 text-amber-800 dark:text-amber-300"
                              : "bg-primary/10 text-primary",
                        )}
                      >
                        {SUPPORT_STATUS_LABELS[ticket.status]}
                      </span>
                    </div>
                  </div>
                  <p className="text-sm text-muted-foreground">{ticket.message}</p>
                  {ticket.adminReply && (
                    <div className="mt-2 rounded-lg border border-primary/25 bg-primary/5 px-3.5 py-2.5 text-sm">
                      <p className="text-xs font-semibold text-primary">
                        Resposta da equipe AprovaFlow
                        {ticket.repliedAt ? ` • ${formatTicketDate(ticket.repliedAt)}` : ""}
                      </p>
                      <p className="mt-1 whitespace-pre-line text-foreground">
                        {ticket.adminReply}
                      </p>
                    </div>
                  )}
                  <p className="text-xs text-muted-foreground">
                    Enviado em {formatTicketDate(ticket.createdAt)} • Protocolo {ticket.id.slice(0, 8)}
                  </p>
                </li>
              ))}
            </ul>
          )}
        </section>
      )}
    </div>
  );
}

export function SupportHelpPublicPage() {
  return (
    <PublicPageShell>
      <SupportHelpContent />
    </PublicPageShell>
  );
}
