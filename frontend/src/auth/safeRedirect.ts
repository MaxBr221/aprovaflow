const PUBLIC_AUTH_ROUTES = new Set(["/login", "/register"]);

export function sanitizeReturnTo(candidate: unknown): string {
  if (typeof candidate !== "string") {
    return "/";
  }
  const trimmed = candidate.trim();
  if (!trimmed.startsWith("/") || trimmed.startsWith("//") || trimmed.startsWith("/\\")) {
    return "/";
  }
  for (let i = 0; i < trimmed.length; i += 1) {
    const code = trimmed.charCodeAt(i);
    if (code <= 0x1f || code === 0x7f) {
      return "/";
    }
  }
  const pathname = trimmed.split(/[?#]/)[0] ?? "/";
  if (PUBLIC_AUTH_ROUTES.has(pathname)) {
    return "/";
  }
  return trimmed;
}
