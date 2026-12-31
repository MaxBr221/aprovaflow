import { BookOpen, CheckCircle2, MailCheck } from "lucide-react";
import { useEffect, useState, type FormEvent } from "react";
import { Link, useSearchParams } from "react-router-dom";
import {
  forgotPassword,
  resendVerification,
  resetPassword,
  verifyEmailWithToken,
} from "@/auth/authApi";
import { useAuth } from "@/auth/AuthContext";
import { Button } from "@/components/ui/button";
import { extractApiErrorMessage } from "@/lib/api";

function RecoveryShell({
  title,
  subtitle,
  children,
}: {
  title: string;
  subtitle: string;
  children: React.ReactNode;
}) {
  return (
    <main className="flex min-h-screen items-center justify-center bg-background px-4 py-12 text-foreground">
      <div className="w-full max-w-md space-y-6 rounded-xl border border-border bg-background p-6 shadow-xs">
        <div className="space-y-2 text-center">
          <div className="flex items-center justify-center gap-2">
            <BookOpen className="size-7 text-primary" aria-hidden="true" />
            <span className="text-xl font-bold tracking-tight">AprovaFlow</span>
          </div>
          <h1 className="text-2xl font-semibold tracking-tight">{title}</h1>
          <p className="text-sm text-muted-foreground">{subtitle}</p>
        </div>
        {children}
      </div>
    </main>
  );
}

export function ForgotPasswordPage() {
  const [email, setEmail] = useState("");
  const [isSubmitting, setIsSubmitting] = useState(false);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);
  const [successMessage, setSuccessMessage] = useState<string | null>(null);

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setErrorMessage(null);
    setSuccessMessage(null);
    setIsSubmitting(true);

    try {
      const response = await forgotPassword({ email });
      setSuccessMessage(response.message);
    } catch (error) {
      setErrorMessage(
        extractApiErrorMessage(error, "Não foi possível enviar as instruções agora."),
      );
    } finally {
      setIsSubmitting(false);
    }
  }

  return (
    <RecoveryShell
      title="Recuperar senha"
      subtitle="Informe seu e-mail cadastrado para receber o link de redefinição."
    >
      {errorMessage && (
        <div
          role="alert"
          className="rounded-lg border border-destructive/40 bg-destructive/10 px-3 py-2 text-sm text-destructive"
        >
          {errorMessage}
        </div>
      )}

      {successMessage ? (
        <div className="space-y-4">
          <div
            role="status"
            className="rounded-lg border border-emerald-500/40 bg-emerald-500/10 px-3 py-3 text-sm text-foreground"
          >
            {successMessage}
          </div>
          <Link
            to="/login"
            className="inline-flex h-9 w-full items-center justify-center rounded-md bg-primary px-4 py-2 text-sm font-medium text-primary-foreground shadow-xs hover:bg-primary/90"
          >
            Voltar para o login
          </Link>
        </div>
      ) : (
        <form className="space-y-4" onSubmit={handleSubmit}>
          <div className="space-y-1.5">
            <label htmlFor="forgot-email" className="block text-sm font-medium">
              E-mail
            </label>
            <input
              id="forgot-email"
              type="email"
              autoComplete="email"
              required
              value={email}
              onChange={(event) => setEmail(event.target.value)}
              placeholder="voce@exemplo.com"
              className="flex h-9 w-full rounded-md border border-input bg-background px-3 py-1 text-sm shadow-xs outline-none focus-visible:ring-[3px] focus-visible:ring-ring/50"
            />
          </div>

          <Button type="submit" className="w-full" disabled={isSubmitting}>
            {isSubmitting ? "Enviando..." : "Enviar instruções"}
          </Button>
        </form>
      )}

      <p className="text-center text-sm text-muted-foreground">
        Lembrou da senha?{" "}
        <Link to="/login" className="font-medium text-primary underline-offset-4 hover:underline">
          Entrar
        </Link>
      </p>
    </RecoveryShell>
  );
}

export function ResetPasswordPage() {
  const [searchParams] = useSearchParams();
  const token = (searchParams.get("token") ?? "").trim();

  const [newPassword, setNewPassword] = useState("");
  const [confirmPassword, setConfirmPassword] = useState("");
  const [isSubmitting, setIsSubmitting] = useState(false);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);
  const [successMessage, setSuccessMessage] = useState<string | null>(null);

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setErrorMessage(null);

    if (newPassword.length < 8) {
      setErrorMessage("A senha deve ter pelo menos 8 caracteres.");
      return;
    }
    if (newPassword !== confirmPassword) {
      setErrorMessage("As senhas não conferem.");
      return;
    }

    setIsSubmitting(true);
    try {
      const response = await resetPassword({ token, newPassword });
      setSuccessMessage(response.message);
    } catch (error) {
      setErrorMessage(
        extractApiErrorMessage(error, "Não foi possível redefinir a senha."),
      );
    } finally {
      setIsSubmitting(false);
    }
  }

  return (
    <RecoveryShell
      title="Redefinir senha"
      subtitle="Escolha uma nova senha com pelo menos 8 caracteres."
    >
      {!token ? (
        <div className="space-y-4">
          <div
            role="alert"
            className="rounded-lg border border-destructive/40 bg-destructive/10 px-3 py-3 text-sm text-destructive"
          >
            Link de redefinição inválido ou incompleto. Solicite um novo link.
          </div>
          <Link
            to="/forgot-password"
            className="inline-flex h-9 w-full items-center justify-center rounded-md bg-primary px-4 py-2 text-sm font-medium text-primary-foreground shadow-xs hover:bg-primary/90"
          >
            Solicitar novo link
          </Link>
        </div>
      ) : successMessage ? (
        <div className="space-y-4">
          <div
            role="status"
            className="flex items-start gap-2 rounded-lg border border-emerald-500/40 bg-emerald-500/10 px-3 py-3 text-sm text-foreground"
          >
            <CheckCircle2 className="mt-0.5 size-4 shrink-0 text-emerald-600" aria-hidden="true" />
            <span>{successMessage}</span>
          </div>
          <Link
            to="/login"
            className="inline-flex h-9 w-full items-center justify-center rounded-md bg-primary px-4 py-2 text-sm font-medium text-primary-foreground shadow-xs hover:bg-primary/90"
          >
            Entrar com nova senha
          </Link>
        </div>
      ) : (
        <form className="space-y-4" onSubmit={handleSubmit}>
          {errorMessage && (
            <div
              role="alert"
              className="rounded-lg border border-destructive/40 bg-destructive/10 px-3 py-2 text-sm text-destructive"
            >
              {errorMessage}
            </div>
          )}

          <div className="space-y-1.5">
            <label htmlFor="reset-new-password" className="block text-sm font-medium">
              Nova senha
            </label>
            <input
              id="reset-new-password"
              type="password"
              autoComplete="new-password"
              required
              minLength={8}
              value={newPassword}
              onChange={(event) => setNewPassword(event.target.value)}
              placeholder="Mínimo 8 caracteres"
              className="flex h-9 w-full rounded-md border border-input bg-background px-3 py-1 text-sm shadow-xs outline-none focus-visible:ring-[3px] focus-visible:ring-ring/50"
            />
          </div>

          <div className="space-y-1.5">
            <label htmlFor="reset-confirm-password" className="block text-sm font-medium">
              Confirmar nova senha
            </label>
            <input
              id="reset-confirm-password"
              type="password"
              autoComplete="new-password"
              required
              minLength={8}
              value={confirmPassword}
              onChange={(event) => setConfirmPassword(event.target.value)}
              placeholder="Repita a nova senha"
              className="flex h-9 w-full rounded-md border border-input bg-background px-3 py-1 text-sm shadow-xs outline-none focus-visible:ring-[3px] focus-visible:ring-ring/50"
            />
          </div>

          <Button type="submit" className="w-full" disabled={isSubmitting}>
            {isSubmitting ? "Salvando..." : "Salvar nova senha"}
          </Button>
        </form>
      )}
    </RecoveryShell>
  );
}

export function VerifyEmailPage() {
  const [searchParams] = useSearchParams();
  const token = (searchParams.get("token") ?? "").trim();
  const { status, markEmailVerified } = useAuth();

  const [verifyState, setVerifyState] = useState<"idle" | "loading" | "success" | "error">(
    token ? "loading" : "idle",
  );
  const [verifyMessage, setVerifyMessage] = useState<string | null>(null);
  const [resendEmail, setResendEmail] = useState("");
  const [resendStatus, setResendStatus] = useState<string | null>(null);
  const [resendError, setResendError] = useState<string | null>(null);
  const [isResending, setIsResending] = useState(false);

  useEffect(() => {
    if (!token) {
      setVerifyState("idle");
      return;
    }

    let active = true;
    setVerifyState("loading");
    setVerifyMessage(null);

    verifyEmailWithToken(token)
      .then((response) => {
        if (!active) {
          return;
        }
        setVerifyState("success");
        setVerifyMessage(response.message);
        markEmailVerified();
      })
      .catch((error) => {
        if (!active) {
          return;
        }
        setVerifyState("error");
        setVerifyMessage(
          extractApiErrorMessage(error, "Link de verificação inválido ou expirado."),
        );
      });

    return () => {
      active = false;
    };
  }, [token, markEmailVerified]);

  async function handleResend(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setResendError(null);
    setResendStatus(null);
    setIsResending(true);

    try {
      const response = await resendVerification(
        status === "authenticated" ? undefined : resendEmail,
      );
      setResendStatus(response.message);
    } catch (error) {
      setResendError(
        extractApiErrorMessage(error, "Não foi possível reenviar o link agora."),
      );
    } finally {
      setIsResending(false);
    }
  }

  return (
    <RecoveryShell
      title="Verificação de e-mail"
      subtitle="Confirmação do endereço de e-mail vinculado ao seu cadastro."
    >
      {verifyState === "loading" && (
        <div
          role="status"
          className="rounded-lg border border-border bg-muted/40 px-3 py-3 text-center text-sm text-muted-foreground"
        >
          Validando seu link de verificação...
        </div>
      )}

      {verifyState === "success" && (
        <div className="space-y-4">
          <div
            role="status"
            className="flex items-start gap-2 rounded-lg border border-emerald-500/40 bg-emerald-500/10 px-3 py-3 text-sm text-foreground"
          >
            <MailCheck className="mt-0.5 size-4 shrink-0 text-emerald-600" aria-hidden="true" />
            <span>{verifyMessage ?? "E-mail verificado com sucesso."}</span>
          </div>
          <Link
            to={status === "authenticated" ? "/" : "/login"}
            className="inline-flex h-9 w-full items-center justify-center rounded-md bg-primary px-4 py-2 text-sm font-medium text-primary-foreground shadow-xs hover:bg-primary/90"
          >
            {status === "authenticated" ? "Ir para Hoje" : "Ir para login"}
          </Link>
        </div>
      )}

      {verifyState !== "success" && verifyState !== "loading" && (
        <div className="space-y-4">
          {verifyState === "error" && verifyMessage && (
            <div
              role="alert"
              className="rounded-lg border border-destructive/40 bg-destructive/10 px-3 py-2 text-sm text-destructive"
            >
              {verifyMessage}
            </div>
          )}

          {resendError && (
            <div
              role="alert"
              className="rounded-lg border border-destructive/40 bg-destructive/10 px-3 py-2 text-sm text-destructive"
            >
              {resendError}
            </div>
          )}

          {resendStatus && (
            <div
              role="status"
              className="rounded-lg border border-emerald-500/40 bg-emerald-500/10 px-3 py-2 text-sm text-foreground"
            >
              {resendStatus}
            </div>
          )}

          <form className="space-y-3" onSubmit={handleResend}>
            {status !== "authenticated" && (
              <div className="space-y-1.5">
                <label htmlFor="verify-resend-email" className="block text-sm font-medium">
                  E-mail cadastrado
                </label>
                <input
                  id="verify-resend-email"
                  type="email"
                  autoComplete="email"
                  required
                  value={resendEmail}
                  onChange={(event) => setResendEmail(event.target.value)}
                  placeholder="voce@exemplo.com"
                  className="flex h-9 w-full rounded-md border border-input bg-background px-3 py-1 text-sm shadow-xs outline-none focus-visible:ring-[3px] focus-visible:ring-ring/50"
                />
              </div>
            )}
            <Button type="submit" variant="outline" className="w-full" disabled={isResending}>
              {isResending ? "Reenviando..." : "Reenviar verificação"}
            </Button>
          </form>

          <p className="text-center text-sm text-muted-foreground">
            <Link
              to={status === "authenticated" ? "/" : "/login"}
              className="font-medium text-primary underline-offset-4 hover:underline"
            >
              {status === "authenticated" ? "Voltar para Hoje" : "Voltar para o login"}
            </Link>
          </p>
        </div>
      )}
    </RecoveryShell>
  );
}
