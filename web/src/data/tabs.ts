import { collection, getDocs, limit, query, where, type DocumentData } from 'firebase/firestore/lite';
import { db } from '../firebase';
import { needsRefresh } from '../model/offline';
import { keepSavedContent, TAKEDOWN_STATUS } from '../model/versions';
import { getSavedTabs, saveTabs } from '../store/offline';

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
  /** `approved`, `pending`, or [TAKEDOWN_STATUS] for a tab taken down for legal reasons (whose content is empty). */
  status: string;
  content: string;
}

/** Firestore rules only allow tab queries that filter on these statuses. Taken-down tabs are readable, without content. */
export const READABLE_STATUSES = ['approved', 'pending', TAKEDOWN_STATUS];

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
 * downloaded is saved, like the app's local tab cache, so it opens offline next time.
 */
export async function fetchTab(tabId: string): Promise<Tab | null> {
  const id = normalizeTabId(tabId);
  const cached = tabCache.get(id);
  if (cached) return cached;
  const saved = (await getSavedTabs([id])).get(id);
  if (saved) {
    tabCache.set(id, saved.tab);
    // content rarely changes, so show the saved copy now and refresh it for next time
    if (needsRefresh(saved.savedAt) && navigator.onLine) void download([id]).catch(() => {});
    return saved.tab;
  }
  return (await download([id])).get(id) ?? null;
}

/** Firestore allows 30 disjunctions per query: 3 statuses × 10 IDs. */
const MAX_IDS_PER_QUERY = 10;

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

/** Downloads tabs from Firestore and saves them. Throws [OfflineError] when there's no connection. */
async function download(ids: string[]): Promise<Map<string, Tab>> {
  const result = new Map<string, Tab>();
  if (ids.length === 0) return result;
  if (!navigator.onLine) throw new OfflineError();
  const chunks: string[][] = [];
  for (let i = 0; i < ids.length; i += MAX_IDS_PER_QUERY) chunks.push(ids.slice(i, i + MAX_IDS_PER_QUERY));
  try {
    await Promise.all(
      chunks.map(async (chunk) => {
        const q =
          chunk.length === 1
            ? query(collection(db, 'tabs'), where('status', 'in', READABLE_STATUSES), where('id', '==', chunk[0]), limit(1))
            : query(collection(db, 'tabs'), where('status', 'in', READABLE_STATUSES), where('id', 'in', chunk));
        const snapshot = await getDocs(q);
        snapshot.docs.forEach((d) => result.set(String(d.data().id), toTab(d.data())));
      }),
    );
  } catch (e) {
    // the connection dropped part way through
    if (!navigator.onLine) throw new OfflineError();
    throw e;
  }
  // a tab taken down since it was saved comes without content: keep showing the saved copy
  const takenDown = [...result.values()].filter((tab) => tab.status === TAKEDOWN_STATUS && tab.content.trim() === '').map((tab) => tab.id);
  if (takenDown.length) {
    const saved = await getSavedTabs(takenDown);
    for (const id of takenDown) result.set(id, keepSavedContent(result.get(id)!, tabCache.get(id) ?? saved.get(id)?.tab));
  }
  result.forEach((tab) => tabCache.set(tab.id, tab));
  // a taken-down tab with nothing saved has nothing worth saving
  await saveTabs([...result.values()].filter((tab) => tab.content.trim() !== ''));
  return result;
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
    status: str(d.status),
    content: str(d.content),
  };
}

const str = (v: unknown): string => (typeof v === 'string' ? v : '');
const num = (v: unknown): number => (typeof v === 'number' ? v : Number(v) || 0);
