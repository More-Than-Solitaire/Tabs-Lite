/**
 * Buying and managing Pro on the web. Payments go through Stripe Checkout and the Stripe
 * customer portal, both hosted by Stripe; the backend's `createStripeCheckout` /
 * `createStripePortal` callables create the sessions and its webhook writes the `stripe` source of
 * `entitlements/{uid}`.
 */
import { useEffect, useState } from 'preact/hooks';
import { callFunction, describeAuthError, refreshEntitlement, type AccountState } from '../../account/account';
import { replaceUrl } from '../../router';
import { PLAY_STORE_URL, SUPPORT_EMAIL } from '../links';

/** Whether Pro can be bought here. Without it, this only points to the Android app. */
const webPaymentsEnabled = import.meta.env.VITE_STRIPE_ENABLED === 'true';

/** What the subscribe buttons say Pro costs, which have to match the Stripe prices the backend sells */
const YEARLY_PRICE = '$7/year';
const MONTHLY_PRICE = '$1/month';

/** The query the backend's `createStripeCheckout` adds to `returnUrl` when a checkout was paid (`?checkout=success`) */
export const CHECKOUT_PARAM = 'checkout';
const CHECKOUT_SUCCESS = 'success';

/** How often to look for Pro after a checkout, in ms */
const POLL_MS = 3000;
/** How many times to look before saying it's taking longer */
const POLLS = 20;

/** Opens a Stripe Checkout or customer portal session created by the backend. */
export function useStripeRedirect() {
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const open = async (name: 'createStripeCheckout' | 'createStripePortal', options: { monthly?: boolean } = {}) => {
    setBusy(true);
    setError('');
    try {
      const { url } = await callFunction<{ url: string }>(name, { returnUrl: `${location.origin}/account`, ...options });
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
  /** After a paid checkout, until Pro is on: looking for it, or `late` once that has gone on for a while */
  const [checkout, setCheckout] = useState<'waiting' | 'late' | null>(() =>
    new URLSearchParams(location.search).get(CHECKOUT_PARAM) === CHECKOUT_SUCCESS ? 'waiting' : null,
  );

  // Back from Stripe Checkout: the webhook usually lands within seconds, so poll briefly.
  useEffect(() => {
    if (!checkout) return;
    if (account.isPlus) {
      setCheckout(null);
      replaceUrl(location.pathname);
      return;
    }
    if (checkout === 'late') return;
    let tries = 0;
    const timer = setInterval(() => {
      tries++;
      refreshEntitlement();
      if (tries >= POLLS) setCheckout('late');
    }, POLL_MS);
    return () => clearInterval(timer);
  }, [checkout, account.isPlus]);

  if (account.isPlus) return null;
  if (checkout === 'waiting') return <p class="status">Finishing your subscription… This page updates when it's ready.</p>;
  // never the subscribe button, which would let them pay again
  if (checkout === 'late') {
    return (
      <div class="stack">
        <p>
          Your payment went through, but Pro isn't on yet. It can take a few minutes, and you don't need to pay again. If it still isn't on
          later, <a href={`mailto:${SUPPORT_EMAIL}`}>contact support</a>.
        </p>
        <button type="button" onClick={() => setCheckout('waiting')}>
          Check again
        </button>
      </div>
    );
  }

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
        {busy ? 'Opening checkout…' : `Subscribe to Pro for ${YEARLY_PRICE}`}
      </button>
      <button type="button" disabled={busy} onClick={() => open('createStripeCheckout', { monthly: true })}>
        Subscribe for {MONTHLY_PRICE}
      </button>
      <p class="hint">Payment is handled by Stripe. You can cancel any time from this page.</p>
      {error && <p class="status error">{error}</p>}
    </div>
  );
}
