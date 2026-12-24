import { doc, getDoc } from 'firebase/firestore/lite';
import { useEffect, useState } from 'preact/hooks';
import { getAccount, loadAuth, subscribeAccount } from '../account/account';
import { db } from '../firebase';
import type { TabFixFields } from '../model/newTab';
import { ownFixOf, type OwnFix } from '../model/ownFix';
import { parseFix } from '../model/reviewResponse';
import type { Tab } from '../model/tab';
import { refreshReviewResponses, useReviewResponses } from './reviewResponses';
import { refreshTab } from './tabs';

/** The account's fixes waiting for review, as last seen, so tabs show them at once and offline */
const KEY = 'tabslite:suggestedFixes';

interface Stored {
  uid: string;
  /** By tab ID */
  fixes: Record<string, TabFixFields>;
}

const listeners = new Set<() => void>();
/** What's stored when the browser won't store it, for this page only */
let unstored: Stored | null = null;

function load(): Stored {
  const uid = getAccount().user?.uid ?? '';
  let stored = unstored;
  try {
    stored ??= JSON.parse(localStorage.getItem(KEY) ?? 'null') as Stored | null;
  } catch {
    // storage disabled
  }
  return stored && uid && stored.uid === uid ? stored : { uid, fixes: {} };
}

function save(next: Stored) {
  try {
    localStorage.setItem(KEY, JSON.stringify(next));
    unstored = null;
  } catch {
    unstored = next;
  }
  listeners.forEach((l) => l());
}

const pendingFix = (tabId: string): TabFixFields | null => load().fixes[tabId] ?? null;

/** Shows the tab with `fix`, which the signed-in user just submitted. */
export function rememberPendingFix(tabId: string, fix: TabFixFields) {
  const { uid, fixes } = load();
  if (uid) save({ uid, fixes: { ...fixes, [tabId]: fix } });
}

/** Shows the tab without the user's fix, which was reviewed or published. */
export function forgetPendingFix(tabId: string) {
  const { uid, fixes } = load();
  const { [tabId]: _, ...others } = fixes;
  if (uid) save({ uid, fixes: others });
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
  const [pending, setPending] = useState(() => pendingFix(tabId));
  useEffect(() => {
    const update = () => setPending(pendingFix(tabId));
    update();
    listeners.add(update);
    const unsubscribe = subscribeAccount(update);
    let cancelled = false;
    if (uid && navigator.onLine) {
      refreshPendingFix(tabId).then(
        (tab) => tab && !cancelled && onTabChange(tab),
        (e: unknown) => console.warn("Couldn't check for your fix to this tab", e),
      );
    }
    return () => {
      cancelled = true;
      listeners.delete(update);
      unsubscribe();
    };
  }, [tabId, uid]);
  const answer = useReviewResponses().find((r) => r.tabId === tabId);
  return ownFixOf(uid ? pending : null, answer);
}
