import { Button } from "@/components/ui/button";
import {
  formatRemainingMonthlyQuota,
  type AiAnalysisBlockState,
} from "@/ai/aiQuotaHelpers";
import type { AiQuotaSummary } from "@/ai/types";

interface AiAnalysisQuotaBarProps {
  quota: AiQuotaSummary | null;
  blockState: AiAnalysisBlockState;
  startingCheckout?: boolean;
  onUpgradeToPro?: () => void;
}

export function AiAnalysisQuotaBar({
  quota,
  blockState,
  startingCheckout = false,
  onUpgradeToPro,
}: AiAnalysisQuotaBarProps) {
  return (
    <div className="space-y-2">
      {quota && (
        <div className="flex flex-wrap items-center justify-between gap-2 text-xs text-muted-foreground">
          <span>
            Cota mensal de análises:{" "}
            <strong className="font-semibold text-foreground">
              {formatRemainingMonthlyQuota(quota.analysis)}
            </strong>
          </span>
          <span className="rounded-full border border-border bg-background px-2.5 py-0.5 font-medium text-foreground">
            {quota.modelTier === "STANDARD" ? "Modelo padrão" : "Modelo econômico"} •{" "}
            {quota.modelName}
          </span>
        </div>
      )}

      {blockState.blockReason && (
        <div className="flex flex-wrap items-center justify-between gap-3 rounded-lg border border-amber-500/40 bg-amber-500/10 px-3 py-2 text-xs text-amber-900 dark:text-amber-200">
          <p>{blockState.blockReason}</p>
          {blockState.quotaExhaustedFree && onUpgradeToPro && (
            <Button
              type="button"
              size="sm"
              variant="default"
              disabled={startingCheckout}
              onClick={onUpgradeToPro}
            >
              {startingCheckout ? "Abrindo checkout..." : "Assinar Pro"}
            </Button>
          )}
        </div>
      )}
    </div>
  );
}
