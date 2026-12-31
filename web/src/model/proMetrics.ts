/**
 * What the usage metrics about Tabs Lite Pro need to know, as plain functions (the app's `ProMetrics`): which locked
 * feature led to an offer or a purchase, and when each was last reported.
 */
import type { Preferences } from '../store/settings';
import { instrumentInfo, isStringInstrument, TUNINGS } from './chordInstruments';
import { duePeriods, type UsagePeriod } from './usage';

/** A feature that needs Pro, as the `feature` attribute names it: the app's `ProFeature`, and `search`, which only needs Pro on the site */
export type ProFeature =
  | 'sync'
  | 'share_playlist'
  | 'invite'
  | 'page_turner'
  | 'chord_instrument'
  | 'chord_tuning'
  | 'simplify'
  | 'tuner_tuning'
  | 'custom_tuning'
  | 'reference_pitch'
  | 'cast'
  | 'priority_support'
  | 'search';

/** The `feature` of an offer no locked feature led to, such as one opened from the menu */
export const NO_FEATURE = 'none';

/** How many days after running into a locked feature a purchase still counts as led by it */
const PROMPT_COUNTS_DAYS = 7;

/** What this browser remembers for the metrics; it's never sent. Days are UTC, as `YYYY-MM-DD`. */
export interface ProMetricsState {
  /** When each step to Pro and each feature used was last reported */
  reported: Record<string, string>;
  /** The last locked feature someone ran into, and when */
  prompt?: { feature: string; day: string };
  /** A checkout that was opened and hasn't given the account Pro yet, and what led to it */
  checkout?: { plan: 'yearly' | 'monthly'; feature: string; day: string };
}

const daysBetween = (from: string, to: string) => (Date.parse(to) - Date.parse(from)) / 86_400_000;

/** Whether `day` is at most a week before `today` */
const isRecent = (day: string, today: string) => daysBetween(day, today) >= 0 && daysBetween(day, today) <= PROMPT_COUNTS_DAYS;

/** The periods `key` is to be reported for on `today`, and the state once it has been */
export function takeDuePeriods(state: ProMetricsState, key: string, today: string): { periods: UsagePeriod[]; state: ProMetricsState } {
  const periods = duePeriods(state.reported[key] ?? null, today);
  return { periods, state: periods.length ? { ...state, reported: { ...state.reported, [key]: today } } : state };
}

/** The last locked feature someone ran into in the past week, or `none` */
export function ledBy(state: ProMetricsState, today: string): string {
  return state.prompt && isRecent(state.prompt.day, today) ? state.prompt.feature : NO_FEATURE;
}

/** The checkout that explains why the account now has a web subscription, or null if none was opened here in the past week */
export function finishedCheckout(state: ProMetricsState, today: string): ProMetricsState['checkout'] | null {
  return state.checkout && isRecent(state.checkout.day, today) ? state.checkout : null;
}

/** The stored state, or an empty one if there's none or it can't be read */
export function parseProMetricsState(stored: string | null): ProMetricsState {
  try {
    const value = JSON.parse(stored ?? '{}') as Partial<ProMetricsState> | null;
    return { ...value, reported: { ...value?.reported } };
  } catch {
    return { reported: {} };
  }
}

/** The Pro features that are on because of these settings, for someone with Pro (the app's `Settings.proFeaturesInEffect`) */
export function proFeaturesInEffect(p: Pick<Preferences, 'instrument' | 'chordTunings' | 'simplifyCustom'>): ProFeature[] {
  const features: ProFeature[] = [];
  if (p.simplifyCustom) features.push('simplify');
  if (instrumentInfo(p.instrument).pro) features.push('chord_instrument');
  const { instrument } = p;
  if (isStringInstrument(instrument) && TUNINGS[instrument].some((t) => t.pro && t.notes === p.chordTunings[instrument])) features.push('chord_tuning');
  return features;
}
