import type {
  FlashcardImportPayload,
  ImportDispatchResult,
  ScoreboardImportPayload,
  ScoreboardSource,
} from "./types";

export const DEFAULT_APP_BASE_URL = "http://localhost:5173";
export const APROVAFLOW_IMPORT_MESSAGE_TYPE = "APROVAFLOW_IMPORT_SCOREBOARD";
export const APROVAFLOW_IMPORT_FLASHCARD_MESSAGE_TYPE = "APROVAFLOW_IMPORT_FLASHCARD";
const MAX_QUESTIONS_PER_IMPORT = 10000;
const MAX_FLASHCARD_SUMMARY_LENGTH = 600;
const MAX_FLASHCARD_ANSWER_LENGTH = 500;
const MAX_FLASHCARD_DETAILS_LENGTH = 1500;

export interface ChromeBridgeApi {
  tabs: {
    query(queryInfo: { url?: string | string[] }): Promise<chrome.tabs.Tab[]>;
    update(tabId: number, updateProperties: { active?: boolean; url?: string }): Promise<unknown>;
    create(createProperties: { url: string; active?: boolean }): Promise<chrome.tabs.Tab>;
  };
  windows?: {
    update(windowId: number, updateInfo: { focused?: boolean }): Promise<unknown>;
  };
  scripting?: {
    executeScript<TArgs extends unknown[]>(injection: {
      target: { tabId: number };
      func?: (...args: TArgs) => void;
      args?: TArgs;
    }): Promise<unknown[]>;
  };
}

export type ScoreboardValidationResult =
  | { ok: true; payload: ScoreboardImportPayload }
  | { ok: false; error: string };

export function normalizeAppBaseUrl(rawUrl: string): string | null {
  const trimmed = rawUrl.trim();
  if (!trimmed) {
    return null;
  }
  try {
    const parsed = new URL(trimmed);
    if (parsed.protocol !== "http:" && parsed.protocol !== "https:") {
      return null;
    }
    if (parsed.username || parsed.password) {
      return null;
    }
    return parsed.origin;
  } catch {
    return null;
  }
}

export function sanitizeHttpUrl(rawUrl: string | null | undefined): string | null {
  if (!rawUrl) {
    return null;
  }
  try {
    const parsed = new URL(rawUrl.trim());
    if (parsed.protocol !== "http:" && parsed.protocol !== "https:") {
      return null;
    }
    return `${parsed.origin}${parsed.pathname}${parsed.search}`;
  } catch {
    return null;
  }
}

export function validateScoreboardInput(input: {
  source: ScoreboardSource;
  attempted: number;
  correct: number;
  sourceUrl?: string | null;
}): ScoreboardValidationResult {
  if (
    !Number.isInteger(input.attempted) ||
    input.attempted < 1 ||
    input.attempted > MAX_QUESTIONS_PER_IMPORT
  ) {
    return {
      ok: false,
      error: "Informe entre 1 e 10000 questões resolvidas para importar.",
    };
  }
  if (!Number.isInteger(input.correct) || input.correct < 0) {
    return {
      ok: false,
      error: "Informe uma quantidade válida de acertos.",
    };
  }
  if (input.correct > input.attempted) {
    return {
      ok: false,
      error: "A quantidade de acertos não pode ser maior que questões resolvidas.",
    };
  }

  return {
    ok: true,
    payload: {
      source: input.source,
      attempted: input.attempted,
      correct: input.correct,
      sourceUrl: sanitizeHttpUrl(input.sourceUrl),
    },
  };
}

export type FlashcardValidationResult =
  | { ok: true; payload: FlashcardImportPayload }
  | { ok: false; error: string };

export function validateFlashcardInput(input: {
  source: ScoreboardSource;
  summary: string;
  answer?: string | null;
  details?: string | null;
  sourceUrl?: string | null;
}): FlashcardValidationResult {
  const normalizedSummary = input.summary.replace(/\s+/g, " ").trim();
  if (!normalizedSummary) {
    return {
      ok: false,
      error: "Informe a pergunta ou trecho da questão para criar o flashcard.",
    };
  }
  const normalizedAnswer = input.answer?.replace(/\s+/g, " ").trim() || null;
  const normalizedDetails = input.details?.replace(/\s+/g, " ").trim() || null;

  return {
    ok: true,
    payload: {
      source: input.source,
      sourceUrl: sanitizeHttpUrl(input.sourceUrl),
      summary: normalizedSummary.slice(0, MAX_FLASHCARD_SUMMARY_LENGTH),
      answer: normalizedAnswer ? normalizedAnswer.slice(0, MAX_FLASHCARD_ANSWER_LENGTH) : null,
      details: normalizedDetails ? normalizedDetails.slice(0, MAX_FLASHCARD_DETAILS_LENGTH) : null,
    },
  };
}

export function buildFocusImportUrl(
  appBaseUrl: string,
  payload: ScoreboardImportPayload,
): string {
  const origin = normalizeAppBaseUrl(appBaseUrl);
  if (!origin) {
    throw new Error("URL base do AprovaFlow inválida.");
  }

  const target = new URL("/foco", origin);
  target.searchParams.set("importScoreboard", "1");
  target.searchParams.set("source", payload.source);
  target.searchParams.set("attempted", String(payload.attempted));
  target.searchParams.set("correct", String(payload.correct));

  const safeSourceUrl = sanitizeHttpUrl(payload.sourceUrl);
  if (safeSourceUrl) {
    target.searchParams.set("sourceUrl", safeSourceUrl);
  }
  return target.toString();
}

export function buildReviewsImportUrl(
  appBaseUrl: string,
  payload: FlashcardImportPayload,
): string {
  const origin = normalizeAppBaseUrl(appBaseUrl);
  if (!origin) {
    throw new Error("URL base do AprovaFlow inválida.");
  }

  const target = new URL("/revisoes", origin);
  target.searchParams.set("importFlashcard", "1");
  target.searchParams.set("source", payload.source);
  target.searchParams.set("summary", payload.summary.slice(0, MAX_FLASHCARD_SUMMARY_LENGTH));

  const answer = payload.answer?.trim();
  if (answer) {
    target.searchParams.set("answer", answer.slice(0, MAX_FLASHCARD_ANSWER_LENGTH));
  }
  const details = payload.details?.trim();
  if (details) {
    target.searchParams.set("details", details.slice(0, MAX_FLASHCARD_DETAILS_LENGTH));
  }
  const safeSourceUrl = sanitizeHttpUrl(payload.sourceUrl);
  if (safeSourceUrl) {
    target.searchParams.set("sourceUrl", safeSourceUrl);
  }
  return target.toString();
}

export async function sendScoreboardToAprovaFlow(
  payload: ScoreboardImportPayload,
  options: { appBaseUrl: string; chromeApi: ChromeBridgeApi },
): Promise<ImportDispatchResult> {
  return dispatchToAprovaFlowRoute(payload, {
    ...options,
    targetPath: "/foco",
    messageType: APROVAFLOW_IMPORT_MESSAGE_TYPE,
    buildUrl: buildFocusImportUrl,
  });
}

export async function sendFlashcardToAprovaFlow(
  payload: FlashcardImportPayload,
  options: { appBaseUrl: string; chromeApi: ChromeBridgeApi },
): Promise<ImportDispatchResult> {
  return dispatchToAprovaFlowRoute(payload, {
    ...options,
    targetPath: "/revisoes",
    messageType: APROVAFLOW_IMPORT_FLASHCARD_MESSAGE_TYPE,
    buildUrl: buildReviewsImportUrl,
  });
}

async function dispatchToAprovaFlowRoute<TPayload>(
  payload: TPayload,
  options: {
    appBaseUrl: string;
    chromeApi: ChromeBridgeApi;
    targetPath: "/foco" | "/revisoes";
    messageType: string;
    buildUrl: (origin: string, payload: TPayload) => string;
  },
): Promise<ImportDispatchResult> {
  const origin = normalizeAppBaseUrl(options.appBaseUrl);
  if (!origin) {
    throw new Error("URL base do AprovaFlow inválida.");
  }

  const importUrl = options.buildUrl(origin, payload);
  const matchingTabs = await options.chromeApi.tabs.query({ url: `${origin}/*` });
  const targetTab = matchingTabs.find(
    (tab) => tab.id !== undefined && isAppPath(tab.url, origin, options.targetPath),
  );

  if (targetTab?.id !== undefined && options.chromeApi.scripting) {
    try {
      await focusTabAndWindow(options.chromeApi, targetTab);
      await options.chromeApi.scripting.executeScript({
        target: { tabId: targetTab.id },
        func: (messageType: string, messagePayload: TPayload, targetOrigin: string) => {
          window.postMessage({ type: messageType, payload: messagePayload }, targetOrigin);
        },
        args: [options.messageType, payload, origin],
      });
      return {
        mode: "postMessage",
        targetUrl: targetTab.url ?? importUrl,
      };
    } catch {
      // Fallback para navegação direta quando o host remoto não conceder permissão de script.
    }
  }

  const existingTab = targetTab ?? matchingTabs.find((tab) => tab.id !== undefined);
  if (existingTab?.id !== undefined) {
    if (existingTab.windowId !== undefined && options.chromeApi.windows) {
      await options.chromeApi.windows.update(existingTab.windowId, { focused: true });
    }
    await options.chromeApi.tabs.update(existingTab.id, { active: true, url: importUrl });
    return {
      mode: "updatedTab",
      targetUrl: importUrl,
    };
  }

  await options.chromeApi.tabs.create({ url: importUrl, active: true });
  return {
    mode: "createdTab",
    targetUrl: importUrl,
  };
}

function isAppPath(
  tabUrl: string | undefined,
  expectedOrigin: string,
  expectedPath: string,
): boolean {
  if (!tabUrl) {
    return false;
  }
  try {
    const parsed = new URL(tabUrl);
    return parsed.origin === expectedOrigin && parsed.pathname === expectedPath;
  } catch {
    return false;
  }
}

async function focusTabAndWindow(
  chromeApi: ChromeBridgeApi,
  tab: chrome.tabs.Tab,
): Promise<void> {
  if (tab.windowId !== undefined && chromeApi.windows) {
    await chromeApi.windows.update(tab.windowId, { focused: true });
  }
  if (tab.id !== undefined) {
    await chromeApi.tabs.update(tab.id, { active: true });
  }
}
