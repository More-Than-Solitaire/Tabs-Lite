import { collection, getDocs, limit, query, where, type DocumentData } from 'firebase/firestore/lite';
import { db } from '../firebase';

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
  contributor: string;
  content: string;
}

/** Firestore rules only allow tab queries that filter on these statuses. */
export const READABLE_STATUSES = ['approved', 'pending'];

/** Prefix for tab IDs imported from ultimate-guitar.com. Old share links used the bare number. */
const UG_ID_PREFIX = '7567-';

export function normalizeTabId(tabId: string): string {
  return /^\d+$/.test(tabId) ? UG_ID_PREFIX + tabId : tabId;
}

export async function fetchTab(tabId: string): Promise<Tab | null> {
  const q = query(
    collection(db, 'tabs'),
    where('status', 'in', READABLE_STATUSES),
    where('id', '==', normalizeTabId(tabId)),
    limit(1),
  );
  const cached = tabCache.get(normalizeTabId(tabId));
  if (cached) return cached;
  const snapshot = await getDocs(q);
  if (snapshot.empty) return null;
  const tab = toTab(snapshot.docs[0].data());
  tabCache.set(tab.id, tab);
  return tab;
}

/** Firestore allows 30 disjunctions per query: 2 statuses × 15 IDs. */
const MAX_IDS_PER_QUERY = 15;
const tabCache = new Map<string, Tab>();

/** Adds a tab to the page-lifetime cache, e.g. one this browser just created. */
export function cacheTab(tab: Tab) {
  tabCache.set(tab.id, tab);
}

/**
 * Fetches several tabs, in batches. Tabs that don't exist are left out. Results are cached for the
 * page's lifetime, since playlists ask for the same tabs again and again.
 */
export async function fetchTabs(tabIds: string[]): Promise<Map<string, Tab>> {
  const ids = [...new Set(tabIds.map(normalizeTabId))];
  const missing = ids.filter((id) => !tabCache.has(id));
  const chunks: string[][] = [];
  for (let i = 0; i < missing.length; i += MAX_IDS_PER_QUERY) chunks.push(missing.slice(i, i + MAX_IDS_PER_QUERY));
  await Promise.all(
    chunks.map(async (chunk) => {
      const q = query(collection(db, 'tabs'), where('status', 'in', READABLE_STATUSES), where('id', 'in', chunk));
      const snapshot = await getDocs(q);
      snapshot.docs.forEach((d) => {
        const tab = toTab(d.data());
        tabCache.set(tab.id, tab);
      });
    }),
  );
  const result = new Map<string, Tab>();
  for (const id of ids) {
    const tab = tabCache.get(id);
    if (tab) result.set(id, tab);
  }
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
    contributor: str(d.contributor?.username),
    content: str(d.content),
  };
}

const str = (v: unknown): string => (typeof v === 'string' ? v : '');
const num = (v: unknown): number => (typeof v === 'number' ? v : Number(v) || 0);
