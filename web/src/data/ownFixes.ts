import { doc, getDoc } from 'firebase/firestore/lite';
import { useEffect } from 'preact/hooks';
import { getAccount, loadAuth } from '../account/account';
import { db } from '../firebase';
import type { TabFixFields } from '../model/newTab';
import { ownFixOf, type OwnFix } from '../model/ownFix';
import { isObject } from '../model/parse';
import { parseFix } from '../model/reviewResponse';
import type { Tab } from '../model/tab';
import { stored } from '../store/stored';
import { refreshReviewResponses, useReviewResponses } from './reviewResponses';
import { refreshTab } from './tabs';

/** The fixes the account `uid` suggested; a blank `uid` is nobody's */
interface SuggestedFixes {
  uid: string;
  /** By tab ID */
  fixes: Record<string, TabFixFields>;
}

const NONE: SuggestedFixes = { uid: '', fixes: {} };
/** The account's fixes waiting for review, as last seen, so tabs show them at once and offline */
const suggested = stored('tabslite:suggestedFixes', (value) => (isObject(value) && isObject(value.fixes) ? (value as unknown as SuggestedFixes) : NONE), () => NONE);

/** Those of `all` that `uid` suggested, by tab ID: they may be from an account that was signed in before. */
const fixesOf = (all: SuggestedFixes, uid: string | null | undefined): Record<string, TabFixFields> => (uid && all.uid === uid ? all.fixes : {});

const pendingFix = (tabId: string): TabFixFields | null => fixesOf(suggested.get(), getAccount().user?.uid)[tabId] ?? null;

/** Shows the tab with `fix`, which the signed-in user just submitted. */
export function rememberPendingFix(tabId: string, fix: TabFixFields) {
  const uid = getAccount().user?.uid;
  if (uid) suggested.update((all) => ({ uid, fixes: { ...fixesOf(all, uid), [tabId]: fix } }));
}

/** Shows the tab without the user's fix, which was reviewed or published. */
export function forgetPendingFix(tabId: string) {
  const uid = getAccount().user?.uid;
  if (!uid) return;
  suggested.update((all) => {
    const { [tabId]: _, ...fixes } = fixesOf(all, uid);
    return { uid, fixes };
  });
}

/** The signed-in user's fix to the tab with `tabId` that's waiting for review, or null if there isn't one. */
export async function fetchMyTabFix(tabId: string): Promise<TabFixFields | null> {
  const uid = getAccount().user?.uid;
  if (!uid) return null;
  await loadAuth();
  const snapshot = await getDoc(doc(db, 'tabs', tabId, 'edits', uid));
  return snapshot.exists() ? parseFix(snapshot.data()) : null;
}

/**
 * Checks whether the user's fix to the tab still waits for review. If it was reviewed since, fetches the moderators'
 * answer and the tab before forgetting it, so an approved fix doesn't vanish from the tab, and returns the tab as it is now.
 */
export async function refreshPendingFix(tabId: string): Promise<Tab | null> {
  const uid = getAccount().user?.uid;
  if (!uid) return null;
  const known = JSON.stringify(pendingFix(tabId));
  const fix = await fetchMyTabFix(tabId);
  if (getAccount().user?.uid !== uid) return null;
  if (fix) {
    if (JSON.stringify(fix) !== known) rememberPendingFix(tabId, fix);
    return null;
  }
  if (known === 'null') return null;
  await refreshReviewResponses();
  const tab = await refreshTab(tabId);
  // unless another was submitted meanwhile
  if (JSON.stringify(pendingFix(tabId)) === known) forgetPendingFix(tabId);
  return tab;
}

/** The signed-in user's own fix to the tab, to show it with, or null. `onTabChange` gets the tab again if the fix turns out to have been reviewed. */
export function useOwnFix(tabId: string, uid: string | null, onTabChange: (tab: Tab) => void): OwnFix | null {
  const pending = fixesOf(suggested.use(), uid)[tabId] ?? null;
  useEffect(() => {
    let cancelled = false;
    if (uid && navigator.onLine) {
      refreshPendingFix(tabId).then(
        (tab) => tab && !cancelled && onTabChange(tab),
        (e: unknown) => console.warn("Couldn't check for your fix to this tab", e),
      );
    }
    return () => {
      cancelled = true;
    };
  }, [tabId, uid]);
  const answer = useReviewResponses().find((r) => r.tabId === tabId);
  return ownFixOf(pending, answer);
}
