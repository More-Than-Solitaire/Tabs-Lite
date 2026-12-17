/**
 * Tabs and chord shapes saved in IndexedDB so they open without a connection. Every function fails
 * soft: if IndexedDB is unavailable (some private windows, tests), nothing is saved and reads find
 * nothing, so callers fall back to the network.
 */
import type { ChordShape } from '../model/chordDiagram';
import type { SavedTabInfo } from '../model/offline';
import { withDefaults, type Tab } from '../model/tab';

interface SavedTab {
  id: string;
  tab: Tab;
  /** When the content was downloaded (epoch milliseconds). */
  savedAt: number;
  /** When the tab was last opened or listed. */
  usedAt: number;
}

const DB_NAME = 'tabslite-offline';
const TABS = 'tabs';
const CHORDS = 'chords';

let opening: Promise<IDBDatabase | null> | null = null;

function openDb(): Promise<IDBDatabase | null> {
  if (!opening) {
    opening = new Promise((resolve) => {
      if (typeof indexedDB === 'undefined') return resolve(null);
      const request = indexedDB.open(DB_NAME, 1);
      request.onupgradeneeded = () => {
        request.result.createObjectStore(TABS, { keyPath: 'id' });
        request.result.createObjectStore(CHORDS);
      };
      request.onsuccess = () => resolve(request.result);
      request.onerror = () => resolve(null);
      request.onblocked = () => resolve(null);
    });
  }
  return opening;
}

/** Runs [work] in one transaction and resolves with its result once the transaction commits. */
async function transaction<T>(
  store: string,
  mode: IDBTransactionMode,
  work: (store: IDBObjectStore) => IDBRequest<T> | void,
): Promise<T | undefined> {
  const db = await openDb();
  if (!db) return undefined;
  return new Promise((resolve) => {
    try {
      const tx = db.transaction(store, mode);
      const request = work(tx.objectStore(store));
      tx.oncomplete = () => resolve(request ? request.result : undefined);
      tx.onerror = () => resolve(undefined);
      tx.onabort = () => resolve(undefined);
    } catch {
      resolve(undefined);
    }
  });
}

/** Saved copies of these tabs, keyed by ID. Marks them as just used. */
export async function getSavedTabs(ids: string[], now = Date.now()): Promise<Map<string, SavedTab>> {
  const found = new Map<string, SavedTab>();
  if (ids.length === 0) return found;
  await transaction(TABS, 'readwrite', (store) => {
    for (const id of ids) {
      const request = store.get(id) as IDBRequest<SavedTab | undefined>;
      request.onsuccess = () => {
        const saved = request.result;
        if (!saved) return;
        found.set(id, { ...saved, tab: withDefaults(saved.tab) });
        store.put({ ...saved, usedAt: now });
      };
    }
  });
  return found;
}

export async function saveTabs(tabs: Tab[], now = Date.now()): Promise<void> {
  if (tabs.length === 0) return;
  await transaction(TABS, 'readwrite', (store) => {
    for (const tab of tabs) store.put({ id: tab.id, tab, savedAt: now, usedAt: now } satisfies SavedTab);
  });
}

/** The saved tabs that pass `test`, read without marking them as used. */
export async function findSavedTabs(test: (tab: Tab) => boolean): Promise<Tab[]> {
  const found: Tab[] = [];
  await transaction(TABS, 'readonly', (store) => {
    const request = store.openCursor();
    request.onsuccess = () => {
      const cursor = request.result;
      if (!cursor) return;
      const tab = withDefaults((cursor.value as SavedTab).tab);
      if (test(tab)) found.push(tab);
      cursor.continue();
    };
  });
  return found;
}

/** ID and last use of every saved tab, without loading their content. */
export async function savedTabInfo(): Promise<SavedTabInfo[]> {
  const info: SavedTabInfo[] = [];
  await transaction(TABS, 'readonly', (store) => {
    const request = store.openCursor();
    request.onsuccess = () => {
      const cursor = request.result;
      if (!cursor) return;
      const saved = cursor.value as SavedTab;
      info.push({ id: saved.id, usedAt: saved.usedAt });
      cursor.continue();
    };
  });
  return info;
}

export async function deleteSavedTabs(ids: string[]): Promise<void> {
  if (ids.length === 0) return;
  await transaction(TABS, 'readwrite', (store) => {
    for (const id of ids) store.delete(id);
  });
}

/** Deletes every saved tab with one of these statuses, e.g. private tabs when the account signs out. */
export async function deleteSavedTabsWithStatus(statuses: readonly Tab['status'][]): Promise<void> {
  await transaction(TABS, 'readwrite', (store) => {
    const request = store.openCursor();
    request.onsuccess = () => {
      const cursor = request.result;
      if (!cursor) return;
      if (statuses.includes((cursor.value as SavedTab).tab?.status)) cursor.delete();
      cursor.continue();
    };
  });
}

export async function getSavedChordShapes(key: string): Promise<ChordShape[] | undefined> {
  return transaction(CHORDS, 'readonly', (store) => store.get(key) as IDBRequest<ChordShape[] | undefined>);
}

export async function saveChordShapes(key: string, shapes: ChordShape[]): Promise<void> {
  await transaction(CHORDS, 'readwrite', (store) => {
    store.put(shapes, key);
  });
}

/**
 * Keys of every saved chord (see `chordKey` in data/chords.ts). Chords the server had no shapes for
 * used to be saved too, with none; they're left out, since it may have them now.
 */
export async function savedChordKeys(): Promise<Set<string>> {
  const keys = (await transaction(CHORDS, 'readonly', (store) => store.getAllKeys())) ?? [];
  const shapes = (await transaction(CHORDS, 'readonly', (store) => store.getAll() as IDBRequest<ChordShape[][]>)) ?? [];
  // both are in key order
  return new Set(keys.filter((_, i) => shapes[i]?.length !== 0).map(String));
}
