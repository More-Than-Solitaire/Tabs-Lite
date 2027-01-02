import { and, collection, getDocs, limit, or, query, where, type Query, type QueryConstraint } from 'firebase/firestore/lite';
import { getAccount, subscribeAccount, whenAccountReady, whenPlusKnown, type AccountState } from '../account/account';
import { db } from '../firebase';
import { errorCode, OfflineError } from '../model/errors';
import { needsRefresh } from '../model/offline';
import { APPROVED, PENDING, PRIVATE, REJECTED, TAKEDOWN, toTab, UG_ID_PREFIX, type Tab } from '../model/tab';
import { deleteSavedTabs, deleteSavedTabsWithStatus, getSavedTabs, saveTabs } from '../store/offline';

export type { Tab };

/** Firestore rules only allow tab queries that filter on these statuses. */
export const READABLE_STATUSES: readonly Tab['status'][] = [APPROVED, PENDING];

/** Statuses only some accounts can read, so copies saved on this browser belong to the signed-in account. */
export const RESTRICTED_STATUSES: readonly Tab['status'][] = [PRIVATE, TAKEDOWN, REJECTED];

/** Statuses that can change without the tab being edited here, so a saved copy is checked with the server before it's shown. */
const RECHECKED_STATUSES: readonly Tab['status'][] = [PRIVATE, PENDING, TAKEDOWN, REJECTED];

export function normalizeTabId(tabId: string): string {
  return /^\d+$/.test(tabId) ? UG_ID_PREFIX + tabId : tabId;
}

/** Tabs already loaded by this page. Saved copies (IndexedDB) and Firestore come after it. */
const tabCache = new Map<string, Tab>();

/** A tab's song and artist, as lists show them */
export type TabNames = Pick<Tab, 'songName' | 'artistName'>;

/** The names of public tabs listed on this page (search results, versions), whose tabs may not be loaded */
const listedNames = new Map<string, TabNames>();

/** Remembers the names of the public tabs a list shows, so one opened from it can show them while it loads. */
export function rememberTabNames(tabIds: string[], { songName, artistName }: TabNames) {
  for (const id of tabIds) listedNames.set(normalizeTabId(id), { songName, artistName });
}

/** The song and artist of a tab this page has loaded or listed, or null if it hasn't. */
export function knownTabNames(tabId: string): TabNames | null {
  const id = normalizeTabId(tabId);
  return tabCache.get(id) ?? listedNames.get(id) ?? null;
}

/** How long a saved tab waits for the server to check it before it's shown anyway, in ms: a dead connection can take a minute to fail */
const RECHECK_TIMEOUT_MS = 4000;

/**
 * A tab by ID: from this page's cache, then the copy saved on this device, then Firestore. Every tab
 * downloaded is saved, like the app's local tab cache, so it opens offline next time. A saved private,
 * pending, taken-down or declined tab is checked with the server first when online (for a few seconds), since its
 * author can take away access, moderators can approve or decline it, and an admin may not be one any more.
 */
export async function fetchTab(tabId: string): Promise<Tab | null> {
  const id = normalizeTabId(tabId);
  const cached = tabCache.get(id);
  if (cached) return cached;
  const saved = (await getSavedTabs([id])).get(id);
  if (saved) {
    if (RECHECKED_STATUSES.includes(saved.tab.status) && navigator.onLine) {
      let timer: ReturnType<typeof setTimeout> | undefined;
      const timeout = new Promise<never>((_, reject) => (timer = setTimeout(() => reject(new Error('The server took too long')), RECHECK_TIMEOUT_MS)));
      try {
        // an answer that comes too late still updates or forgets the saved copy, for next time
        return (await Promise.race([download([id]), timeout])).get(id) ?? null;
      } catch (e) {
        console.warn("Couldn't check a tab's status, so showing the saved copy", e);
      } finally {
        clearTimeout(timer);
      }
    }
    tabCache.set(id, saved.tab);
    // content rarely changes, so show the saved copy now and refresh it for next time
    if (needsRefresh(saved.savedAt) && navigator.onLine) void download([id]).catch(() => {});
    return saved.tab;
  }
  return (await download([id])).get(id) ?? null;
}

/**
 * Downloads a tab again, e.g. after joining it or changing its status, and returns it, or null if it
 * doesn't exist or this account can't read it. Throws [OfflineError] when there's no connection.
 */
export async function refreshTab(tabId: string): Promise<Tab | null> {
  const id = normalizeTabId(tabId);
  tabCache.delete(id);
  return (await download([id])).get(id) ?? null;
}

/** Like [refreshTab], for several tabs at once. Tabs this account can't read are left out. */
export function refreshTabs(tabIds: string[]): Promise<Map<string, Tab>> {
  return download([...new Set(tabIds.map(normalizeTabId))]);
}

/** The most disjunctions Firestore allows in a query: the IDs asked for × the status branches. */
const MAX_DISJUNCTIONS = 30;
const MAX_IDS_PER_QUERY = Math.floor(MAX_DISJUNCTIONS / READABLE_STATUSES.length);
/** Signed in, there's one more branch: private and readable. */
const MAX_IDS_PER_SIGNED_IN_QUERY = Math.floor(MAX_DISJUNCTIONS / (READABLE_STATUSES.length + 1));
const MAX_IDS_PER_SINGLE_STATUS_QUERY = MAX_DISJUNCTIONS;
/** What only a tab's author can read (and admins, if it's taken down) */
const HIDDEN_STATUSES = [REJECTED, TAKEDOWN];
/** What admins can read of everyone's */
const ADMIN_STATUSES = [PRIVATE, TAKEDOWN];
const MAX_IDS_PER_HIDDEN_QUERY = Math.floor(MAX_DISJUNCTIONS / HIDDEN_STATUSES.length);

/** Adds a tab from a list to the caches, unless it's there already: the list may be older, from before it was rated. */
export function cacheListedTab(tab: Tab) {
  if (!tabCache.has(tab.id)) cacheTab(tab);
}

/** Adds a tab to the caches, e.g. one this browser just created. */
export function cacheTab(tab: Tab) {
  tabCache.set(tab.id, tab);
  void saveTabs([tab]);
}

/** The tabs among `tabIds` that are on this device, by ID. Nothing is downloaded. */
export async function fetchSavedTabs(tabIds: string[]): Promise<Map<string, Tab>> {
  const ids = [...new Set(tabIds.map(normalizeTabId))];
  (await getSavedTabs(ids.filter((id) => !tabCache.has(id)))).forEach(({ tab }, id) => tabCache.set(id, tab));
  return cachedTabs(ids);
}

/** The tabs among `ids` this page has loaded */
function cachedTabs(ids: string[]): Map<string, Tab> {
  const result = new Map<string, Tab>();
  for (const id of ids) {
    const tab = tabCache.get(id);
    if (tab) result.set(id, tab);
  }
  return result;
}

/**
 * Fetches several tabs, in batches. Tabs that don't exist are left out, and so are tabs that aren't
 * saved on this device while it's offline. If some have to be downloaded, `onSaved` first gets the others, which
 * a bad connection would otherwise keep waiting.
 */
export async function fetchTabs(tabIds: string[], onSaved?: (tabs: Map<string, Tab>) => void): Promise<Map<string, Tab>> {
  const ids = [...new Set(tabIds.map(normalizeTabId))];
  const saved = await fetchSavedTabs(ids);
  const missing = ids.filter((id) => !saved.has(id));
  if (missing.length > 0) onSaved?.(saved);
  try {
    await download(missing);
  } catch (e) {
    if (!(e instanceof OfflineError)) throw e;
  }
  return cachedTabs(ids);
}

function chunked(ids: string[], size: number): string[][] {
  const chunks: string[][] = [];
  for (let i = 0; i < ids.length; i += size) chunks.push(ids.slice(i, i + size));
  return chunks;
}

/**
 * Whether the signed-in query (public statuses OR private and readable) works here. It needs its
 * own rules and index; if Firestore turns it down, this page falls back to one query for public
 * tabs and another for private ones.
 */
let combinedQueryWorks = true;

/** How Firestore turns down a query the rules don't allow, or that has no index. */
const QUERY_REFUSED_CODES = ['permission-denied', 'failed-precondition'];

/** Downloads tabs from Firestore and saves them. Throws [OfflineError] when there's no connection. */
async function download(ids: string[]): Promise<Map<string, Tab>> {
  const result = new Map<string, Tab>();
  if (ids.length === 0) return result;
  if (!navigator.onLine) throw new OfflineError();
  try {
    const uid = (await whenAccountReady()).user?.uid;
    const tabs = uid ? await queryAsAccount(ids, uid) : await queryPublic(ids);
    tabs.forEach((tab) => result.set(tab.id, tab));
  } catch (e) {
    // the connection dropped part way through
    if (!navigator.onLine) throw new OfflineError();
    throw e;
  }
  await forgetUnreadable(ids.filter((id) => !result.has(id)));
  result.forEach((tab) => tabCache.set(tab.id, tab));
  await saveTabs([...result.values()]);
  return result;
}

async function runQueries(queries: Query[]): Promise<Tab[]> {
  const snapshots = await Promise.all(queries.map((q) => getDocs(q)));
  return snapshots.flatMap((snapshot) => snapshot.docs.map((d) => toTab(d.data(), d.id)));
}

const tabsCollection = () => collection(db, 'tabs');

function queryPublic(ids: string[]): Promise<Tab[]> {
  return runQueries(
    chunked(ids, MAX_IDS_PER_QUERY).map((chunk) =>
      chunk.length === 1
        ? query(tabsCollection(), where('status', 'in', READABLE_STATUSES), where('id', '==', chunk[0]), limit(1))
        : query(tabsCollection(), where('status', 'in', READABLE_STATUSES), where('id', 'in', chunk), limit(chunk.length)),
    ),
  );
}

/**
 * The tabs among `ids` that `uid` can read: public ones, private ones shared with them, and their own declined and
 * taken-down ones. For an admin, everyone's private and taken-down ones too.
 */
async function queryAsAccount(ids: string[], uid: string): Promise<Tab[]> {
  const missingFrom = (tabs: Tab[]) => ids.filter((id) => !tabs.some((tab) => tab.id === id));
  let tabs: Tab[] | null = null;
  if (combinedQueryWorks) {
    try {
      tabs = await runQueries(
        chunked(ids, MAX_IDS_PER_SIGNED_IN_QUERY).map((chunk) =>
          query(
            tabsCollection(),
            and(
              chunk.length === 1 ? where('id', '==', chunk[0]) : where('id', 'in', chunk),
              or(where('status', 'in', READABLE_STATUSES), and(where('status', '==', PRIVATE), where('readers', 'array-contains', uid))),
            ),
            limit(chunk.length),
          ),
        ),
      );
    } catch (e) {
      if (!QUERY_REFUSED_CODES.includes(errorCode(e) ?? '')) throw e;
      combinedQueryWorks = false;
      console.warn('The combined tab query was refused, so querying public and private tabs separately', e);
    }
  }
  if (!tabs) {
    tabs = await queryPublic(ids);
    tabs.push(...(await queryRestricted(missingFrom(tabs), [where('status', '==', PRIVATE), where('readers', 'array-contains', uid)], 'your private')));
  }
  // The rules keep a declined or taken-down tab readable by its author only, so no public status filter returns it.
  const hidden = [where('status', 'in', HIDDEN_STATUSES), where('contributor.user_id', '==', uid)];
  tabs.push(...(await queryRestricted(missingFrom(tabs), hidden, 'your declined and taken-down', MAX_IDS_PER_HIDDEN_QUERY)));
  const missing = missingFrom(tabs);
  if (missing.length > 0 && (await whenPlusKnown()).isAdmin) {
    tabs.push(...(await queryRestricted(missing, [where('status', 'in', ADMIN_STATUSES)], "others' private and taken-down", MAX_IDS_PER_HIDDEN_QUERY)));
  }
  return tabs;
}

/** The tabs among `ids` that match `filters`, which select restricted statuses, `idsPerQuery` at a time. A refusal leaves them not found. */
async function queryRestricted(ids: string[], filters: QueryConstraint[], what: string, idsPerQuery = MAX_IDS_PER_SINGLE_STATUS_QUERY): Promise<Tab[]> {
  if (ids.length === 0) return [];
  try {
    return await runQueries(chunked(ids, idsPerQuery).map((chunk) => query(tabsCollection(), ...filters, where('id', 'in', chunk), limit(chunk.length))));
  } catch (e) {
    if (!navigator.onLine) throw e;
    console.warn(`Couldn't check for ${what} tabs`, e);
    return [];
  }
}

/**
 * Forgets copies of private, pending, declined and taken-down tabs that the server no longer returns, because
 * the author took away this account's access (or deleted the tab) or moderators declined it, so they don't stay
 * readable here.
 */
async function forgetUnreadable(ids: string[]) {
  // without the session, the server doesn't return the account's private tabs
  if (ids.length === 0 || getAccount().restoreFailed) return;
  const saved = await getSavedTabs(ids);
  const gone = ids.filter((id) => [...RESTRICTED_STATUSES, PENDING].includes(tabCache.get(id)?.status ?? saved.get(id)?.tab.status ?? ''));
  gone.forEach((id) => tabCache.delete(id));
  await deleteSavedTabs(gone);
}

/** Who the private tabs saved on this browser belong to (a uid, or '' for nobody). */
const SAVED_FOR_KEY = 'tabslite:offlineTabsUid';

/**
 * Deletes saved private and taken-down tabs when the account signs out or another one signs in, so
 * the next person on this browser can't open them offline.
 */
export function startPrivateTabCleanup() {
  const check = (account: AccountState) => {
    if (!account.ready || account.restoreFailed) return;
    const uid = account.user?.uid ?? '';
    let previous: string | null = null;
    try {
      previous = localStorage.getItem(SAVED_FOR_KEY);
      localStorage.setItem(SAVED_FOR_KEY, uid);
    } catch {
      // storage disabled: clean up on every sign-out instead
      if (uid) return;
      previous = 'unknown';
    }
    if (previous === uid || previous === null) return;
    for (const [id, tab] of tabCache) if (RESTRICTED_STATUSES.includes(tab.status)) tabCache.delete(id);
    void deleteSavedTabsWithStatus(RESTRICTED_STATUSES);
  };
  subscribeAccount(check);
  check(getAccount());
}
