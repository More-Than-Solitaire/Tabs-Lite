import { and, collection, getDocs, limit, or, query, where, type DocumentData, type Query } from 'firebase/firestore/lite';
import { getAccount, subscribeAccount, whenAccountReady, type AccountState } from '../account/account';
import { db } from '../firebase';
import { needsRefresh } from '../model/offline';
import { PRIVATE } from '../model/sharing';
import { deleteSavedPrivateTabs, deleteSavedTabs, getSavedTabs, saveTabs } from '../store/offline';

/** A tab as stored in the Firestore `tabs` collection (subset of `TabRequestType`). */
export interface Tab {
  id: string;
  songId: string;
  songName: string;
  artistName: string;
  artistId: string;
  type: string;
  part: string;
  version: number;
  votes: number;
  rating: number;
  capo: number;
  tuning: string;
  tonality: string;
  difficulty: string;
  versionDescription: string;
  content: string;
  /** `approved`, `pending`, `private` (see model/sharing.ts) or `takedown`; blank on copies saved by older versions */
  status: string;
  /** Who can read a private tab, including its author */
  readers: string[];
  /** Playlists whose members can add themselves to a private tab */
  sharedVia: string[];
  /** The uid of the account that wrote it, or "0" for tabs without a signed-in author */
  contributorUid: string;
}

/** Firestore rules only allow tab queries that filter on these statuses. */
export const READABLE_STATUSES = ['approved', 'pending'];

/** Statuses only some accounts can read, so copies saved on this browser belong to the signed-in account. */
export const RESTRICTED_STATUSES = [PRIVATE, 'takedown'];

/** Prefix for tab IDs imported from ultimate-guitar.com. Old share links used the bare number. */
const UG_ID_PREFIX = '7567-';

export function normalizeTabId(tabId: string): string {
  return /^\d+$/.test(tabId) ? UG_ID_PREFIX + tabId : tabId;
}

/** Thrown when a tab isn't saved on this device and the browser is offline. */
export class OfflineError extends Error {
  constructor() {
    super("You're offline, and this isn't saved on this device.");
    this.name = 'OfflineError';
  }
}

/** Tabs already loaded by this page. Saved copies (IndexedDB) and Firestore come after it. */
const tabCache = new Map<string, Tab>();

/**
 * A tab by ID: from this page's cache, then the copy saved on this device, then Firestore. Every tab
 * downloaded is saved, like the app's local tab cache, so it opens offline next time. A saved private
 * tab is checked with the server first when online, since its author can take away access.
 */
export async function fetchTab(tabId: string): Promise<Tab | null> {
  const id = normalizeTabId(tabId);
  const cached = tabCache.get(id);
  if (cached) return cached;
  const saved = (await getSavedTabs([id])).get(id);
  if (saved) {
    if (saved.tab.status === PRIVATE && navigator.onLine) {
      try {
        return (await download([id])).get(id) ?? null;
      } catch (e) {
        console.warn("Couldn't check a private tab, so showing the saved copy", e);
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

/** Signed out: 2 statuses × 15 IDs, Firestore's limit of 30 disjunctions per query. */
const MAX_IDS_PER_QUERY = 15;
/** Signed in: 3 status branches (approved, pending, or private and readable) × 10 IDs. */
const MAX_IDS_PER_SIGNED_IN_QUERY = 10;
/** One status, so a query can hold 30 IDs. */
const MAX_OWN_IDS_PER_QUERY = 30;

/** Adds a tab to the caches, e.g. one this browser just created. */
export function cacheTab(tab: Tab) {
  tabCache.set(tab.id, tab);
  void saveTabs([tab]);
}

/**
 * Fetches several tabs, in batches. Tabs that don't exist are left out, and so are tabs that aren't
 * saved on this device while it's offline.
 */
export async function fetchTabs(tabIds: string[]): Promise<Map<string, Tab>> {
  const ids = [...new Set(tabIds.map(normalizeTabId))];
  const unsaved = ids.filter((id) => !tabCache.has(id));
  const saved = await getSavedTabs(unsaved);
  saved.forEach(({ tab }, id) => tabCache.set(id, tab));
  const missing = unsaved.filter((id) => !saved.has(id));
  try {
    await download(missing);
  } catch (e) {
    if (!(e instanceof OfflineError)) throw e;
  }
  const result = new Map<string, Tab>();
  for (const id of ids) {
    const tab = tabCache.get(id);
    if (tab) result.set(id, tab);
  }
  return result;
}

function chunked(ids: string[], size: number): string[][] {
  const chunks: string[][] = [];
  for (let i = 0; i < ids.length; i += size) chunks.push(ids.slice(i, i + size));
  return chunks;
}

/**
 * Whether the signed-in query (public statuses OR private and readable) works here. It needs the
 * rules and index that came with private tabs; if Firestore turns it down, this page falls back to
 * one query for public tabs and another for private ones.
 */
let combinedQueryWorks = true;

/** Downloads tabs from Firestore and saves them. Throws [OfflineError] when there's no connection. */
async function download(ids: string[]): Promise<Map<string, Tab>> {
  const result = new Map<string, Tab>();
  if (ids.length === 0) return result;
  if (!navigator.onLine) throw new OfflineError();
  const tabs = collection(db, 'tabs');
  const add = (docs: { data: () => DocumentData }[]) => docs.forEach((d) => result.set(String(d.data().id), toTab(d.data())));
  const run = (queries: Query[]) => Promise.all(queries.map(async (q) => add((await getDocs(q)).docs)));
  try {
    const uid = (await whenAccountReady()).user?.uid;
    let done = false;
    if (uid && combinedQueryWorks) {
      try {
        await run(
          chunked(ids, MAX_IDS_PER_SIGNED_IN_QUERY).map((chunk) =>
            query(
              tabs,
              and(
                chunk.length === 1 ? where('id', '==', chunk[0]) : where('id', 'in', chunk),
                or(where('status', 'in', READABLE_STATUSES), and(where('status', '==', PRIVATE), where('readers', 'array-contains', uid))),
              ),
            ),
          ),
        );
        done = true;
      } catch (e) {
        if (!navigator.onLine) throw e;
        combinedQueryWorks = false;
        result.clear();
        console.warn('The combined tab query failed, so querying public and private tabs separately', e);
      }
    }
    if (!done) {
      await run(
        chunked(ids, MAX_IDS_PER_QUERY).map((chunk) =>
          chunk.length === 1
            ? query(tabs, where('status', 'in', READABLE_STATUSES), where('id', '==', chunk[0]), limit(1))
            : query(tabs, where('status', 'in', READABLE_STATUSES), where('id', 'in', chunk)),
        ),
      );
      if (uid) (await downloadPrivate(ids.filter((id) => !result.has(id)), uid)).forEach((tab) => result.set(tab.id, tab));
    }
    if (uid) (await downloadOwnTakenDown(ids.filter((id) => !result.has(id)), uid)).forEach((tab) => result.set(tab.id, tab));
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

/** Private tabs among `ids` that `uid` can read, for when the combined query isn't available. */
async function downloadPrivate(ids: string[], uid: string): Promise<Tab[]> {
  return downloadRestricted(ids, () => [where('status', '==', PRIVATE), where('readers', 'array-contains', uid)], 'private');
}

/**
 * The signed-in user's own tabs among `ids` that were taken down after a copyright notice (status
 * `takedown`). The Firestore rules keep those readable by their author only, as private tabs, so
 * the public status filter never returns them.
 */
async function downloadOwnTakenDown(ids: string[], uid: string): Promise<Tab[]> {
  return downloadRestricted(ids, () => [where('status', '==', 'takedown'), where('contributor.user_id', '==', uid)], 'taken-down');
}

async function downloadRestricted(ids: string[], filters: () => ReturnType<typeof where>[], what: string): Promise<Tab[]> {
  if (ids.length === 0) return [];
  const tabs: Tab[] = [];
  try {
    for (const chunk of chunked(ids, MAX_OWN_IDS_PER_QUERY)) {
      const snapshot = await getDocs(query(collection(db, 'tabs'), ...filters(), where('id', 'in', chunk)));
      snapshot.docs.forEach((d) => tabs.push(toTab(d.data())));
    }
  } catch (e) {
    // denied until the rules that allow this are live; missing tabs are shown as not found
    if (!navigator.onLine) throw e;
    console.warn(`Couldn't check for your ${what} tabs`, e);
  }
  return tabs;
}

/**
 * Forgets copies of private and taken-down tabs that the server no longer returns, because the
 * author took away this account's access (or deleted the tab), so they don't stay readable here.
 */
async function forgetUnreadable(ids: string[]) {
  if (ids.length === 0) return;
  const saved = await getSavedTabs(ids);
  const gone = ids.filter((id) => RESTRICTED_STATUSES.includes(tabCache.get(id)?.status ?? saved.get(id)?.tab.status ?? ''));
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
    if (!account.ready) return;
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
    void deleteSavedPrivateTabs(RESTRICTED_STATUSES);
  };
  subscribeAccount(check);
  check(getAccount());
}

export function toTab(d: DocumentData): Tab {
  return {
    id: str(d.id),
    songId: str(d.song_id),
    songName: str(d.song_name),
    artistName: str(d.artist_name),
    artistId: str(d.artist_id),
    type: str(d.type),
    part: str(d.part),
    version: num(d.version),
    votes: num(d.votes),
    rating: num(d.rating),
    capo: num(d.capo),
    tuning: str(d.tuning),
    tonality: str(d.tonality_name),
    difficulty: str(d.difficulty),
    versionDescription: str(d.version_description),
    content: str(d.content),
    status: str(d.status),
    readers: strings(d.readers),
    sharedVia: strings(d.shared_via),
    contributorUid: str((d.contributor as DocumentData | undefined)?.user_id),
  };
}

/** A tab saved by an older version of this page, with the fields added since filled in. */
export function withDefaults(tab: Partial<Tab> & Pick<Tab, 'id'>): Tab {
  return { ...toTab({}), ...tab };
}

const str = (v: unknown): string => (typeof v === 'string' ? v : '');
const num = (v: unknown): number => (typeof v === 'number' ? v : Number(v) || 0);
const strings = (v: unknown): string[] => (Array.isArray(v) ? v.filter((x): x is string => typeof x === 'string') : []);
