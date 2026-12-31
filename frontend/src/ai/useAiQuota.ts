import { useCallback, useEffect, useState } from "react";
import { getAiQuota } from "@/ai/aiApi";
import type { AiQuotaSummary } from "@/ai/types";

export function useAiQuota() {
  const [quota, setQuota] = useState<AiQuotaSummary | null>(null);
  const [quotaLoadFailed, setQuotaLoadFailed] = useState(false);

  useEffect(() => {
    const controller = new AbortController();
    void getAiQuota(controller.signal)
      .then((res) => {
        if (!controller.signal.aborted) {
          setQuota(res);
          setQuotaLoadFailed(false);
        }
      })
      .catch(() => {
        if (!controller.signal.aborted) {
          setQuotaLoadFailed(true);
        }
      });
    return () => controller.abort();
  }, []);

  const refreshAiQuota = useCallback(async () => {
    try {
      const updated = await getAiQuota();
      setQuota(updated);
      setQuotaLoadFailed(false);
    } catch {
      // Mantém última cota conhecida caso a atualização auxiliar falhe.
    }
  }, []);

  return { quota, quotaLoadFailed, refreshAiQuota };
}
