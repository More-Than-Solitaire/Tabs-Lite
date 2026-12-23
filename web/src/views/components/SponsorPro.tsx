/**
 * Sponsoring Pro for everyone, on the account page: buying it through Stripe Checkout (the backend's
 * `createSponsorshipCheckout`), and what the account's own sponsorships have done.
 */
import { useEffect, useState } from 'preact/hooks';
import { callFunction, describeAuthError, type AccountState } from '../../account/account';
import { fetchOwnSponsorships, loadSponsorships, useSponsorships, type OwnSponsorship } from '../../account/sponsorship';
import { isUsableSponsorName, longDate, MAX_SPONSOR_NAME, sponsoredUntil } from '../../model/sponsorship';
import { replaceUrl } from '../../router';
import { countMetric, reportError } from '../../sentry';
import { CHECKOUT_PARAM, useStripeRedirect } from './PlusPurchase';

/** What a year costs paid once, and each year of a subscription; empty until the backend sells it (web/.env) */
const ONCE_PRICE: string = import.meta.env.VITE_SPONSOR_ONCE_PRICE ?? '';
const YEARLY_PRICE: string = import.meta.env.VITE_SPONSOR_YEARLY_PRICE ?? '';

/** The value of `?checkout=` when a sponsorship was paid for, from `createSponsorshipCheckout` */
const CHECKOUT_SPONSORED = 'sponsored';
/** How often, and how many times, a sponsorship just paid for is looked for: Stripe tells the backend within seconds */
const POLL_MS = 3000;
const MAX_POLLS = 20;

export function SponsorPro({ account }: { account: AccountState }) {
  const [justPaid] = useState(() => new URLSearchParams(location.search).get(CHECKOUT_PARAM) === CHECKOUT_SPONSORED);
  const [own, setOwn] = useState<OwnSponsorship[]>([]);
  const isSponsor = account.entitlement?.isSponsor === true;

  useEffect(() => {
    void loadSponsorships();
    if (!justPaid) return;
    countMetric('sponsor.purchase', { outcome: 'success' });
    replaceUrl(location.pathname); // so reloading doesn't say thank you again
  }, []);

  useEffect(() => {
    if (!justPaid && !isSponsor) return;
    let polls = 0;
    let timer: ReturnType<typeof setTimeout> | undefined;
    let closed = false;
    const load = async () => {
      try {
        const found = await fetchOwnSponsorships();
        if (closed) return;
        setOwn(found);
        if (found.some((s) => s.active)) return;
      } catch (e) {
        reportError(e, 'sponsorship.own');
      }
      if (justPaid && !closed && ++polls < MAX_POLLS) timer = setTimeout(load, POLL_MS);
    };
    void load();
    return () => {
      closed = true;
      clearTimeout(timer);
    };
  }, [justPaid, isSponsor]);

  // a second yearly one would charge them twice a year
  const canBuy = (ONCE_PRICE || YEARLY_PRICE) && !own.some((s) => s.active && s.autoRenewing);
  if (!canBuy && !own.length && !justPaid) return null;
  return (
    <div class="card">
      <h2>Sponsor Pro for everyone</h2>
      {justPaid && <p class="status">Thank you! Everyone gets Pro over the next few minutes.</p>}
      {own.map((s) => (
        <OwnSponsorshipDetails key={s.id} own={s} />
      ))}
      {canBuy && !justPaid && <SponsorForm />}
    </div>
  );
}

/** One of the account's own sponsorships: its dates, its name and how many people said thanks */
function OwnSponsorshipDetails({ own }: { own: OwnSponsorship }) {
  const { busy, error, open } = useStripeRedirect();
  const date = longDate(new Date(own.endsAt));
  return (
    <div class="stack">
      <p>
        <strong>
          {!own.active
            ? `Your sponsorship ended on ${date}`
            : own.autoRenewing
              ? `You're sponsoring Pro for everyone. Renews on ${date}`
              : `You're sponsoring Pro for everyone until ${date}`}
        </strong>
      </p>
      <p>
        {own.nameStatus === 'approved' && `Shown as “${own.name}”. `}
        {own.nameStatus === 'waiting' && `“${own.name}” is waiting to be checked. Until then, your name isn't shown. `}
        {(own.nameStatus === 'hidden' || own.nameStatus === 'none') && "Your name isn't shown. "}
        {own.thanks === 1 ? '1 person said thanks.' : `${own.thanks.toLocaleString()} people said thanks.`}
      </p>
      {own.autoRenewing && own.store === 'stripe' && (
        <button type="button" disabled={busy} onClick={() => open('createStripePortal')}>
          Manage sponsorship payment
        </button>
      )}
      {own.autoRenewing && own.store === 'google_play' && <p class="hint">Manage it in Google Play, where you bought it.</p>}
      {error && <p class="status error">{error}</p>}
    </div>
  );
}

/** What a sponsorship does, the name to show, the ways to pay and the button that opens Stripe */
function SponsorForm() {
  const { active } = useSponsorships();
  const [name, setName] = useState('');
  const [renews, setRenews] = useState(!ONCE_PRICE);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const until = sponsoredUntil(active);
  const inAYear = new Date();
  inAYear.setFullYear(inAYear.getFullYear() + 1);
  const unusable = name.trim() !== '' && !isUsableSponsorName(name);

  const buy = async (e: Event) => {
    e.preventDefault();
    setBusy(true);
    setError('');
    try {
      const { url } = await callFunction<{ url: string }>('createSponsorshipCheckout', {
        returnUrl: `${location.origin}/account`,
        name: name.trim(),
        renews,
      });
      location.assign(url);
    } catch (err) {
      setError(`Couldn't open the payment page: ${describeAuthError(err)}`);
      setBusy(false);
    }
  };

  return (
    <form class="stack" onSubmit={buy}>
      <p>
        Give Tabs Lite Pro to everyone with an account for a year, starting when you pay. The first time they use a Pro feature, they'll see your
        name.
      </p>
      {until && (
        <p class="hint">
          Pro is already sponsored until {longDate(until)}. Your year would run from today until {longDate(inAYear)}.
        </p>
      )}
      <label>
        Name to show
        <input
          type="text"
          required
          maxLength={MAX_SPONSOR_NAME}
          value={name}
          autoComplete="off"
          aria-invalid={unusable}
          aria-describedby="sponsor-name-hint"
          onInput={(e) => setName(e.currentTarget.value)}
        />
      </label>
      <p id="sponsor-name-hint" class={unusable ? 'status error' : 'hint'}>
        {unusable ? 'Leave out links and email addresses.' : "Everyone can see this name, once we've checked it."}
      </p>
      {ONCE_PRICE && (
        <label class="check">
          <input type="radio" name="sponsorPlan" checked={!renews} onChange={() => setRenews(false)} /> One year: {ONCE_PRICE} once
        </label>
      )}
      {YEARLY_PRICE && (
        <label class="check">
          <input type="radio" name="sponsorPlan" checked={renews} onChange={() => setRenews(true)} /> Every year: {YEARLY_PRICE} a year, renews
          automatically until you cancel
        </label>
      )}
      <button type="submit" class="primary" disabled={busy || !isUsableSponsorName(name)}>
        {busy ? 'Opening checkout…' : renews ? `Sponsor for ${YEARLY_PRICE} / year` : `Sponsor a year for ${ONCE_PRICE}`}
      </button>
      <p class="hint">Payment is handled by Stripe.</p>
      {error && <p class="status error">{error}</p>}
    </form>
  );
}
