import { collection, doc, getDocs, limit, query, serverTimestamp, setDoc, Timestamp, where } from 'firebase/firestore/lite';
import { db } from '../firebase';
import { noticeFor, type SponsorNotice, type Sponsorship } from '../model/sponsorship';
import { countMetric, reportError } from '../sentry';
import { callFunction, getAccount, refreshEntitlement, subscribeAccount } from './account';
import { createStore, useStore } from '../store/state';
import type { ProFeature } from '../model/proMetrics';
import { proFeatureInUse } from './proMetrics';

/**
 * Pro that someone sponsors for everyone, or an admin for one account, mirroring the app's SponsorshipRepository: who sponsors it, the dialog that
 * says so when the site opens (one account) or the first time an account uses a Pro feature (everyone), and the account's own sponsorships.
 */

export interface SponsorshipState {
  /** Who sponsors Pro now, once something has asked (`loadSponsorships`); empty until then */
  active: Sponsorship[];
  /** The dialog to show now, or null */
  notice: SponsorNotice | null;
}

/** One of the account's own sponsorships, as the backend's `mySponsorship` returns it. Times are epoch ms. */
export interface OwnSponsorship {
  id: string;
  endsAt: number;
  store: 'stripe' | 'google_play';
  autoRenewing: boolean;
  /** Whether everyone has Pro from it now */
  active: boolean;
  /** The name shown to everyone, or the one waiting or hidden */
  name: string | null;
  nameStatus: 'waiting' | 'approved' | 'hidden' | 'none';
  /** How many accounts said thanks */
  thanks: number;
}

/** The IDs of the sponsorships the dialog has shown in this browser */
const SHOWN_KEY = 'tabslite:sponsorsShown';
/** The most IDs remembered as shown */
const MAX_REMEMBERED = 50;
/** The most sponsorships read at once, which is all the rules allow */
const MAX_ACTIVE = 10;
/** How long they're used before they're read again, as a name may be approved or someone else sponsor Pro */
const KEEP_FOR_MS = 6 * 60 * 60 * 1000;
/** How long after failing to load them they're tried again */
const RETRY_AFTER_MS = 60 * 1000;

const store = createStore<SponsorshipState>({ active: [], notice: null });
let loadedAt = 0;
let failedAt = 0;
let loading: Promise<void> | null = null;
/** The account sponsored Pro has been asked for, so it's asked for once per visit */
let claimedFor: string | null = null;

function setState(change: Partial<SponsorshipState>) {
  store.set({ ...store.get(), ...change });
}

/** Who sponsors Pro and the dialog about it, re-rendering on changes */
export function useSponsorships(): SponsorshipState {
  return useStore(store);
}

/** Loads who sponsors Pro, unless it was loaded in the last few hours or just failed. Never throws. */
export function loadSponsorships(): Promise<void> {
  const now = Date.now();
  if (now - loadedAt < KEEP_FOR_MS || now - failedAt < RETRY_AFTER_MS) return Promise.resolve();
  loading ??= (async () => {
    try {
      const { docs } = await getDocs(query(collection(db, 'sponsorships'), where('proUntil', '>', Timestamp.now()), limit(MAX_ACTIVE)));
      loadedAt = Date.now();
      failedAt = 0;
      setState({ active: docs.map((d) => parseSponsorship(d.id, d.data())).filter((s): s is Sponsorship => s !== null) });
    } catch (e) {
      failedAt = Date.now();
      reportError(e, 'sponsorship.load');
    } finally {
      loading = null;
    }
  })();
  return loading;
}

function parseSponsorship(id: string, data: Record<string, unknown>): Sponsorship | null {
  const { name, endsAt, proUntil } = data;
  if (!(endsAt instanceof Timestamp) || !(proUntil instanceof Timestamp)) return null;
  return { id, name: typeof name === 'string' ? name : null, endsAt: endsAt.toDate(), proUntil: proUntil.toDate() };
}

function shownIds(): string[] {
  try {
    const saved: unknown = JSON.parse(localStorage.getItem(SHOWN_KEY) ?? '[]');
    return Array.isArray(saved) ? saved.filter((id): id is string => typeof id === 'string') : [];
  } catch {
    return [];
  }
}

/** The IDs shown while storage is disabled, so the dialog doesn't keep coming back during a visit */
let shownThisVisit: string[] = [];

/**
 * The user chose something that needs Pro: shows the dialog about who sponsors it, if that's why they have it. Not for
 * what goes on while they play (page turns, sync), which it would interrupt: that calls `proFeatureInUse`.
 */
export async function onProFeatureUsed(feature: ProFeature): Promise<void> {
  proFeatureInUse(feature);
  const uid = getAccount().user?.uid;
  // checked before anything is read, as most accounts with their own Pro never need it
  if (!uid || !getAccount().isPlus || store.get().notice || !needsNotice()) return;
  // an account's own sponsor is in its entitlement, so there's nothing to wait for
  if (!noticeFor(getAccount().entitlement, [], allShownIds())) await loadSponsorships();
  const account = getAccount();
  if (account.user?.uid !== uid || !account.isPlus || store.get().notice) return;
  const notice = noticeFor(account.entitlement, store.get().active, allShownIds());
  if (notice) show(notice);
}

/** Shows the dialog if an admin sponsors Pro for this account and it hasn't been shown */
function considerAccountNotice(): void {
  const { isPlus, plusKnown, entitlement } = getAccount();
  if (!isPlus || !plusKnown || store.get().notice) return;
  // without who sponsors everyone, only the account's own can be in it
  const notice = noticeFor(entitlement, [], allShownIds());
  if (notice) show(notice);
}

/** Shows the dialog, and counts that it was shown */
function show(notice: SponsorNotice): void {
  setState({ notice });
  countMetric('sponsor.notice_shown', { sponsors: notice.names.length });
}

/** The IDs of every sponsorship the dialog has shown, whether or not they could be saved */
const allShownIds = () => [...shownIds(), ...shownThisVisit];

/** Whether the account may need the dialog; `noticeFor` with a made-up sponsor, so there's one rule */
function needsNotice(): boolean {
  const soon = new Date(Date.now() + 1000);
  return noticeFor(getAccount().entitlement, [{ id: '', name: '-', endsAt: soon, proUntil: soon }], allShownIds()) !== null;
}

/** Closes the dialog, which isn't shown again until someone else sponsors Pro */
export function dismissSponsorNotice(): void {
  const notice = store.get().notice;
  if (!notice) return;
  shownThisVisit = [...shownThisVisit, ...notice.ids];
  try {
    const ids = [...new Set([...shownIds(), ...notice.ids])].slice(-MAX_REMEMBERED);
    localStorage.setItem(SHOWN_KEY, JSON.stringify(ids));
  } catch {
    // storage disabled: remembered for this visit
  }
  setState({ notice: null });
}

/** Closes the dialog and thanks everyone in it. The backend counts an account's thanks once. */
export async function thankSponsors(): Promise<void> {
  const notice = store.get().notice;
  const uid = getAccount().user?.uid;
  dismissSponsorNotice();
  if (!notice || !uid) return;
  countMetric('sponsor.thanked');
  try {
    const thanks = (id: string) => (notice.forAccount ? doc(db, 'accountSponsorships', uid, 'thanks', id) : doc(db, 'sponsorships', id, 'thanks', uid));
    await Promise.all(notice.ids.map((id) => setDoc(thanks(id), { uid, createdAt: serverTimestamp() })));
  } catch (e) {
    reportError(e, 'sponsorship.thank');
  }
}

/** Starts showing the dialog about Pro sponsored for one account, and asking for the Pro everyone has when an account made since it was paid for signs in */
export function startSponsorships(): void {
  let uid: string | null = null;
  subscribeAccount((account) => {
    const current = account.user?.uid ?? null;
    if (current !== uid) {
      uid = current;
      if (store.get().notice) setState({ notice: null }); // it was for the account that signed out
    }
    // an account that existed then has an entitlement from the sponsor, even once it has ended
    const hadPro = account.entitlement !== null && account.entitlement.hasSources !== false;
    if (current && account.plusKnown && !hadPro && claimedFor !== current) void claim(current);
    if (current) considerAccountNotice();
  });
}

async function claim(uid: string): Promise<void> {
  claimedFor = uid;
  await loadSponsorships();
  if (!store.get().active.length || getAccount().user?.uid !== uid) return;
  try {
    await callFunction('claimSponsoredPro');
    await refreshEntitlement();
  } catch (e) {
    // the backend goes through new accounts itself within the hour
    reportError(e, 'sponsorship.claim');
  }
}

/** The sponsorships the signed-in account paid for, newest first */
export async function fetchOwnSponsorships(): Promise<OwnSponsorship[]> {
  return (await callFunction<{ sponsorships: OwnSponsorship[] }>('mySponsorship')).sponsorships;
}
