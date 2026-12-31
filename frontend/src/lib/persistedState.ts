const STORAGE_PREFIX = "aprovaflow:ui:";

export function readUserStorage<T>(
  namespace: string,
  userId: string | null | undefined,
): T | null {
  if (!userId || typeof window === "undefined") {
    return null;
  }
  try {
    const raw = window.localStorage.getItem(`${STORAGE_PREFIX}${namespace}:${userId}`);
    if (!raw) {
      return null;
    }
    return JSON.parse(raw) as T;
  } catch {
    return null;
  }
}

export function writeUserStorage(
  namespace: string,
  userId: string | null | undefined,
  value: unknown,
): void {
  if (!userId || typeof window === "undefined") {
    return;
  }
  try {
    window.localStorage.setItem(`${STORAGE_PREFIX}${namespace}:${userId}`, JSON.stringify(value));
  } catch {
    // Ignora falha em modo privado ou cota cheia do navegador.
  }
}

export function removeUserStorage(
  namespace: string,
  userId: string | null | undefined,
): void {
  if (!userId || typeof window === "undefined") {
    return;
  }
  try {
    window.localStorage.removeItem(`${STORAGE_PREFIX}${namespace}:${userId}`);
  } catch {
    // Ignora falha ao acessar storage.
  }
}
