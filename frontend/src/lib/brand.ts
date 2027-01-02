import { isSafeExternalUrl } from "@/plans/types";

export const BRAND_NAME = "AprovaFlow";

export const SUPPORT_CONTACT_EMAIL =
  import.meta.env.VITE_SUPPORT_EMAIL?.trim() || "contato@aprovaflow.com.br";

const rawExtensionUrl = import.meta.env.VITE_CHROME_EXTENSION_URL?.trim();
export const CHROME_EXTENSION_STORE_URL =
  rawExtensionUrl && isSafeExternalUrl(rawExtensionUrl) ? rawExtensionUrl : null;
