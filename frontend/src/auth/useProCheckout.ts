import { useState } from "react";
import { extractApiErrorMessage } from "@/lib/api";
import * as billingApi from "./billingApi";
import type { BillingCycle } from "./billingApi";

export function useProCheckout(onError: (message: string | null) => void) {
  const [startingCheckout, setStartingCheckout] = useState(false);
  const [startingPortal, setStartingPortal] = useState(false);

  async function startCheckout(billingCycle: BillingCycle = "annual") {
    onError(null);
    setStartingCheckout(true);
    try {
      const session = await billingApi.startProCheckout(billingCycle);
      billingApi.redirectToCheckoutUrl(session.checkoutUrl);
    } catch (err) {
      onError(
        extractApiErrorMessage(err, "Não foi possível iniciar o checkout do plano Pro."),
      );
    } finally {
      setStartingCheckout(false);
    }
  }

  async function openCustomerPortal() {
    onError(null);
    setStartingPortal(true);
    try {
      const session = await billingApi.createCustomerPortalSession();
      billingApi.redirectToCheckoutUrl(session.portalUrl);
    } catch (err) {
      onError(
        extractApiErrorMessage(
          err,
          "Não foi possível abrir o portal para gerenciar ou cancelar a assinatura.",
        ),
      );
    } finally {
      setStartingPortal(false);
    }
  }

  return {
    startingCheckout,
    startingPortal,
    startCheckout,
    openCustomerPortal,
  };
}
