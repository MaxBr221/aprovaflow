import type { AiOperationQuota, AiQuotaSummary } from "@/ai/types";

export interface AiAnalysisBlockState {
  canGenerate: boolean;
  blockReason: string | null;
  quotaExhaustedFree: boolean;
}

export function formatRemainingMonthlyQuota(quota: AiOperationQuota): string {
  const suffix = quota.remaining === 1 ? "restante" : "restantes";
  return `${quota.remaining} ${suffix} neste mês (${quota.remaining}/${quota.limit})`;
}

export function getAiAnalysisBlockState(
  quota: AiQuotaSummary | null,
  prerequisiteBlockReason: string | null,
  quotaLoadFailed = false,
): AiAnalysisBlockState {
  if (!quota) {
    return {
      canGenerate: false,
      blockReason:
        prerequisiteBlockReason ??
        (quotaLoadFailed ? "Não foi possível consultar sua cota mensal de IA no momento." : null),
      quotaExhaustedFree: false,
    };
  }

  if (!quota.aiConfigured) {
    return {
      canGenerate: false,
      blockReason: "Serviço de IA temporariamente indisponível no servidor.",
      quotaExhaustedFree: false,
    };
  }

  if (!quota.emailVerified) {
    return {
      canGenerate: false,
      blockReason: "Confirme seu e-mail para liberar o uso dos recursos de IA.",
      quotaExhaustedFree: false,
    };
  }

  if (quota.analysis.remaining <= 0) {
    if (quota.planType === "FREE") {
      return {
        canGenerate: false,
        blockReason:
          "Cota mensal de análises por IA esgotada no plano Free. Assine o Pro para liberar mais análises.",
        quotaExhaustedFree: true,
      };
    }
    return {
      canGenerate: false,
      blockReason: "Cota mensal de análises por IA esgotada até a próxima renovação.",
      quotaExhaustedFree: false,
    };
  }

  if (prerequisiteBlockReason) {
    return {
      canGenerate: false,
      blockReason: prerequisiteBlockReason,
      quotaExhaustedFree: false,
    };
  }

  return {
    canGenerate: true,
    blockReason: null,
    quotaExhaustedFree: false,
  };
}
