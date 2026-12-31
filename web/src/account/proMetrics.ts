/**
 * Records what leads people to Pro (`pro.offer`, `pro.purchase`) and which of its features they use
 * (`pro.feature.used`), as the app's `ProMetrics` does. What it remembers for that stays in this browser.
 */
import {
  finishedCheckout,
  ledBy,
  parseProMetricsState,
  proFeaturesInEffect,
  takeDuePeriods,
  type ProFeature,
  type ProMetricsState,
} from '../model/proMetrics';
import { isOnlySponsored } from '../model/sponsorship';
import { isRobot, utcDay } from '../model/usage';
import { countMetric } from '../sentry';
import type { Preferences } from '../store/settings';
import { getAccount, subscribeAccount, whenPlusKnown, type AccountState } from './account';

const STATE_KEY = 'tabslite:proMetrics';

/** Where the Pro the account has now comes from: bought, sponsored by someone, or granted by hand; `none` without Pro */
export function proSource({ isPlus, entitlement }: AccountState): 'bought' | 'sponsored' | 'granted' | 'none' {
  if (!isPlus || !entitlement) return 'none';
  if (isOnlySponsored(entitlement)) return 'sponsored';
  return entitlement.renews ? 'bought' : 'granted';
}

/** One change to the stored state, and what to send once it's stored */
class Recording {
  readonly today = utcDay(new Date());
  readonly sends: [name: string, attributes: Record<string, string>][] = [];

  constructor(public state: ProMetricsState) {}

  /** The last locked feature that may have led here, or `none` */
  get feature(): string {
    return ledBy(this.state, this.today);
  }

  /** Counts `name` once for each period `key` is due */
  countOnceADay(key: string, name: string, attributes: Record<string, string>): void {
    const due = takeDuePeriods(this.state, key, this.today);
    this.state = due.state;
    for (const period of due.periods) this.sends.push([name, { ...attributes, period }]);
  }

  /** Counts that Pro was offered at `step` because of `feature` */
  countOffer(step: 'prompt' | 'page' | 'checkout', feature: string): void {
    this.countOnceADay(`${step}:${feature}`, 'pro.offer', { step, feature });
  }
}

/** Runs `change`, then stores the state and sends what it recorded; nothing for a robot, or if storage doesn't work, as it would be sent every time */
function record(change: (recording: Recording) => void): void {
  if (isRobot(navigator.userAgent, navigator.webdriver)) return;
  try {
    const before = parseProMetricsState(localStorage.getItem(STATE_KEY));
    const recording = new Recording(before);
    change(recording);
    if (recording.state !== before) localStorage.setItem(STATE_KEY, JSON.stringify(recording.state));
    for (const [name, attributes] of recording.sends) countMetric(name, attributes);
  } catch {
    // storage disabled or full
  }
}

/** Someone without Pro ran into `feature`, and was told it needs it or tapped its Pro badge */
export function proPromptShown(feature: ProFeature): void {
  if (getAccount().isPlus) return;
  record((r) => {
    r.state = { ...r.state, prompt: { feature, day: r.today } };
    r.countOffer('prompt', feature);
  });
}

/** The account page was opened: counts it if it offers Pro, once it's known whether the account has it */
export async function accountPageShown(): Promise<void> {
  if ((await whenPlusKnown()).isPlus) return;
  record((r) => r.countOffer('page', r.feature));
}

/** Stripe's checkout for a subscription was opened */
export function proCheckoutStarted(plan: 'yearly' | 'monthly'): void {
  record((r) => {
    r.countOffer('checkout', r.feature);
    r.state = { ...r.state, checkout: { plan, feature: r.feature, day: r.today } };
  });
}

/** `feature` was used, or is in effect; does nothing without Pro. Choosing one calls `onProFeatureUsed`, which also shows who sponsors Pro. */
export function proFeatureInUse(feature: ProFeature): void {
  const account = getAccount();
  if (!account.isPlus) return;
  record((r) => r.countOnceADay(`used:${feature}`, 'pro.feature.used', { feature, pro_source: proSource(account) }));
}

/** Reports the Pro features that are on because of `preferences`, chosen once and in effect ever since */
export function proSettingsInUse(preferences: Preferences): void {
  for (const feature of proFeaturesInEffect(preferences)) proFeatureInUse(feature);
}

/**
 * Counts a purchase once the account has the subscription its checkout was for: Stripe only tells the backend, and the
 * page it returns to may never open. A checkout nobody paid for isn't counted, as nothing says so.
 */
export function startProMetrics(): void {
  const check = (account: AccountState) => {
    if (!account.ready || !account.plusKnown) return;
    // whoever signs in here next isn't who opened it
    if (account.user && !(account.entitlement?.hasStripeSubscription && proSource(account) === 'bought')) return;
    record((r) => {
      if (!r.state.checkout) return;
      const checkout = account.user && finishedCheckout(r.state, r.today);
      if (checkout) r.sends.push(['pro.purchase', { outcome: 'success', plan: checkout.plan, feature: checkout.feature }]);
      r.state = { ...r.state, checkout: undefined };
    });
  };
  check(getAccount());
  subscribeAccount(check);
}
