interface GoogleCredentialResponse {
  credential?: string;
}

interface GooglePromptMomentNotification {
  isNotDisplayed: () => boolean;
  isSkippedMoment: () => boolean;
  isDismissedMoment: () => boolean;
}

interface GoogleAccountsId {
  initialize: (config: {
    client_id: string;
    callback: (response: GoogleCredentialResponse) => void;
  }) => void;
  prompt: (listener?: (notification: GooglePromptMomentNotification) => void) => void;
}

declare global {
  interface Window {
    google?: {
      accounts?: {
        id?: GoogleAccountsId;
      };
    };
  }
}

const GSI_SCRIPT_SRC = "https://accounts.google.com/gsi/client";
let gsiLoadPromise: Promise<void> | null = null;

function loadGoogleIdentityScript(): Promise<void> {
  if (window.google?.accounts?.id) {
    return Promise.resolve();
  }
  if (gsiLoadPromise) {
    return gsiLoadPromise;
  }

  gsiLoadPromise = new Promise<void>((resolve, reject) => {
    const existing = document.querySelector<HTMLScriptElement>(`script[src="${GSI_SCRIPT_SRC}"]`);
    if (existing) {
      existing.addEventListener("load", () => resolve(), { once: true });
      existing.addEventListener(
        "error",
        () => {
          gsiLoadPromise = null;
          reject(new Error("Não foi possível carregar o serviço de login do Google."));
        },
        { once: true },
      );
      return;
    }

    const script = document.createElement("script");
    script.src = GSI_SCRIPT_SRC;
    script.async = true;
    script.defer = true;
    script.onload = () => resolve();
    script.onerror = () => {
      gsiLoadPromise = null;
      reject(new Error("Não foi possível carregar o serviço de login do Google."));
    };
    document.head.appendChild(script);
  });

  return gsiLoadPromise;
}

export async function requestGoogleIdToken(clientId: string): Promise<string> {
  await loadGoogleIdentityScript();

  const googleId = window.google?.accounts?.id;
  if (!googleId) {
    throw new Error("Serviço de identidade do Google indisponível no navegador.");
  }

  return new Promise<string>((resolve, reject) => {
    let settled = false;

    googleId.initialize({
      client_id: clientId,
      callback: (response) => {
        if (settled) {
          return;
        }
        settled = true;
        if (response.credential && response.credential.trim().length > 0) {
          resolve(response.credential);
        } else {
          reject(new Error("O Google não retornou uma credencial válida."));
        }
      },
    });

    googleId.prompt((notification) => {
      if (settled) {
        return;
      }
      if (
        notification.isNotDisplayed() ||
        notification.isSkippedMoment() ||
        notification.isDismissedMoment()
      ) {
        settled = true;
        reject(new Error("Autenticação com Google cancelada ou indisponível."));
      }
    });
  });
}
