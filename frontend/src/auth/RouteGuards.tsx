import { Navigate, Outlet, useLocation } from "react-router-dom";
import { useAuth } from "./AuthContext";
import { sanitizeReturnTo } from "./safeRedirect";

export function SessionLoadingScreen() {
  return (
    <div
      role="status"
      aria-live="polite"
      aria-label="Verificando sua sessão..."
      className="flex min-h-screen flex-col items-center justify-center gap-3 bg-background px-6 text-sm text-muted-foreground"
    >
      <div className="h-8 w-8 animate-pulse rounded-full bg-primary/20" aria-hidden="true" />
      <span>Verificando sua sessão...</span>
    </div>
  );
}

interface LocationRedirectState {
  from?: unknown;
}

export function ProtectedRoute() {
  const { status } = useAuth();
  const location = useLocation();

  if (status === "loading") {
    return <SessionLoadingScreen />;
  }

  if (status !== "authenticated") {
    const requestedPath = `${location.pathname}${location.search}`;
    return <Navigate to="/login" replace state={{ from: requestedPath }} />;
  }

  return <Outlet />;
}

export function GuestRoute() {
  const { status } = useAuth();
  const location = useLocation();

  if (status === "loading") {
    return <SessionLoadingScreen />;
  }

  if (status === "authenticated") {
    const state = location.state as LocationRedirectState | null;
    const destination = sanitizeReturnTo(state?.from);
    return <Navigate to={destination} replace />;
  }

  return <Outlet />;
}
