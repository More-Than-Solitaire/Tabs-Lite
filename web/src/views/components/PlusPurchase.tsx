/**
 * Buying and managing Pro on the web. Payments go through Stripe Checkout and the Stripe
 * customer portal, both hosted by Stripe; the backend's `createStripeCheckout` /
 * `createStripePortal` callables create the sessions and its webhook writes the `stripe` source of
 * `entitlements/{uid}`.
 */
import { useEffect, useState } from 'preact/hooks';
import { callFunction, describeAuthError, refreshEntitlement, type AccountState } from '../../account/account';
import { replaceUrl } from '../../router';
import { PLAY_STORE_URL } from '../links';

/** Whether Pro can be bought here. Without it, this only points to the Android app. */
const webPaymentsEnabled = import.meta.env.VITE_STRIPE_ENABLED === 'true';

/** What the subscribe button says Pro costs, which has to match the price of the Stripe product the backend sells */
const WEB_PRICE = '$7/year';

/** The query the backend's `createStripeCheckout` adds to `returnUrl` when a checkout was paid (`?checkout=success`) */
export const CHECKOUT_PARAM = 'checkout';
const CHECKOUT_SUCCESS = 'success';

/** Opens a Stripe Checkout or customer portal session created by the backend. */
export function useStripeRedirect() {
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const open = async (name: 'createStripeCheckout' | 'createStripePortal') => {
    setBusy(true);
    setError('');
    try {
      const { url } = await callFunction<{ url: string }>(name, { returnUrl: `${location.origin}/account` });
      location.assign(url);
    } catch (err) {
      setError(`Couldn't open the payment page: ${describeAuthError(err)}`);
      setBusy(false);
    }
  };
  return { busy, error, open };
}

/**
 * The "Manage web subscription" button, for subscribers who bought Pro on the web. It goes in the
 * account card's row of actions, so it returns the button (and any error) without a wrapper.
 */
export function ManageWebSubscription({ account }: { account: AccountState }) {
  const { busy, error, open } = useStripeRedirect();
  if (!account.entitlement?.hasStripeSubscription || !webPaymentsEnabled) return null;
  return (
    <>
      <button type="button" disabled={busy} onClick={() => open('createStripePortal')}>
        Manage web subscription
      </button>
      {error && <p class="status error full-row">{error}</p>}
    </>
  );
}

export function PlusPurchase({ account }: { account: AccountState }) {
  const { busy, error, open } = useStripeRedirect();
  const [waiting, setWaiting] = useState(() => new URLSearchParams(location.search).get(CHECKOUT_PARAM) === CHECKOUT_SUCCESS);

  // Back from Stripe Checkout: the webhook usually lands within seconds, so poll briefly.
  useEffect(() => {
    if (!waiting) return;
    if (account.isPlus) {
      setWaiting(false);
      replaceUrl(location.pathname);
      return;
    }
    let tries = 0;
    const timer = setInterval(() => {
      tries++;
      refreshEntitlement();
      if (tries >= 20) {
        clearInterval(timer);
        setWaiting(false);
      }
    }, 3000);
    return () => clearInterval(timer);
  }, [waiting, account.isPlus]);

  if (waiting) return <p class="status">Finishing your subscription… This page updates when it's ready.</p>;

  if (account.isPlus) return null;

  if (!webPaymentsEnabled) {
    return (
      <p>
        Subscribe in the <a href={PLAY_STORE_URL}>Tabs Lite Android app</a> (Account → Subscribe), then sign in here with the same
        account.
      </p>
    );
  }

  return (
    <div class="stack">
      <button type="button" class="primary" disabled={busy} onClick={() => open('createStripeCheckout')}>
        {busy ? 'Opening checkout…' : `Subscribe to Pro for ${WEB_PRICE}`}
      </button>
      <p class="hint">Payment is handled by Stripe. You can cancel any time from this page.</p>
      {error && <p class="status error">{error}</p>}
    </div>
  );
}
