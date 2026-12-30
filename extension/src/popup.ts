import "./popup.css";
import { sendScoreboardToAprovaFlow } from "./bridge";
import { EXTRACT_SCOREBOARD_MESSAGE } from "./contentScript";
import { initializePopup, type PopupRuntimeDeps } from "./popupController";
import type { ExtractedScoreboard } from "./types";

const STORAGE_KEY_APP_URL = "aprovaflowAppBaseUrl";

const chromeDeps: PopupRuntimeDeps = {
  async getStoredAppBaseUrl() {
    const stored = await chrome.storage.local.get(STORAGE_KEY_APP_URL);
    const raw = stored[STORAGE_KEY_APP_URL];
    return typeof raw === "string" ? raw : null;
  },
  async setStoredAppBaseUrl(url: string) {
    await chrome.storage.local.set({ [STORAGE_KEY_APP_URL]: url });
  },
  async getActiveTab() {
    const tabs = await chrome.tabs.query({ active: true, currentWindow: true });
    return tabs[0] ?? null;
  },
  async extractFromTab(tabId: number) {
    try {
      const response = await chrome.tabs.sendMessage<{
        scoreboard?: ExtractedScoreboard | null;
      }>(tabId, { type: EXTRACT_SCOREBOARD_MESSAGE });
      return response?.scoreboard ?? null;
    } catch {
      await chrome.scripting.executeScript({
        target: { tabId },
        files: ["contentScript.js"],
      });
      const retry = await chrome.tabs.sendMessage<{
        scoreboard?: ExtractedScoreboard | null;
      }>(tabId, { type: EXTRACT_SCOREBOARD_MESSAGE });
      return retry?.scoreboard ?? null;
    }
  },
  async dispatchToAprovaFlow(payload, appBaseUrl) {
    return sendScoreboardToAprovaFlow(payload, {
      appBaseUrl,
      chromeApi: chrome,
    });
  },
};

document.addEventListener("DOMContentLoaded", () => {
  void initializePopup(document, chromeDeps);
});
