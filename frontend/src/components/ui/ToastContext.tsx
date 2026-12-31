import { CheckCircle2, Info, X, XCircle } from "lucide-react";
import {
  createContext,
  useCallback,
  useContext,
  useMemo,
  useRef,
  useState,
  type ReactNode,
} from "react";
import { cn } from "@/lib/utils";

export type ToastVariant = "success" | "info" | "error";

export interface ToastInput {
  title: string;
  description?: string;
  variant?: ToastVariant;
}

interface ToastItem extends Required<Pick<ToastInput, "title" | "variant">> {
  id: number;
  description?: string;
}

interface ToastContextValue {
  showToast: (input: ToastInput) => void;
  dismissToast: (id: number) => void;
}

const ToastContext = createContext<ToastContextValue | null>(null);

const TOAST_VARIANT_CLASS: Record<ToastVariant, string> = {
  success:
    "border-emerald-500/40 bg-background text-foreground shadow-lg",
  info: "border-border bg-background text-foreground shadow-lg",
  error:
    "border-destructive/40 bg-background text-destructive shadow-lg",
};

export function ToastProvider({ children }: { children: ReactNode }) {
  const [toasts, setToasts] = useState<ToastItem[]>([]);
  const nextIdRef = useRef(1);

  const dismissToast = useCallback((id: number) => {
    setToasts((prev) => prev.filter((item) => item.id !== id));
  }, []);

  const showToast = useCallback(
    (input: ToastInput) => {
      const id = nextIdRef.current++;
      const variant: ToastVariant = input.variant ?? "success";
      setToasts((prev) => [
        ...prev.slice(-2),
        { id, title: input.title, description: input.description, variant },
      ]);
      window.setTimeout(() => {
        dismissToast(id);
      }, 4000);
    },
    [dismissToast],
  );

  const value = useMemo<ToastContextValue>(
    () => ({ showToast, dismissToast }),
    [dismissToast, showToast],
  );

  return (
    <ToastContext.Provider value={value}>
      {children}
      <div
        aria-live="polite"
        className="pointer-events-none fixed right-4 bottom-18 z-50 flex w-full max-w-sm flex-col gap-2 md:bottom-5"
      >
        {toasts.map((toast) => (
          <div
            key={toast.id}
            data-testid="app-toast"
            className={cn(
              "pointer-events-auto flex items-start justify-between gap-3 rounded-xl border px-4 py-3 text-sm",
              TOAST_VARIANT_CLASS[toast.variant],
            )}
          >
            <div className="flex items-start gap-2.5">
              {toast.variant === "success" ? (
                <CheckCircle2 className="mt-0.5 size-4 shrink-0 text-emerald-500" aria-hidden="true" />
              ) : toast.variant === "error" ? (
                <XCircle className="mt-0.5 size-4 shrink-0 text-destructive" aria-hidden="true" />
              ) : (
                <Info className="mt-0.5 size-4 shrink-0 text-primary" aria-hidden="true" />
              )}
              <div className="space-y-0.5">
                <p className="font-medium leading-snug">{toast.title}</p>
                {toast.description && (
                  <p className="text-xs text-muted-foreground">{toast.description}</p>
                )}
              </div>
            </div>
            <button
              type="button"
              aria-label="Fechar notificação"
              onClick={() => dismissToast(toast.id)}
              className="rounded p-0.5 text-muted-foreground hover:bg-accent hover:text-foreground"
            >
              <X className="size-3.5" aria-hidden="true" />
            </button>
          </div>
        ))}
      </div>
    </ToastContext.Provider>
  );
}

const NOOP_TOAST: ToastContextValue = {
  showToast: () => {},
  dismissToast: () => {},
};

export function useOptionalToast(): ToastContextValue {
  return useContext(ToastContext) ?? NOOP_TOAST;
}
