import {
  extractQuestionFromDocument,
  extractScoreboardFromDocument,
} from "./parsers";

export const EXTRACT_SCOREBOARD_MESSAGE = "APROVAFLOW_EXTRACT_SCOREBOARD";
export const EXTRACT_QUESTION_MESSAGE = "APROVAFLOW_EXTRACT_QUESTION";

if (typeof chrome !== "undefined" && chrome.runtime?.onMessage) {
  chrome.runtime.onMessage.addListener((message, _sender, sendResponse) => {
    if (typeof message !== "object" || message === null || !("type" in message)) {
      return false;
    }
    const type = (message as { type?: unknown }).type;
    if (type === EXTRACT_SCOREBOARD_MESSAGE) {
      const scoreboard = extractScoreboardFromDocument(document, window.location.href);
      sendResponse({ scoreboard });
    } else if (type === EXTRACT_QUESTION_MESSAGE) {
      const question = extractQuestionFromDocument(document, window.location.href);
      sendResponse({ question });
    }
    return false;
  });
}
