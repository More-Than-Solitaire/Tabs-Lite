/**
 * Buying and managing Pro on the web. Payments go through Stripe Checkout and the Stripe
 * customer portal, both hosted by Stripe; the backend's `createStripeCheckout` /
 * `createStripePortal` callables create the sessions and its webhook writes the `stripe` source of
 * `entitlements/{uid}`.
 */
import { useCallback, useEffect, useRef, useState } from 'preact/hooks';
import { callFunction, describeAuthError, refreshEntitlement, type AccountState } from '../../account/account';
import { replaceUrl } from '../../router';
import { PLAY_STORE_URL, SUPPORT_EMAIL } from '../links';
import { proCheckoutStarted } from '../../account/proMetrics';

/** Whether Pro can be bought here. Without it, this only points to the Android app. */
const webPaymentsEnabled = import.meta.env.VITE_STRIPE_ENABLED === 'true';

/** What the subscribe buttons say Pro costs, which have to match the Stripe prices the backend sells */
const YEARLY_PRICE = '$7/year';
const MONTHLY_PRICE = '$1/month';
/** What Pro costs, for someone who has to sign in before buying it; null if it isn't sold here */
export const PRO_PRICE = webPaymentsEnabled ? `${YEARLY_PRICE} or ${MONTHLY_PRICE}` : null;

/** The query the backend's `createStripeCheckout` adds to `returnUrl` when a checkout was paid (`?checkout=success`) */
export const CHECKOUT_PARAM = 'checkout';
const CHECKOUT_SUCCESS = 'success';

/** How often to look for Pro after a checkout, in ms */
const POLL_MS = 3000;
/** How many times to look before saying it's taking longer */
const POLLS = 20;

/** How long after opening Stripe a page that's still here takes it to have opened over the page, in ms */
const OPENED_OVER_MS = 10_000;

/**
 * Opens a Stripe Checkout or customer portal session created by the backend. `returned` turns true when the user is back
 * at the page without it having reloaded: an installed iOS app shows Stripe over itself, and browsers keep pages for Back.
 */
export function useStripeRedirect() {
  const [returned, setReturned] = useState(false);
  const opened = useRef(false);
  const fallback = useRef<ReturnType<typeof setTimeout> | undefined>(undefined);
  const onReturn = useCallback(() => {
    if (!opened.current || document.visibilityState !== 'visible') return;
    opened.current = false;
    clearTimeout(fallback.current);
    setBusy(false);
    setReturned(true);
    void refreshEntitlement();
  }, []);
  useEffect(() => {
    window.addEventListener('focus', onReturn);
    window.addEventListener('pageshow', onReturn);
    document.addEventListener('visibilitychange', onReturn);
    return () => {
      clearTimeout(fallback.current);
      window.removeEventListener('focus', onReturn);
      window.removeEventListener('pageshow', onReturn);
      document.removeEventListener('visibilitychange', onReturn);
    };
  }, []);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const open = async (name: 'createStripeCheckout' | 'createStripePortal', options: { monthly?: boolean } = {}) => {
    setBusy(true);
    setReturned(false);
    setError('');
    try {
      const { url } = await callFunction<{ url: string }>(name, { returnUrl: `${location.origin}/account`, ...options });
      if (name === 'createStripeCheckout') proCheckoutStarted(options.monthly ? 'monthly' : 'yearly');
      location.assign(url);
      opened.current = true;
      // not every iOS version tells the page it was covered
      fallback.current = setTimeout(onReturn, OPENED_OVER_MS);
    } catch (err) {
      setError(`Couldn't open the payment page: ${describeAuthError(err)}`);
      setBusy(false);
    }
  };
  return { busy, error, open, returned };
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
  const { busy, error, open, returned } = useStripeRedirect();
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

  // Back from a checkout that may or may not have been paid: only the entitlement can tell.
  useEffect(() => {
    if (!returned || account.isPlus) return;
    let tries = 0;
    const timer = setInterval(() => {
      if (document.visibilityState !== 'visible') return;
      void refreshEntitlement();
      if (++tries >= POLLS) clearInterval(timer);
    }, POLL_MS);
    return () => clearInterval(timer);
  }, [returned, account.isPlus]);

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

  // apart from the subscribe button, so nobody who has just paid takes it for one more step
  if (returned) {
    return (
      <div class="stack">
        <p class="status">If you paid, Pro turns on here in a moment. You don't need to pay again.</p>
        <button type="button" disabled={busy} onClick={() => open('createStripeCheckout')}>
          I haven't paid yet
        </button>
        {error && <p class="status error">{error}</p>}
      </div>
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
