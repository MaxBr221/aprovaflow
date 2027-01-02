import { Navigate, Route, Routes } from "react-router-dom";
import { useAuth } from "@/auth/AuthContext";
import { GuestRoute, ProtectedRoute, SessionLoadingScreen } from "@/auth/RouteGuards";
import { AppShell } from "@/components/layout/AppShell";
import { LoginPage, RegisterPage } from "@/pages/AuthPages";
import {
  ForgotPasswordPage,
  ResetPasswordPage,
  VerifyEmailPage,
} from "@/pages/AccountRecoveryPages";
import { FocusTimerPage } from "@/pages/FocusTimerPage";
import { LandingPage } from "@/pages/LandingPage";
import { PrivacyPolicyPage, TermsOfUsePage } from "@/pages/LegalPages";
import { PlansPage } from "@/pages/PlansPage";
import { SmartReviewsPage } from "@/pages/SmartReviewsPage";
import { StudyPlansPage } from "@/pages/StudyPlansPage";
import { SupportHelpContent, SupportHelpPublicPage } from "@/pages/SupportHelpPage";
import { TodayPage } from "@/pages/TodayPage";
import { AdminPage } from "@/pages/AdminPage";
import { AnalyticsPage } from "@/pages/AnalyticsPage";
import { ToastProvider } from "@/components/ui/ToastContext";
import { FocusTimerProvider } from "@/study/FocusTimerContext";
import { ThemeProvider } from "@/theme/ThemeContext";

function HomeOrLandingRoute() {
  const { status } = useAuth();
  if (status === "loading") {
    return <SessionLoadingScreen />;
  }
  if (status === "authenticated") {
    return (
      <AppShell>
        <TodayPage />
      </AppShell>
    );
  }
  return <LandingPage />;
}

function SupportHelpRoute() {
  const { status } = useAuth();
  if (status === "loading") {
    return <SessionLoadingScreen />;
  }
  if (status === "authenticated") {
    return (
      <AppShell>
        <SupportHelpContent />
      </AppShell>
    );
  }
  return <SupportHelpPublicPage />;
}

function AdminRoute() {
  const { user } = useAuth();
  if (!user?.isAdmin) {
    return <Navigate to="/" replace />;
  }
  return <AdminPage />;
}

export default function App() {
  return (
    <ThemeProvider>
      <ToastProvider>
        <FocusTimerProvider>
          <Routes>
            <Route path="/" element={<HomeOrLandingRoute />} />
            <Route path="/verify-email" element={<VerifyEmailPage />} />
            <Route path="/termos" element={<TermsOfUsePage />} />
            <Route path="/privacidade" element={<PrivacyPolicyPage />} />
            <Route path="/ajuda" element={<SupportHelpRoute />} />

            <Route element={<GuestRoute />}>
              <Route path="/login" element={<LoginPage />} />
              <Route path="/register" element={<RegisterPage />} />
              <Route path="/forgot-password" element={<ForgotPasswordPage />} />
              <Route path="/reset-password" element={<ResetPasswordPage />} />
            </Route>

            <Route element={<ProtectedRoute />}>
              <Route element={<AppShell />}>
                <Route path="/editais" element={<StudyPlansPage />} />
                <Route path="/foco" element={<FocusTimerPage />} />
                <Route path="/revisoes" element={<SmartReviewsPage />} />
                <Route path="/desempenho" element={<AnalyticsPage />} />
                <Route path="/planos" element={<PlansPage />} />
                <Route path="/admin" element={<AdminRoute />} />
              </Route>
            </Route>

            <Route path="*" element={<Navigate to="/" replace />} />
          </Routes>
        </FocusTimerProvider>
      </ToastProvider>
    </ThemeProvider>
  );
}
