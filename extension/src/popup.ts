import "./popup.css";
import {
  normalizeAppBaseUrl,
  sendFlashcardToAprovaFlow,
  sendScoreboardToAprovaFlow,
} from "./bridge";
import {
  EXTRACT_QUESTION_MESSAGE,
  EXTRACT_SCOREBOARD_MESSAGE,
} from "./contentScript";
import { initializePopup, type PopupRuntimeDeps } from "./popupController";
import type { ExtractedQuestionDraft, ExtractedScoreboard } from "./types";

const STORAGE_KEY_APP_URL = "aprovaflowAppBaseUrl";

async function queryContentScript<T>(tabId: number, messageType: string): Promise<T> {
  try {
    return await chrome.tabs.sendMessage<T>(tabId, { type: messageType });
  } catch {
    await chrome.scripting.executeScript({
      target: { tabId },
      files: ["contentScript.js"],
    });
    return await chrome.tabs.sendMessage<T>(tabId, { type: messageType });
  }
}

const chromeDeps: PopupRuntimeDeps = {
  async getStoredAppBaseUrl() {
    const stored = await chrome.storage.local.get(STORAGE_KEY_APP_URL);
    const raw = stored[STORAGE_KEY_APP_URL];
    return typeof raw === "string" ? raw : null;
  },
  async setStoredAppBaseUrl(url: string) {
    await chrome.storage.local.set({ [STORAGE_KEY_APP_URL]: url });
  },
  async ensureAppOriginPermission(appBaseUrl: string) {
    const origin = normalizeAppBaseUrl(appBaseUrl);
    if (!origin || !origin.startsWith("https://") || !chrome.permissions) {
      return;
    }
    const pattern = `${origin}/*`;
    try {
      const granted = await chrome.permissions.contains({ origins: [pattern] });
      if (!granted) {
        await chrome.permissions.request({ origins: [pattern] });
      }
    } catch {
      // Fallback em tabs.create/tabs.update continua funcionando mesmo sem permissão opcional.
    }
  },
  async getActiveTab() {
    const tabs = await chrome.tabs.query({ active: true, currentWindow: true });
    return tabs[0] ?? null;
  },
  async extractFromTab(tabId: number) {
    const response = await queryContentScript<{ scoreboard?: ExtractedScoreboard | null }>(
      tabId,
      EXTRACT_SCOREBOARD_MESSAGE,
    );
    return response?.scoreboard ?? null;
  },
  async extractQuestionFromTab(tabId: number) {
    const response = await queryContentScript<{ question?: ExtractedQuestionDraft | null }>(
      tabId,
      EXTRACT_QUESTION_MESSAGE,
    );
    return response?.question ?? null;
  },
  async dispatchToAprovaFlow(payload, appBaseUrl) {
    return sendScoreboardToAprovaFlow(payload, {
      appBaseUrl,
      chromeApi: chrome,
    });
  },
  async dispatchFlashcardToAprovaFlow(payload, appBaseUrl) {
    return sendFlashcardToAprovaFlow(payload, {
      appBaseUrl,
      chromeApi: chrome,
    });
  },
};

document.addEventListener("DOMContentLoaded", () => {
  void initializePopup(document, chromeDeps);
});
