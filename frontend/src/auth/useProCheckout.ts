import { useState } from "react";
import { extractApiErrorMessage } from "@/lib/api";
import * as billingApi from "./billingApi";

export function useProCheckout(onError: (message: string | null) => void) {
  const [startingCheckout, setStartingCheckout] = useState(false);

  async function startCheckout() {
    onError(null);
    setStartingCheckout(true);
    try {
      const session = await billingApi.startProCheckout();
      billingApi.redirectToCheckoutUrl(session.checkoutUrl);
    } catch (err) {
      onError(
        extractApiErrorMessage(err, "Não foi possível iniciar o checkout do plano Pro."),
      );
    } finally {
      setStartingCheckout(false);
    }
  }

  return {
    startingCheckout,
    startCheckout,
  };
}
