import {
  Crown,
  Gift,
  Inbox,
  MailCheck,
  Search,
  Send,
  ShieldCheck,
  Sparkles,
  Users,
} from "lucide-react";
import { useEffect, useState, type FormEvent } from "react";
import {
  getAdminOverview,
  grantAdminCourtesyPro,
  listAdminTickets,
  listAdminUsers,
  replyAdminTicket,
  type AdminOverview,
  type AdminUserItem,
  type CourtesyProAction,
} from "@/admin/adminApi";
import { Button } from "@/components/ui/button";
import { extractApiErrorMessage } from "@/lib/api";
import { cn } from "@/lib/utils";
import {
  SUPPORT_CATEGORY_LABELS,
  SUPPORT_STATUS_LABELS,
  type SupportTicketItem,
  type SupportTicketStatus,
} from "@/support/supportApi";

type AdminTab = "tickets" | "users";
type TicketFilter = "ALL" | SupportTicketStatus;

function formatDateTime(iso: string | null | undefined): string {
  if (!iso) {
    return "";
  }
  const date = new Date(iso);
  if (Number.isNaN(date.getTime())) {
    return "";
  }
  return new Intl.DateTimeFormat("pt-BR", {
    dateStyle: "short",
    timeStyle: "short",
  }).format(date);
}

function formatDateOnly(iso: string | null | undefined): string {
  if (!iso) {
    return "";
  }
  const date = new Date(iso);
  if (Number.isNaN(date.getTime())) {
    return "";
  }
  return new Intl.DateTimeFormat("pt-BR", {
    dateStyle: "short",
  }).format(date);
}

export function AdminPage() {
  const [activeTab, setActiveTab] = useState<AdminTab>("tickets");
  const [overview, setOverview] = useState<AdminOverview | null>(null);
  const [overviewError, setOverviewError] = useState<string | null>(null);

  const [tickets, setTickets] = useState<SupportTicketItem[]>([]);
  const [ticketFilter, setTicketFilter] = useState<TicketFilter>("ALL");
  const [loadingTickets, setLoadingTickets] = useState(true);
  const [replyDrafts, setReplyDrafts] = useState<Record<string, string>>({});
  const [replyStatuses, setReplyStatuses] = useState<Record<string, SupportTicketStatus>>({});
  const [sendingTicketId, setSendingTicketId] = useState<string | null>(null);
  const [ticketFeedback, setTicketFeedback] = useState<string | null>(null);
  const [ticketError, setTicketError] = useState<string | null>(null);

  const [users, setUsers] = useState<AdminUserItem[]>([]);
  const [userSearch, setUserSearch] = useState("");
  const [loadingUsers, setLoadingUsers] = useState(false);
  const [updatingUserId, setUpdatingUserId] = useState<string | null>(null);
  const [userFeedback, setUserFeedback] = useState<string | null>(null);
  const [userError, setUserError] = useState<string | null>(null);

  useEffect(() => {
    const controller = new AbortController();
    void getAdminOverview(controller.signal)
      .then((data) => {
        if (!controller.signal.aborted) {
          setOverview(data);
        }
      })
      .catch((error) => {
        if (!controller.signal.aborted) {
          setOverviewError(
            extractApiErrorMessage(error, "Não foi possível carregar o resumo administrativo."),
          );
        }
      });
    return () => controller.abort();
  }, []);

  useEffect(() => {
    const controller = new AbortController();
    setLoadingTickets(true);
    const statusParam = ticketFilter === "ALL" ? undefined : ticketFilter;
    void listAdminTickets(statusParam, controller.signal)
      .then((items) => {
        if (!controller.signal.aborted) {
          setTickets(items);
        }
      })
      .catch((error) => {
        if (!controller.signal.aborted) {
          setTicketError(
            extractApiErrorMessage(error, "Não foi possível carregar os chamados de suporte."),
          );
        }
      })
      .finally(() => {
        if (!controller.signal.aborted) {
          setLoadingTickets(false);
        }
      });
    return () => controller.abort();
  }, [ticketFilter]);

  useEffect(() => {
    if (activeTab !== "users") {
      return;
    }
    const controller = new AbortController();
    setLoadingUsers(true);
    void listAdminUsers(userSearch, controller.signal)
      .then((items) => {
        if (!controller.signal.aborted) {
          setUsers(items);
        }
      })
      .catch((error) => {
        if (!controller.signal.aborted) {
          setUserError(
            extractApiErrorMessage(error, "Não foi possível carregar a lista de estudantes."),
          );
        }
      })
      .finally(() => {
        if (!controller.signal.aborted) {
          setLoadingUsers(false);
        }
      });
    return () => controller.abort();
  }, [activeTab, userSearch]);

  async function refreshOverviewSilently() {
    try {
      const next = await getAdminOverview();
      setOverview(next);
    } catch {
      // Mantém métricas atuais se a atualização silenciosa falhar.
    }
  }

  async function handleReplySubmit(event: FormEvent<HTMLFormElement>, ticket: SupportTicketItem) {
    event.preventDefault();
    const draft = (replyDrafts[ticket.id] ?? "").trim();
    if (!draft) {
      return;
    }
    setSendingTicketId(ticket.id);
    setTicketError(null);
    setTicketFeedback(null);

    try {
      const status = replyStatuses[ticket.id] ?? "RESOLVED";
      const updated = await replyAdminTicket(ticket.id, {
        reply: draft,
        status,
      });
      setTickets((prev) => prev.map((item) => (item.id === updated.id ? updated : item)));
      setReplyDrafts((prev) => ({ ...prev, [ticket.id]: "" }));
      setTicketFeedback(
        `Resposta salva e enviada por e-mail para ${updated.requesterEmail}.`,
      );
      void refreshOverviewSilently();
    } catch (error) {
      setTicketError(
        extractApiErrorMessage(error, "Não foi possível enviar a resposta do chamado."),
      );
    } finally {
      setSendingTicketId(null);
    }
  }

  async function handleCourtesyAction(target: AdminUserItem, action: CourtesyProAction) {
    setUpdatingUserId(target.id);
    setUserError(null);
    setUserFeedback(null);
    try {
      const updated = await grantAdminCourtesyPro(target.id, action);
      setUsers((prev) => prev.map((item) => (item.id === updated.id ? updated : item)));
      setUserFeedback(
        updated.planType === "PRO"
          ? `Plano Pro de cortesia ativado para ${updated.email}.`
          : `Conta ${updated.email} retornou para o plano Free.`,
      );
      void refreshOverviewSilently();
    } catch (error) {
      setUserError(
        extractApiErrorMessage(
          error,
          "Não foi possível alterar a cortesia Pro deste estudante.",
        ),
      );
    } finally {
      setUpdatingUserId(null);
    }
  }

  return (
    <div className="space-y-6">
      <div className="space-y-1">
        <div className="flex items-center gap-2">
          <ShieldCheck className="size-6 text-emerald-600 dark:text-emerald-400" aria-hidden="true" />
          <h1 className="text-2xl font-bold tracking-tight">Painel Administrativo</h1>
        </div>
        <p className="text-sm text-muted-foreground">
          Acompanhe métricas do SaaS, responda chamados do /ajuda por e-mail e gerencie planos Pro de cortesia.
        </p>
      </div>

      {overviewError && (
        <div
          role="alert"
          className="rounded-lg border border-destructive/40 bg-destructive/10 px-4 py-3 text-sm text-destructive"
        >
          {overviewError}
        </div>
      )}

      <section aria-label="Resumo do SaaS" className="grid gap-3 sm:grid-cols-2 lg:grid-cols-5">
        <div className="rounded-xl border border-border bg-card p-4">
          <div className="flex items-center justify-between text-xs text-muted-foreground">
            <span>Total de usuários</span>
            <Users className="size-4 text-primary" aria-hidden="true" />
          </div>
          <p className="mt-2 text-2xl font-bold tabular-nums">
            {overview ? overview.totalUsers : "—"}
          </p>
          <p className="mt-0.5 text-xs text-muted-foreground">
            {overview ? `${overview.freeUsers} no plano Free` : "Carregando..."}
          </p>
        </div>

        <div className="rounded-xl border border-border bg-card p-4">
          <div className="flex items-center justify-between text-xs text-muted-foreground">
            <span>Pro Pagos (Stripe)</span>
            <Crown className="size-4 text-amber-500" aria-hidden="true" />
          </div>
          <p className="mt-2 text-2xl font-bold tabular-nums">
            {overview ? overview.paidProUsers : "—"}
          </p>
          <p className="mt-0.5 text-xs text-muted-foreground">Assinaturas ativas</p>
        </div>

        <div className="rounded-xl border border-border bg-card p-4">
          <div className="flex items-center justify-between text-xs text-muted-foreground">
            <span>Pro de Cortesia</span>
            <Gift className="size-4 text-emerald-500" aria-hidden="true" />
          </div>
          <p className="mt-2 text-2xl font-bold tabular-nums">
            {overview ? overview.courtesyProUsers : "—"}
          </p>
          <p className="mt-0.5 text-xs text-muted-foreground">Parceiros e testes ativos</p>
        </div>

        <div className="rounded-xl border border-border bg-card p-4">
          <div className="flex items-center justify-between text-xs text-muted-foreground">
            <span>Chamados pendentes</span>
            <Inbox className="size-4 text-primary" aria-hidden="true" />
          </div>
          <p className="mt-2 text-2xl font-bold tabular-nums">
            {overview ? overview.openTickets + overview.inProgressTickets : "—"}
          </p>
          <p className="mt-0.5 text-xs text-muted-foreground">
            {overview ? `${overview.resolvedTickets} respondidos` : "Central /ajuda"}
          </p>
        </div>

        <div className="rounded-xl border border-border bg-card p-4">
          <div className="flex items-center justify-between text-xs text-muted-foreground">
            <span>Uso de IA no mês</span>
            <Sparkles className="size-4 text-violet-500" aria-hidden="true" />
          </div>
          <p className="mt-2 text-2xl font-bold tabular-nums">
            {overview ? overview.aiRequestsThisMonth : "—"}
          </p>
          <p className="mt-0.5 text-xs text-muted-foreground">Extrações + análises</p>
        </div>
      </section>

      <div className="flex flex-wrap gap-2 border-b border-border pb-3">
        <Button
          type="button"
          variant={activeTab === "tickets" ? "default" : "outline"}
          size="sm"
          onClick={() => setActiveTab("tickets")}
        >
          <Inbox className="size-4" aria-hidden="true" />
          Chamados de Suporte
        </Button>
        <Button
          type="button"
          variant={activeTab === "users" ? "default" : "outline"}
          size="sm"
          onClick={() => setActiveTab("users")}
        >
          <Users className="size-4" aria-hidden="true" />
          Usuários e Cortesia Pro
        </Button>
      </div>

      {activeTab === "tickets" && (
        <section aria-label="Gestão de chamados de suporte" className="space-y-4">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <div className="flex flex-wrap gap-1.5">
              {(
                [
                  ["ALL", "Todos"],
                  ["OPEN", "Abertos"],
                  ["IN_PROGRESS", "Em análise"],
                  ["RESOLVED", "Respondidos"],
                ] as const
              ).map(([key, label]) => (
                <Button
                  key={key}
                  type="button"
                  size="sm"
                  variant={ticketFilter === key ? "secondary" : "ghost"}
                  onClick={() => setTicketFilter(key)}
                  className="h-7 text-xs"
                >
                  {label}
                </Button>
              ))}
            </div>
          </div>

          {ticketError && (
            <div
              role="alert"
              className="rounded-lg border border-destructive/40 bg-destructive/10 px-3.5 py-2.5 text-sm text-destructive"
            >
              {ticketError}
            </div>
          )}

          {ticketFeedback && (
            <div
              role="status"
              className="flex items-center gap-2 rounded-lg border border-emerald-500/40 bg-emerald-500/10 px-3.5 py-2.5 text-sm text-emerald-800 dark:text-emerald-300"
            >
              <MailCheck className="size-4 shrink-0" aria-hidden="true" />
              <span>{ticketFeedback}</span>
            </div>
          )}

          {loadingTickets ? (
            <p className="text-sm text-muted-foreground">Carregando chamados...</p>
          ) : tickets.length === 0 ? (
            <div className="rounded-xl border border-border bg-card p-6 text-center text-sm text-muted-foreground">
              Nenhum chamado encontrado para este filtro.
            </div>
          ) : (
            <ul className="space-y-4">
              {tickets.map((ticket) => (
                <li
                  key={ticket.id}
                  className="space-y-3 rounded-xl border border-border bg-card p-5"
                >
                  <div className="flex flex-wrap items-start justify-between gap-2">
                    <div className="space-y-0.5">
                      <h2 className="font-semibold text-foreground">{ticket.subject}</h2>
                      <p className="text-xs text-muted-foreground">
                        {ticket.requesterName} ({ticket.requesterEmail}) •{" "}
                        {formatDateTime(ticket.createdAt)}
                        {ticket.pageUrl ? ` • Origem: ${ticket.pageUrl}` : ""}
                      </p>
                    </div>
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

                  <p className="whitespace-pre-line rounded-lg bg-muted/40 p-3 text-sm text-foreground">
                    {ticket.message}
                  </p>

                  {ticket.adminReply && (
                    <div className="rounded-lg border border-emerald-500/30 bg-emerald-500/5 p-3 text-sm">
                      <p className="text-xs font-semibold text-emerald-700 dark:text-emerald-300">
                        Resposta enviada ({formatDateTime(ticket.repliedAt)})
                      </p>
                      <p className="mt-1 whitespace-pre-line text-foreground">
                        {ticket.adminReply}
                      </p>
                    </div>
                  )}

                  <form
                    onSubmit={(e) => handleReplySubmit(e, ticket)}
                    className="space-y-2.5 pt-1"
                  >
                    <label
                      htmlFor={`ticket-reply-${ticket.id}`}
                      className="block text-xs font-medium text-muted-foreground"
                    >
                      Responder por e-mail
                    </label>
                    <textarea
                      id={`ticket-reply-${ticket.id}`}
                      aria-label={`Resposta para ${ticket.subject}`}
                      rows={3}
                      maxLength={3000}
                      required
                      value={replyDrafts[ticket.id] ?? ""}
                      onChange={(e) =>
                        setReplyDrafts((prev) => ({
                          ...prev,
                          [ticket.id]: e.target.value,
                        }))
                      }
                      placeholder={
                        ticket.adminReply
                          ? "Enviar nova resposta / complemento por e-mail..."
                          : "Escreva a resposta que será enviada por e-mail via Brevo e ficará visível no /ajuda..."
                      }
                      className="flex w-full rounded-md border border-input bg-background px-3 py-2 text-sm shadow-xs outline-none focus-visible:ring-[3px] focus-visible:ring-ring/50"
                    />
                    <div className="flex flex-wrap items-center justify-between gap-2">
                      <select
                        aria-label={`Status ao responder ${ticket.subject}`}
                        value={replyStatuses[ticket.id] ?? "RESOLVED"}
                        onChange={(e) =>
                          setReplyStatuses((prev) => ({
                            ...prev,
                            [ticket.id]: e.target.value as SupportTicketStatus,
                          }))
                        }
                        className="h-8 rounded-md border border-input bg-background px-2.5 text-xs"
                      >
                        <option value="RESOLVED">Marcar como Respondido</option>
                        <option value="IN_PROGRESS">Manter Em análise</option>
                      </select>

                      <Button
                        type="submit"
                        size="sm"
                        disabled={
                          sendingTicketId === ticket.id ||
                          !(replyDrafts[ticket.id] ?? "").trim()
                        }
                      >
                        <Send className="size-3.5" aria-hidden="true" />
                        {sendingTicketId === ticket.id
                          ? "Enviando..."
                          : "Enviar resposta por e-mail"}
                      </Button>
                    </div>
                  </form>
                </li>
              ))}
            </ul>
          )}
        </section>
      )}

      {activeTab === "users" && (
        <section aria-label="Gestão de usuários e Pro de cortesia" className="space-y-4">
          <div className="relative max-w-md">
            <Search
              className="pointer-events-none absolute top-2.5 left-3 size-4 text-muted-foreground"
              aria-hidden="true"
            />
            <input
              type="search"
              aria-label="Buscar usuário por nome ou e-mail"
              value={userSearch}
              onChange={(e) => setUserSearch(e.target.value)}
              placeholder="Buscar por nome ou e-mail..."
              className="flex h-9 w-full rounded-md border border-input bg-background pr-3 pl-9 text-sm shadow-xs outline-none focus-visible:ring-[3px] focus-visible:ring-ring/50"
            />
          </div>

          {userError && (
            <div
              role="alert"
              className="rounded-lg border border-destructive/40 bg-destructive/10 px-3.5 py-2.5 text-sm text-destructive"
            >
              {userError}
            </div>
          )}

          {userFeedback && (
            <div
              role="status"
              className="rounded-lg border border-emerald-500/40 bg-emerald-500/10 px-3.5 py-2.5 text-sm text-emerald-800 dark:text-emerald-300"
            >
              {userFeedback}
            </div>
          )}

          {loadingUsers ? (
            <p className="text-sm text-muted-foreground">Carregando usuários...</p>
          ) : users.length === 0 ? (
            <div className="rounded-xl border border-border bg-card p-6 text-center text-sm text-muted-foreground">
              Nenhum usuário encontrado.
            </div>
          ) : (
            <ul className="divide-y divide-border rounded-xl border border-border bg-card">
              {users.map((student) => {
                const isBusy = updatingUserId === student.id;
                const isPaid = student.hasActivePaidSubscription;
                return (
                  <li
                    key={student.id}
                    className="flex flex-col gap-3 p-4 lg:flex-row lg:items-center lg:justify-between"
                  >
                    <div className="space-y-1">
                      <div className="flex flex-wrap items-center gap-2">
                        <span className="font-medium text-foreground">{student.name}</span>
                        <span
                          className={cn(
                            "rounded px-1.5 py-0.5 text-[11px] font-semibold",
                            student.planType === "PRO"
                              ? "bg-amber-500/15 text-amber-700 dark:text-amber-300"
                              : "bg-secondary text-secondary-foreground",
                          )}
                        >
                          {student.planType}
                        </span>
                        {isPaid && (
                          <span className="rounded bg-emerald-500/15 px-2 py-0.5 text-[11px] font-medium text-emerald-700 dark:text-emerald-300">
                            Assinante Stripe
                          </span>
                        )}
                        {!isPaid &&
                          student.planType === "PRO" &&
                          student.proCourtesyExpiresAt && (
                            <span className="rounded bg-violet-500/15 px-2 py-0.5 text-[11px] font-medium text-violet-700 dark:text-violet-300">
                              Cortesia até {formatDateOnly(student.proCourtesyExpiresAt)}
                            </span>
                          )}
                        {!isPaid &&
                          student.planType === "PRO" &&
                          !student.proCourtesyExpiresAt && (
                            <span className="rounded bg-violet-500/15 px-2 py-0.5 text-[11px] font-medium text-violet-700 dark:text-violet-300">
                              Pro Vitalício (Cortesia)
                            </span>
                          )}
                      </div>
                      <p className="text-xs text-muted-foreground">
                        {student.email} • {student.authProvider} • Ofensiva:{" "}
                        {student.currentStreakDays}d • Cadastro:{" "}
                        {formatDateOnly(student.createdAt)}
                      </p>
                    </div>

                    <div className="flex flex-wrap items-center gap-1.5">
                      <Button
                        type="button"
                        variant="outline"
                        size="sm"
                        disabled={isBusy || isPaid}
                        onClick={() => handleCourtesyAction(student, "DAYS_7")}
                        className="h-7 text-xs"
                      >
                        +7 dias Pro
                      </Button>
                      <Button
                        type="button"
                        variant="outline"
                        size="sm"
                        disabled={isBusy || isPaid}
                        onClick={() => handleCourtesyAction(student, "DAYS_30")}
                        className="h-7 text-xs"
                      >
                        +30 dias Pro
                      </Button>
                      <Button
                        type="button"
                        variant="outline"
                        size="sm"
                        disabled={isBusy || isPaid}
                        onClick={() => handleCourtesyAction(student, "LIFETIME")}
                        className="h-7 text-xs"
                      >
                        Pro Vitalício
                      </Button>
                      {student.planType === "PRO" && !isPaid && (
                        <Button
                          type="button"
                          variant="ghost"
                          size="sm"
                          disabled={isBusy}
                          onClick={() => handleCourtesyAction(student, "REVOKE_TO_FREE")}
                          className="h-7 text-xs text-destructive hover:text-destructive"
                        >
                          Voltar p/ Free
                        </Button>
                      )}
                    </div>
                  </li>
                );
              })}
            </ul>
          )}
        </section>
      )}
    </div>
  );
}
