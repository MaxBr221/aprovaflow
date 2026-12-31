import { useEffect, useState, type FormEvent } from "react";
import { Crown, Sparkles, Target, User as UserIcon, X } from "lucide-react";
import { useNavigate } from "react-router-dom";
import { getAiQuota } from "@/ai/aiApi";
import type { AiQuotaSummary } from "@/ai/types";
import type { WeekdayKey } from "@/auth/types";
import { useAuth } from "@/auth/AuthContext";
import { getSubscriptionStatus, type SubscriptionStatusResponse } from "@/auth/billingApi";
import { useProCheckout } from "@/auth/useProCheckout";
import { updateUserProfile } from "@/auth/userApi";
import { Button } from "@/components/ui/button";
import { useOptionalToast } from "@/components/ui/ToastContext";
import { extractApiErrorMessage } from "@/lib/api";
import { cn } from "@/lib/utils";

const GOAL_PRESETS = [
  { label: "5h/sem", minutes: 300 },
  { label: "10h/sem", minutes: 600 },
  { label: "15h/sem", minutes: 900 },
  { label: "20h/sem", minutes: 1200 },
  { label: "30h/sem", minutes: 1800 },
];

interface AccountSettingsModalProps {
  open: boolean;
  onClose: () => void;
  onGoalUpdated?: (weeklyGoalMinutes: number) => void;
}

function formatGoalHours(minutes: number): string {
  if (!Number.isFinite(minutes) || minutes <= 0) {
    return "0h";
  }
  const hrs = Math.floor(minutes / 60);
  const mins = minutes % 60;
  return mins === 0 ? `${hrs}h por semana` : `${hrs}h ${mins}min por semana`;
}

const REST_COUNT_OPTIONS: ReadonlyArray<{ count: 0 | 1 | 2; label: string }> = [
  { count: 0, label: "0 dias" },
  { count: 1, label: "1 dia" },
  { count: 2, label: "2 dias" },
];

const WEEKDAY_CHIPS: ReadonlyArray<{
  key: WeekdayKey;
  shortLabel: string;
  fullLabel: string;
}> = [
  { key: "SUNDAY", shortLabel: "Dom", fullLabel: "Domingo" },
  { key: "MONDAY", shortLabel: "Seg", fullLabel: "Segunda-feira" },
  { key: "TUESDAY", shortLabel: "Ter", fullLabel: "Terça-feira" },
  { key: "WEDNESDAY", shortLabel: "Qua", fullLabel: "Quarta-feira" },
  { key: "THURSDAY", shortLabel: "Qui", fullLabel: "Quinta-feira" },
  { key: "FRIDAY", shortLabel: "Sex", fullLabel: "Sexta-feira" },
  { key: "SATURDAY", shortLabel: "Sáb", fullLabel: "Sábado" },
];

const CANONICAL_WEEKDAY_ORDER: ReadonlyArray<WeekdayKey> = [
  "MONDAY",
  "TUESDAY",
  "WEDNESDAY",
  "THURSDAY",
  "FRIDAY",
  "SATURDAY",
  "SUNDAY",
];

function sortCanonicalWeekdays(days: WeekdayKey[]): WeekdayKey[] {
  return [...days].sort(
    (a, b) => CANONICAL_WEEKDAY_ORDER.indexOf(a) - CANONICAL_WEEKDAY_ORDER.indexOf(b),
  );
}

export function AccountSettingsModal({
  open,
  onClose,
  onGoalUpdated,
}: AccountSettingsModalProps) {
  const { user, updateUserProfileState } = useAuth();
  const navigate = useNavigate();
  const { showToast } = useOptionalToast();

  const [nameInput, setNameInput] = useState("");
  const [goalMinutesInput, setGoalMinutesInput] = useState("600");
  const [restCountTarget, setRestCountTarget] = useState<0 | 1 | 2>(0);
  const [selectedRestWeekdays, setSelectedRestWeekdays] = useState<WeekdayKey[]>([]);
  const [saving, setSaving] = useState(false);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);
  const [subscription, setSubscription] = useState<SubscriptionStatusResponse | null>(null);
  const [aiQuota, setAiQuota] = useState<AiQuotaSummary | null>(null);
  const { startingCheckout, startCheckout } = useProCheckout(setErrorMessage);

  useEffect(() => {
    if (!open || !user) {
      return;
    }
    setNameInput(user.name);
    setGoalMinutesInput(String(user.weeklyGoalMinutes));
    const initialDays = sortCanonicalWeekdays(
      Array.isArray(user.restWeekdays) ? user.restWeekdays.slice(0, 2) : [],
    );
    setSelectedRestWeekdays(initialDays);
    setRestCountTarget(initialDays.length >= 2 ? 2 : initialDays.length === 1 ? 1 : 0);
    setErrorMessage(null);

    const controller = new AbortController();
    void getAiQuota(controller.signal)
      .then((res) => {
        if (!controller.signal.aborted) {
          setAiQuota(res);
        }
      })
      .catch(() => {
        // Silencia cota opcional caso não esteja disponível no contexto atual.
      });

    if (user.planType === "PRO") {
      void getSubscriptionStatus(controller.signal)
        .then((res) => {
          if (!controller.signal.aborted) {
            setSubscription(res);
          }
        })
        .catch(() => {
          // Usuário Pro local sem registro Stripe continua funcionando normalmente.
        });
    } else {
      setSubscription(null);
    }

    return () => controller.abort();
  }, [open, user]);

  if (!open || !user) {
    return null;
  }

  const parsedGoal = Number(goalMinutesInput);

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const trimmedName = nameInput.trim();
    if (!trimmedName) {
      setErrorMessage("Informe seu nome.");
      return;
    }
    if (!Number.isInteger(parsedGoal) || parsedGoal < 1 || parsedGoal > 10080) {
      setErrorMessage("A meta semanal deve ser um número inteiro entre 1 e 10080 minutos.");
      return;
    }
    if (restCountTarget > 0 && selectedRestWeekdays.length !== restCountTarget) {
      setErrorMessage(
        restCountTarget === 1
          ? "Escolha exatamente 1 dia de folga na semana."
          : "Escolha exatamente 2 dias de folga na semana.",
      );
      return;
    }

    const previousDays = sortCanonicalWeekdays(
      Array.isArray(user?.restWeekdays) ? user.restWeekdays : [],
    );
    const nextRestDays =
      restCountTarget === 0 ? [] : sortCanonicalWeekdays(selectedRestWeekdays);
    const restDaysChanged =
      nextRestDays.length !== previousDays.length ||
      nextRestDays.some((day, index) => day !== previousDays[index]);

    setSaving(true);
    setErrorMessage(null);
    try {
      const updated = await updateUserProfile({
        name: trimmedName,
        weeklyGoalMinutes: parsedGoal,
        ...(restDaysChanged ? { restWeekdays: nextRestDays } : {}),
      });
      updateUserProfileState?.(updated);
      onGoalUpdated?.(updated.weeklyGoalMinutes);
      showToast({
        title: "Configurações atualizadas",
        description: `Meta semanal definida para ${updated.weeklyGoalMinutes} min.`,
      });
      onClose();
    } catch (err) {
      setErrorMessage(
        extractApiErrorMessage(err, "Não foi possível atualizar seu perfil e meta."),
      );
    } finally {
      setSaving(false);
    }
  }

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/55 p-4 backdrop-blur-xs">
      <div
        role="dialog"
        aria-modal="true"
        aria-label="Minha conta e meta semanal"
        className="w-full max-w-lg space-y-5 rounded-xl border border-border bg-background p-6 shadow-xl"
      >
        <div className="flex items-start justify-between gap-3">
          <div className="space-y-1">
            <h2 className="flex items-center gap-2 text-lg font-semibold tracking-tight">
              <UserIcon className="size-5 text-primary" aria-hidden="true" />
              Minha conta e meta semanal
            </h2>
            <p className="text-xs text-muted-foreground">{user.email}</p>
          </div>
          <button
            type="button"
            aria-label="Fechar janela de conta"
            onClick={onClose}
            className="rounded-md p-1 text-muted-foreground hover:bg-accent hover:text-foreground"
          >
            <X className="size-4" aria-hidden="true" />
          </button>
        </div>

        <div className="rounded-lg border border-border bg-muted/30 p-3.5 space-y-2 text-xs">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <span className="inline-flex items-center gap-1.5 font-semibold text-foreground">
              <Crown
                className={cn(
                  "size-4",
                  user.planType === "PRO" ? "text-amber-500" : "text-muted-foreground",
                )}
                aria-hidden="true"
              />
              Plano {user.planType}
            </span>
            {user.planType === "FREE" ? (
              <div className="flex flex-wrap items-center gap-2">
                <Button
                  type="button"
                  size="sm"
                  variant="outline"
                  onClick={() => {
                    onClose();
                    navigate("/planos");
                  }}
                >
                  Comparar recursos Pro
                </Button>
                <Button
                  type="button"
                  size="sm"
                  disabled={startingCheckout}
                  onClick={() => void startCheckout()}
                >
                  {startingCheckout ? "Abrindo checkout..." : "Assinar Pro"}
                </Button>
              </div>
            ) : (
              <span className="rounded-full border border-emerald-500/30 bg-emerald-500/10 px-2.5 py-0.5 font-medium text-emerald-700 dark:text-emerald-400">
                {subscription ? `Assinatura: ${subscription.status}` : "Acesso Pro ativo"}
              </span>
            )}
          </div>

          {aiQuota && (
            <div className="flex flex-wrap items-center gap-x-4 gap-y-1 text-muted-foreground">
              <span className="inline-flex items-center gap-1">
                <Sparkles className="size-3.5 text-primary" aria-hidden="true" />
                Extrações IA: {aiQuota.editalExtraction.remaining}/{aiQuota.editalExtraction.limit}
              </span>
              <span>
                Análises IA: {aiQuota.analysis.remaining}/{aiQuota.analysis.limit}
              </span>
            </div>
          )}
        </div>

        {errorMessage && (
          <div
            role="alert"
            className="rounded-lg border border-destructive/40 bg-destructive/10 px-3 py-2 text-xs text-destructive"
          >
            {errorMessage}
          </div>
        )}

        <form onSubmit={(e) => void handleSubmit(e)} className="space-y-4">
          <div className="space-y-1.5">
            <label htmlFor="account-name-input" className="block text-sm font-medium">
              Nome
            </label>
            <input
              id="account-name-input"
              type="text"
              maxLength={120}
              required
              value={nameInput}
              onChange={(e) => setNameInput(e.target.value)}
              className="flex h-9 w-full rounded-md border border-input bg-background px-3 py-1 text-sm outline-none focus-visible:ring-[3px] focus-visible:ring-ring/50"
            />
          </div>

          <div className="space-y-2">
            <div className="flex items-center justify-between gap-2">
              <label htmlFor="account-goal-input" className="inline-flex items-center gap-1.5 text-sm font-medium">
                <Target className="size-4 text-primary" aria-hidden="true" />
                Meta semanal (minutos)
              </label>
              <span className="text-xs text-muted-foreground">
                {formatGoalHours(parsedGoal)}
              </span>
            </div>

            <input
              id="account-goal-input"
              type="number"
              min={1}
              max={10080}
              required
              value={goalMinutesInput}
              onChange={(e) => setGoalMinutesInput(e.target.value)}
              className="flex h-9 w-full rounded-md border border-input bg-background px-3 py-1 text-sm outline-none focus-visible:ring-[3px] focus-visible:ring-ring/50"
            />

            <div className="flex flex-wrap gap-1.5">
              {GOAL_PRESETS.map((preset) => (
                <button
                  key={preset.minutes}
                  type="button"
                  onClick={() => setGoalMinutesInput(String(preset.minutes))}
                  className={cn(
                    "rounded-md border px-2 py-1 text-xs font-medium transition-colors",
                    Number(goalMinutesInput) === preset.minutes
                      ? "border-primary bg-primary/10 text-primary"
                      : "border-border text-muted-foreground hover:bg-accent hover:text-foreground",
                  )}
                >
                  {preset.label}
                </button>
              ))}
            </div>
          </div>

          <div className="space-y-2.5">
            <div className="flex flex-wrap items-center justify-between gap-2">
              <span className="block text-sm font-medium">
                Dias de folga na semana (máx. 2)
              </span>
              {restCountTarget > 0 && (
                <span className="text-xs text-muted-foreground">
                  {selectedRestWeekdays.length}/{restCountTarget}{" "}
                  {restCountTarget === 1 ? "selecionado" : "selecionados"}
                </span>
              )}
            </div>

            <div
              role="group"
              aria-label="Quantidade de dias de folga na semana"
              className="grid grid-cols-3 gap-1.5"
            >
              {REST_COUNT_OPTIONS.map((option) => (
                <button
                  key={option.count}
                  type="button"
                  aria-pressed={restCountTarget === option.count}
                  onClick={() => {
                    setRestCountTarget(option.count);
                    setErrorMessage(null);
                    if (option.count === 0) {
                      setSelectedRestWeekdays([]);
                    } else if (option.count === 1) {
                      setSelectedRestWeekdays((prev) => prev.slice(0, 1));
                    }
                  }}
                  className={cn(
                    "rounded-md border px-2.5 py-1.5 text-xs font-medium transition-colors",
                    restCountTarget === option.count
                      ? "border-primary bg-primary/10 text-primary"
                      : "border-border text-muted-foreground hover:bg-accent hover:text-foreground",
                  )}
                >
                  {option.label}
                </button>
              ))}
            </div>

            {restCountTarget > 0 && (
              <div
                role="group"
                aria-label="Escolher dias de folga na semana"
                className="grid grid-cols-7 gap-1"
              >
                {WEEKDAY_CHIPS.map((day) => {
                  const isSelected = selectedRestWeekdays.includes(day.key);
                  const reachedLimit = selectedRestWeekdays.length >= restCountTarget;
                  return (
                    <button
                      key={day.key}
                      type="button"
                      aria-label={day.fullLabel}
                      aria-pressed={isSelected}
                      disabled={!isSelected && reachedLimit}
                      onClick={() => {
                        setErrorMessage(null);
                        setSelectedRestWeekdays((prev) => {
                          if (prev.includes(day.key)) {
                            return prev.filter((item) => item !== day.key);
                          }
                          if (prev.length >= restCountTarget) {
                            return prev;
                          }
                          return sortCanonicalWeekdays([...prev, day.key]);
                        });
                      }}
                      className={cn(
                        "rounded-md border py-1.5 text-center text-xs font-medium transition-colors disabled:cursor-not-allowed disabled:opacity-45",
                        isSelected
                          ? "border-primary bg-primary text-primary-foreground shadow-xs"
                          : "border-border bg-background text-foreground hover:bg-accent",
                      )}
                    >
                      {day.shortLabel}
                    </button>
                  );
                })}
              </div>
            )}

            <p className="text-[11px] text-muted-foreground">
              {restCountTarget === 0
                ? "Estudo diário sem folga fixa programada (livre nos planos Free e Pro)."
                : `Escolha ${restCountTarget} ${restCountTarget === 1 ? "dia" : "dias"} em que descansar não zera sua ofensiva (livre nos planos Free e Pro).`}
            </p>
          </div>

          <div className="flex flex-wrap justify-end gap-2 pt-2">
            <Button type="button" variant="ghost" disabled={saving} onClick={onClose}>
              Cancelar
            </Button>
            <Button type="submit" disabled={saving}>
              {saving ? "Salvando..." : "Salvar configurações"}
            </Button>
          </div>
        </form>
      </div>
    </div>
  );
}
