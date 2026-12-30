import { extractScoreboardFromDocument } from "./parsers";

export const EXTRACT_SCOREBOARD_MESSAGE = "APROVAFLOW_EXTRACT_SCOREBOARD";

if (typeof chrome !== "undefined" && chrome.runtime?.onMessage) {
  chrome.runtime.onMessage.addListener((message, _sender, sendResponse) => {
    if (
      typeof message === "object" &&
      message !== null &&
      "type" in message &&
      (message as { type?: unknown }).type === EXTRACT_SCOREBOARD_MESSAGE
    ) {
      const scoreboard = extractScoreboardFromDocument(document, window.location.href);
      sendResponse({ scoreboard });
    }
    return false;
  });
}
