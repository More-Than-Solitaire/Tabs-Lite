import { collectionGroup, deleteDoc, doc, getDocs, limit, query, Timestamp, updateDoc, where } from 'firebase/firestore/lite';
import { useEffect, useState } from 'preact/hooks';
import { getAccount, loadAuth, subscribeAccount } from '../account/account';
import { db } from '../firebase';
import { latestFirst, parseReviewResponse, type ReviewResponse } from '../model/reviewResponse';
import { reportError } from '../sentry';
import { refreshTabs } from './tabs';

/** The account's answers as last fetched, so a new page needn't fetch them again within [REFRESH_AFTER_MS] */
const KEY = 'tabslite:reviewResponses';
/** Moderators review daily, so hourly is soon enough, and each fetch is a billed read */
const REFRESH_AFTER_MS = 60 * 60 * 1000;
/** The most answers fetched; there's one per tab the user hasn't finished with, so far fewer in practice */
const MAX_RESPONSES = 50;

interface Stored {
  uid: string;
  fetchedAt: number;
  responses: ReviewResponse[];
}

const NOBODY: Stored = { uid: '', fetchedAt: 0, responses: [] };
let stored: Stored | null = null;
let fetching = false;
/** Goes up when the user is done with an answer, so a fetch that read it just before doesn't bring it back */
let changes = 0;
const listeners = new Set<() => void>();

function load(): Stored {
  if (stored) return stored;
  try {
    stored = JSON.parse(localStorage.getItem(KEY) ?? 'null') ?? NOBODY;
  } catch {
    stored = NOBODY;
  }
  return stored!;
}

function save(next: Stored) {
  stored = next;
  try {
    if (next.uid) localStorage.setItem(KEY, JSON.stringify(next));
    else localStorage.removeItem(KEY);
  } catch {
    // storage full or disabled: they're fetched again by the next page
  }
  listeners.forEach((l) => l());
}

/** Everything stored about the signed-in user's tabs and fixes, latest first, with those a person still has to decide about. */
function getStored(): ReviewResponse[] {
  const { uid, responses } = load();
  return uid && uid === getAccount().user?.uid ? responses : [];
}

const isAnswer = (r: ReviewResponse) => !r.isEscalated;

/** What moderators answered the signed-in user about their tabs and fixes, latest first; empty when signed out. */
export const getReviewResponses = (): ReviewResponse[] => getStored().filter(isAnswer);

/** [getStored], re-rendering when they change. */
function useStored(): ReviewResponse[] {
  const [responses, setResponses] = useState(getStored);
  useEffect(() => {
    const update = () => setResponses(getStored());
    update();
    listeners.add(update);
    const unsubscribe = subscribeAccount(update);
    return () => {
      listeners.delete(update);
      unsubscribe();
    };
  }, []);
  return responses;
}

/** [getReviewResponses], re-rendering when they change. */
export const useReviewResponses = (): ReviewResponse[] => useStored().filter(isAnswer);

/** Whether a person still has to decide about the user's own tab with `tabId`, or about their fix to it if `isFix`, so its review takes longer than normal. */
export const useIsEscalated = (tabId: string, isFix: boolean): boolean =>
  useStored().some((r) => r.tabId === tabId && r.isEscalated && r.isFix === isFix);

/** Those of [useReviewResponses] the user hasn't seen. */
export const useNewResponses = (): ReviewResponse[] => useReviewResponses().filter((r) => !r.isRead);

/**
 * Where the moderators' answer about the user's own tab is, or about the fix `fixUid` suggested to it, for deleting it in
 * the batch that submits again.
 */
export const reviewResponseDoc = (tabId: string, fixUid?: string) => doc(db, 'tabs', tabId, 'responses', fixUid ?? 'author');

/** Fetches the answers now, for a tab or fix that turns out to have been reviewed since the last time. */
export const refreshReviewResponses = (): Promise<void> => refresh(true);

/** Fetches the answers if they weren't in the last hour (or always, if `force`), and the tabs of new ones, whose status has changed. */
async function refresh(force = false): Promise<void> {
  const uid = getAccount().user?.uid;
  if (!uid || fetching || !navigator.onLine) return;
  const before = load();
  const known = before.uid === uid ? before.responses : [];
  if (!force && before.uid === uid && Date.now() - before.fetchedAt < REFRESH_AFTER_MS) return;
  fetching = true;
  try {
    await loadAuth();
    const changesBefore = changes;
    const found = await getDocs(query(collectionGroup(db, 'responses'), where('uid', '==', uid), limit(MAX_RESPONSES)));
    const responses = latestFirst(
      found.docs.map((d) => {
        const data = d.data();
        return parseReviewResponse(data, data.reviewed_at instanceof Timestamp ? data.reviewed_at.toMillis() : 0);
      }),
    );
    // an escalated tab hasn't changed, and still waits for review
    const changed = responses.filter((r) => isAnswer(r) && known.find((k) => k.tabId === r.tabId)?.reviewedAt !== r.reviewedAt);
    if (changed.length > 0) await refreshTabs(changed.map((r) => r.tabId));
    // someone else signed in, or an answer was seen meanwhile: the next check fetches them again
    if (getAccount().user?.uid !== uid || changes !== changesBefore) return;
    save({ uid, fetchedAt: Date.now(), responses });
  } catch (e) {
    if (navigator.onLine) reportError(e, 'review.refresh');
  } finally {
    fetching = false;
  }
}

/** Keeps the answers up to date while someone is signed in, and forgets them when they sign out. */
export function startReviewResponses() {
  const check = () => {
    const { ready, restoreFailed, user } = getAccount();
    if (!ready || restoreFailed) return;
    if (!user) {
      if (load().uid) save(NOBODY);
      return;
    }
    void refresh();
  };
  subscribeAccount(check);
  check();
  document.addEventListener('visibilitychange', () => document.visibilityState === 'visible' && check());
}

/** Drops the answer about the tab from this page, once it's deleted from the server or about to be. */
export function forgetReviewResponse(tabId: string) {
  changes++;
  const current = load();
  if (current.responses.some((r) => r.tabId === tabId)) save({ ...current, responses: current.responses.filter((r) => r.tabId !== tabId) });
}

/** Runs `write` for an answer; if it fails, the next fetch shows the answer as it was. */
async function send(write: (uid: string) => Promise<void>) {
  const uid = getAccount().user?.uid;
  if (!uid) return;
  try {
    await loadAuth();
    await write(uid);
  } catch (e) {
    if (navigator.onLine) reportError(e, 'review.update');
  }
}

/** Forgets the answer about the user's fix to the tab, and with it a declined fix. */
export const discardFixResponse = (tabId: string) => discard(tabId, true);

/** Forgets the answer about the user's own tab, or their fix to it if `isFix`. */
function discard(tabId: string, isFix: boolean) {
  forgetReviewResponse(tabId);
  void send((uid) => deleteDoc(reviewResponseDoc(tabId, isFix ? uid : undefined)));
}

/** The user has seen `response`: an approval is done with, and a declined tab or fix stays until they submit it again or discard it. */
export function markResponseSeen(response: ReviewResponse) {
  if (response.isRead) return;
  if (response.isApproved) {
    discard(response.tabId, response.isFix);
    return;
  }
  changes++;
  const current = load();
  save({ ...current, responses: current.responses.map((r) => (r.tabId === response.tabId ? { ...r, isRead: true } : r)) });
  void send((uid) => updateDoc(reviewResponseDoc(response.tabId, response.isFix ? uid : undefined), { read: true }));
}
