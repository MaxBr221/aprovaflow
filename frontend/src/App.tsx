import { Navigate, Route, Routes } from "react-router-dom";
import { GuestRoute, ProtectedRoute } from "@/auth/RouteGuards";
import { AppShell } from "@/components/layout/AppShell";
import { LoginPage, RegisterPage } from "@/pages/AuthPages";
import {
  ForgotPasswordPage,
  ResetPasswordPage,
  VerifyEmailPage,
} from "@/pages/AccountRecoveryPages";
import { FocusTimerPage } from "@/pages/FocusTimerPage";
import { PlansPage } from "@/pages/PlansPage";
import { SmartReviewsPage } from "@/pages/SmartReviewsPage";
import { StudyPlansPage } from "@/pages/StudyPlansPage";
import { TodayPage } from "@/pages/TodayPage";
import { AnalyticsPage } from "@/pages/AnalyticsPage";
import { ToastProvider } from "@/components/ui/ToastContext";
import { FocusTimerProvider } from "@/study/FocusTimerContext";
import { ThemeProvider } from "@/theme/ThemeContext";

export default function App() {
  return (
    <ThemeProvider>
      <ToastProvider>
        <FocusTimerProvider>
          <Routes>
            <Route path="/verify-email" element={<VerifyEmailPage />} />
            <Route element={<GuestRoute />}>
              <Route path="/login" element={<LoginPage />} />
              <Route path="/register" element={<RegisterPage />} />
              <Route path="/forgot-password" element={<ForgotPasswordPage />} />
              <Route path="/reset-password" element={<ResetPasswordPage />} />
            </Route>

            <Route element={<ProtectedRoute />}>
              <Route element={<AppShell />}>
                <Route path="/" element={<TodayPage />} />
                <Route path="/editais" element={<StudyPlansPage />} />
                <Route path="/foco" element={<FocusTimerPage />} />
                <Route path="/revisoes" element={<SmartReviewsPage />} />
                <Route path="/desempenho" element={<AnalyticsPage />} />
                <Route path="/planos" element={<PlansPage />} />
              </Route>
            </Route>

            <Route path="*" element={<Navigate to="/" replace />} />
          </Routes>
        </FocusTimerProvider>
      </ToastProvider>
    </ThemeProvider>
  );
}
