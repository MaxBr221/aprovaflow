import { useState, type FormEvent } from "react";
import { BookOpen } from "lucide-react";
import { Link, useLocation, useNavigate } from "react-router-dom";
import { UserFacingAuthError, useAuth } from "@/auth/AuthContext";
import { sanitizeReturnTo } from "@/auth/safeRedirect";
import { Button } from "@/components/ui/button";
import { extractApiErrorMessage } from "@/lib/api";

interface LocationRedirectState {
  from?: unknown;
}

function resolveErrorText(error: unknown, fallback: string): string {
  if (error instanceof UserFacingAuthError) {
    return error.message;
  }
  return extractApiErrorMessage(error, fallback);
}

function GoogleIcon() {
  return (
    <svg className="size-4" viewBox="0 0 24 24" aria-hidden="true">
      <path
        fill="currentColor"
        d="M21.35 11.1H12v2.98h5.35c-.23 1.24-.93 2.29-1.98 2.99v2.48h3.2c1.87-1.72 2.95-4.26 2.95-7.27 0-.5-.05-.99-.17-1.18Z"
      />
      <path
        fill="currentColor"
        d="M12 21c2.7 0 4.96-.9 6.62-2.45l-3.2-2.48c-.9.6-2.04.96-3.42.96-2.63 0-4.86-1.78-5.66-4.17H3.03v2.56A9.99 9.99 0 0 0 12 21Z"
      />
      <path
        fill="currentColor"
        d="M6.34 12.86A5.99 5.99 0 0 1 6 11c0-.65.12-1.28.34-1.86V6.58H3.03A9.99 9.99 0 0 0 2 11c0 1.61.39 3.14 1.03 4.42l3.31-2.56Z"
      />
      <path
        fill="currentColor"
        d="M12 4.97c1.47 0 2.79.5 3.83 1.5l2.87-2.87C16.95 1.98 14.7 1 12 1A9.99 9.99 0 0 0 3.03 6.58l3.31 2.56c.8-2.39 3.03-4.17 5.66-4.17Z"
      />
    </svg>
  );
}

interface GoogleSignInButtonProps {
  disabled: boolean;
  onStart: () => void;
  onSuccess: () => void;
  onError: (message: string) => void;
}

function GoogleSignInButton({
  disabled,
  onStart,
  onSuccess,
  onError,
}: GoogleSignInButtonProps) {
  const { signInWithGoogle } = useAuth();
  const [loading, setLoading] = useState(false);

  async function handleGoogleClick() {
    onStart();
    setLoading(true);
    try {
      await signInWithGoogle();
      onSuccess();
    } catch (err) {
      onError(resolveErrorText(err, "Não foi possível entrar com o Google."));
    } finally {
      setLoading(false);
    }
  }

  return (
    <Button
      type="button"
      variant="outline"
      className="w-full"
      disabled={disabled || loading}
      onClick={handleGoogleClick}
    >
      <GoogleIcon />
      {loading ? "Conectando ao Google..." : "Entrar com Google"}
    </Button>
  );
}

export function LoginPage() {
  const { login } = useAuth();
  const navigate = useNavigate();
  const location = useLocation();
  const state = location.state as LocationRedirectState | null;
  const destination = sanitizeReturnTo(state?.from);

  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [submitting, setSubmitting] = useState(false);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setErrorMessage(null);
    setSubmitting(true);
    try {
      await login(email.trim(), password);
      navigate(destination, { replace: true });
    } catch (err) {
      setErrorMessage(resolveErrorText(err, "Não foi possível realizar o login."));
    } finally {
      setSubmitting(false);
    }
  }

  return (
    <main className="flex min-h-screen items-center justify-center bg-background px-4 py-12 text-foreground">
      <div className="w-full max-w-md space-y-6 rounded-xl border border-border bg-background p-6 shadow-xs">
        <div className="space-y-2 text-center">
          <div className="flex items-center justify-center gap-2">
            <BookOpen className="size-7 text-primary" aria-hidden="true" />
            <span className="text-xl font-bold tracking-tight">AprovaFlow</span>
          </div>
          <h1 className="text-2xl font-semibold tracking-tight">Entrar no AprovaFlow</h1>
          <p className="text-sm text-muted-foreground">
            Acesse seu ciclo de estudos e suas revisões inteligentes.
          </p>
        </div>

        {errorMessage && (
          <div
            role="alert"
            className="rounded-md border border-destructive/40 bg-destructive/10 px-3 py-2 text-sm text-destructive"
          >
            {errorMessage}
          </div>
        )}

        <form onSubmit={handleSubmit} className="space-y-4">
          <div className="space-y-1.5">
            <label htmlFor="login-email" className="block text-sm font-medium">
              E-mail
            </label>
            <input
              id="login-email"
              type="email"
              autoComplete="email"
              required
              value={email}
              onChange={(e) => setEmail(e.target.value)}
              className="flex h-9 w-full rounded-md border border-input bg-background px-3 py-1 text-sm shadow-xs outline-none focus-visible:ring-[3px] focus-visible:ring-ring/50"
              placeholder="voce@exemplo.com"
            />
          </div>

          <div className="space-y-1.5">
            <div className="flex items-center justify-between gap-2">
              <label htmlFor="login-password" className="block text-sm font-medium">
                Senha
              </label>
              <Link
                to="/forgot-password"
                className="text-xs font-medium text-primary underline-offset-4 hover:underline"
              >
                Esqueci minha senha
              </Link>
            </div>
            <input
              id="login-password"
              type="password"
              autoComplete="current-password"
              required
              value={password}
              onChange={(e) => setPassword(e.target.value)}
              className="flex h-9 w-full rounded-md border border-input bg-background px-3 py-1 text-sm shadow-xs outline-none focus-visible:ring-[3px] focus-visible:ring-ring/50"
              placeholder="Sua senha"
            />
          </div>

          <Button type="submit" className="w-full" disabled={submitting}>
            {submitting ? "Entrando..." : "Entrar"}
          </Button>
        </form>

        <div className="relative py-1 text-center text-xs text-muted-foreground">
          <span className="bg-background px-2">ou continue com</span>
        </div>

        <GoogleSignInButton
          disabled={submitting}
          onStart={() => setErrorMessage(null)}
          onSuccess={() => navigate(destination, { replace: true })}
          onError={(msg) => setErrorMessage(msg)}
        />

        <p className="text-center text-sm text-muted-foreground">
          Ainda não tem conta?{" "}
          <Link
            to="/register"
            state={{ from: destination }}
            className="font-medium text-primary underline-offset-4 hover:underline"
          >
            Criar conta
          </Link>
        </p>

        <div className="flex flex-wrap items-center justify-center gap-3 border-t border-border pt-3 text-xs text-muted-foreground">
          <Link to="/ajuda" className="hover:text-foreground hover:underline">
            Ajuda e suporte
          </Link>
          <span aria-hidden="true">•</span>
          <Link to="/termos" className="hover:text-foreground hover:underline">
            Termos
          </Link>
          <span aria-hidden="true">•</span>
          <Link to="/privacidade" className="hover:text-foreground hover:underline">
            Privacidade
          </Link>
        </div>
      </div>
    </main>
  );
}

export function RegisterPage() {
  const { register } = useAuth();
  const navigate = useNavigate();
  const location = useLocation();
  const state = location.state as LocationRedirectState | null;
  const destination = sanitizeReturnTo(state?.from);

  const [name, setName] = useState("");
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [submitting, setSubmitting] = useState(false);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setErrorMessage(null);
    setSubmitting(true);
    try {
      await register(name.trim(), email.trim(), password);
      navigate(destination, { replace: true });
    } catch (err) {
      setErrorMessage(resolveErrorText(err, "Não foi possível concluir o cadastro."));
    } finally {
      setSubmitting(false);
    }
  }

  return (
    <main className="flex min-h-screen items-center justify-center bg-background px-4 py-12 text-foreground">
      <div className="w-full max-w-md space-y-6 rounded-xl border border-border bg-background p-6 shadow-xs">
        <div className="space-y-2 text-center">
          <div className="flex items-center justify-center gap-2">
            <BookOpen className="size-7 text-primary" aria-hidden="true" />
            <span className="text-xl font-bold tracking-tight">AprovaFlow</span>
          </div>
          <h1 className="text-2xl font-semibold tracking-tight">Criar conta</h1>
          <p className="text-sm text-muted-foreground">
            Comece gratuitamente a organizar seus editais e revisões.
          </p>
        </div>

        {errorMessage && (
          <div
            role="alert"
            className="rounded-md border border-destructive/40 bg-destructive/10 px-3 py-2 text-sm text-destructive"
          >
            {errorMessage}
          </div>
        )}

        <form onSubmit={handleSubmit} className="space-y-4">
          <div className="space-y-1.5">
            <label htmlFor="register-name" className="block text-sm font-medium">
              Nome
            </label>
            <input
              id="register-name"
              type="text"
              autoComplete="name"
              required
              maxLength={120}
              value={name}
              onChange={(e) => setName(e.target.value)}
              className="flex h-9 w-full rounded-md border border-input bg-background px-3 py-1 text-sm shadow-xs outline-none focus-visible:ring-[3px] focus-visible:ring-ring/50"
              placeholder="Seu nome"
            />
          </div>

          <div className="space-y-1.5">
            <label htmlFor="register-email" className="block text-sm font-medium">
              E-mail
            </label>
            <input
              id="register-email"
              type="email"
              autoComplete="email"
              required
              value={email}
              onChange={(e) => setEmail(e.target.value)}
              className="flex h-9 w-full rounded-md border border-input bg-background px-3 py-1 text-sm shadow-xs outline-none focus-visible:ring-[3px] focus-visible:ring-ring/50"
              placeholder="voce@exemplo.com"
            />
          </div>

          <div className="space-y-1.5">
            <label htmlFor="register-password" className="block text-sm font-medium">
              Senha
            </label>
            <input
              id="register-password"
              type="password"
              autoComplete="new-password"
              required
              minLength={8}
              maxLength={72}
              value={password}
              onChange={(e) => setPassword(e.target.value)}
              className="flex h-9 w-full rounded-md border border-input bg-background px-3 py-1 text-sm shadow-xs outline-none focus-visible:ring-[3px] focus-visible:ring-ring/50"
              placeholder="Mínimo de 8 caracteres"
            />
          </div>

          <Button type="submit" className="w-full" disabled={submitting}>
            {submitting ? "Criando conta..." : "Criar conta"}
          </Button>
        </form>

        <div className="relative py-1 text-center text-xs text-muted-foreground">
          <span className="bg-background px-2">ou cadastre-se com</span>
        </div>

        <GoogleSignInButton
          disabled={submitting}
          onStart={() => setErrorMessage(null)}
          onSuccess={() => navigate(destination, { replace: true })}
          onError={(msg) => setErrorMessage(msg)}
        />

        <p className="text-center text-sm text-muted-foreground">
          Já possui conta?{" "}
          <Link
            to="/login"
            state={{ from: destination }}
            className="font-medium text-primary underline-offset-4 hover:underline"
          >
            Entrar
          </Link>
        </p>

        <div className="flex flex-wrap items-center justify-center gap-3 border-t border-border pt-3 text-xs text-muted-foreground">
          <Link to="/ajuda" className="hover:text-foreground hover:underline">
            Ajuda e suporte
          </Link>
          <span aria-hidden="true">•</span>
          <Link to="/termos" className="hover:text-foreground hover:underline">
            Termos
          </Link>
          <span aria-hidden="true">•</span>
          <Link to="/privacidade" className="hover:text-foreground hover:underline">
            Privacidade
          </Link>
        </div>
      </div>
    </main>
  );
}
