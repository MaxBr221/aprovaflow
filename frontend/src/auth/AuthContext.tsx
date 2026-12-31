import {
  createContext,
  useCallback,
  useContext,
  useEffect,
  useMemo,
  useRef,
  useState,
  type ReactNode,
} from "react";
import { requestGoogleIdToken } from "./googleIdentity";
import { isLoginResponse, isUserProfile, type UserProfile } from "./types";
import {
  apiClient,
  clearStoredAccessToken,
  getStoredAccessToken,
  onUnauthorized,
  setStoredAccessToken,
} from "@/lib/api";
import { getGoogleClientId } from "@/lib/env";

export type AuthStatus = "loading" | "authenticated" | "unauthenticated";

export class UserFacingAuthError extends Error {
  constructor(message: string) {
    super(message);
    this.name = "UserFacingAuthError";
  }
}

export interface AuthContextValue {
  status: AuthStatus;
  user: UserProfile | null;
  login: (email: string, password: string) => Promise<void>;
  register: (name: string, email: string, password: string) => Promise<void>;
  signInWithGoogle: () => Promise<void>;
  updateStudyStreak: (currentStreakDays: number, lastStudyDate: string | null) => void;
  updateUserProfileState?: (profile: UserProfile) => void;
  markEmailVerified: () => void;
  logout: () => void;
}

const AuthContext = createContext<AuthContextValue | null>(null);

export interface AuthProviderProps {
  children: ReactNode;
  googleClientId?: string | null;
  googleTokenProvider?: (clientId: string) => Promise<string>;
}

export function AuthProvider({
  children,
  googleClientId,
  googleTokenProvider,
}: AuthProviderProps) {
  const initialToken = getStoredAccessToken();
  const [status, setStatus] = useState<AuthStatus>(
    initialToken ? "loading" : "unauthenticated",
  );
  const [user, setUser] = useState<UserProfile | null>(null);
  const sessionVersionRef = useRef(0);
  const emailVerifiedOverrideRef = useRef(false);

  const resolvedGoogleClientId =
    googleClientId !== undefined ? googleClientId : getGoogleClientId();
  const tokenProvider = googleTokenProvider ?? requestGoogleIdToken;

  const resetSession = useCallback(() => {
    sessionVersionRef.current += 1;
    emailVerifiedOverrideRef.current = false;
    clearStoredAccessToken();
    setUser(null);
    setStatus("unauthenticated");
  }, []);

  useEffect(() => {
    return onUnauthorized(() => {
      sessionVersionRef.current += 1;
      emailVerifiedOverrideRef.current = false;
      setUser(null);
      setStatus("unauthenticated");
    });
  }, []);

  useEffect(() => {
    const storedToken = getStoredAccessToken();
    if (!storedToken) {
      setUser(null);
      setStatus("unauthenticated");
      return;
    }

    const expectedVersion = sessionVersionRef.current;
    const abortController = new AbortController();

    setStatus("loading");
    apiClient
      .get<unknown>("/api/v1/auth/me", { signal: abortController.signal })
      .then((response) => {
        if (abortController.signal.aborted || sessionVersionRef.current !== expectedVersion) {
          return;
        }
        if (!isUserProfile(response.data)) {
          resetSession();
          return;
        }
        const profile = emailVerifiedOverrideRef.current
          ? { ...response.data, emailVerified: true }
          : response.data;
        setUser(profile);
        setStatus("authenticated");
      })
      .catch(() => {
        if (abortController.signal.aborted || sessionVersionRef.current !== expectedVersion) {
          return;
        }
        resetSession();
      });

    return () => {
      abortController.abort();
    };
  }, [resetSession]);

  const applyLoginPayload = useCallback(
    (payload: unknown) => {
      if (!isLoginResponse(payload)) {
        resetSession();
        throw new UserFacingAuthError("Resposta de autenticação inválida do servidor.");
      }
      sessionVersionRef.current += 1;
      emailVerifiedOverrideRef.current = false;
      setStoredAccessToken(payload.accessToken);
      setUser(payload.user);
      setStatus("authenticated");
    },
    [resetSession],
  );

  const login = useCallback(
    async (email: string, password: string) => {
      const response = await apiClient.post<unknown>("/api/v1/auth/login", {
        email,
        password,
      });
      applyLoginPayload(response.data);
    },
    [applyLoginPayload],
  );

  const register = useCallback(
    async (name: string, email: string, password: string) => {
      await apiClient.post("/api/v1/auth/register", {
        name,
        email,
        password,
      });
      await login(email, password);
    },
    [login],
  );

  const signInWithGoogle = useCallback(async () => {
    const trimmedClientId = resolvedGoogleClientId?.trim();
    if (!trimmedClientId) {
      throw new UserFacingAuthError(
        "Login com Google não configurado neste ambiente (defina VITE_GOOGLE_CLIENT_ID).",
      );
    }

    let idToken: string;
    try {
      idToken = await tokenProvider(trimmedClientId);
    } catch (err) {
      throw new UserFacingAuthError(
        err instanceof Error && err.message.trim().length > 0
          ? err.message
          : "Não foi possível obter a credencial do Google.",
      );
    }

    const response = await apiClient.post<unknown>("/api/v1/auth/google", { idToken });
    applyLoginPayload(response.data);
  }, [applyLoginPayload, resolvedGoogleClientId, tokenProvider]);

  const updateStudyStreak = useCallback(
    (currentStreakDays: number, lastStudyDate: string | null) => {
      setUser((previous) =>
        previous
          ? {
              ...previous,
              currentStreakDays,
              lastStudyDate,
            }
          : null,
      );
    },
    [],
  );

  const markEmailVerified = useCallback(() => {
    emailVerifiedOverrideRef.current = true;
    setUser((previous) =>
      previous
        ? {
            ...previous,
            emailVerified: true,
          }
        : null,
    );
  }, []);

  const updateUserProfileState = useCallback((profile: UserProfile) => {
    setUser(profile);
  }, []);

  const value = useMemo<AuthContextValue>(
    () => ({
      status,
      user,
      login,
      register,
      signInWithGoogle,
      updateStudyStreak,
      updateUserProfileState,
      markEmailVerified,
      logout: resetSession,
    }),
    [
      login,
      markEmailVerified,
      register,
      resetSession,
      signInWithGoogle,
      status,
      updateStudyStreak,
      updateUserProfileState,
      user,
    ],
  );

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}

export function useAuth(): AuthContextValue {
  const context = useContext(AuthContext);
  if (!context) {
    throw new Error("useAuth deve ser utilizado dentro de um <AuthProvider>.");
  }
  return context;
}
