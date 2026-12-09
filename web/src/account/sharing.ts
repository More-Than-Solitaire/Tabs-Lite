import { useEffect, useState } from 'preact/hooks';
import { collection, doc, getDoc, getDocs, query, serverTimestamp, setDoc, updateDoc, where } from 'firebase/firestore/lite';
import { fetchTabs, normalizeTabId } from '../data/tabs';
import { db } from '../firebase';
import { FAVORITES_ID, getPlaylist } from '../model/playlists';
import { contentOf } from '../model/playlistSync';
import { isPlaylistId, LINK, namesOf, playlistDocument, PLAYLISTS, PRIVATE, type Names } from '../model/remotePlaylists';
import { shareLink } from '../model/sharedPlaylist';
import { getLibrary } from '../store/library';
import { getAccount, subscribeAccount } from './account';

/**
 * Shares Pro subscribers' playlists with a link, like the app's PlaylistSharing: sharing sets the
 * visibility of the playlist's synced document (`playlists/{id}`) to `link`, so the link always
 * shows the current playlist. The account's shared playlists are found by querying for its
 * `ownerUid`, so the web and the app see the same ones. Favorites can't be shared.
 */

export class ShareError extends Error {}

let shared = new Set<string>();
let loadedFor: string | null = null;
const listeners = new Set<(ids: Set<string>) => void>();

function setShared(next: Set<string>) {
  shared = next;
  listeners.forEach((l) => l(next));
}

export function startSharing() {
  subscribeAccount((account) => {
    const uid = account.user?.uid ?? null;
    if (uid !== loadedFor) {
      loadedFor = null;
      setShared(new Set());
      if (uid) void refreshShares().catch((e) => console.warn("Couldn't load shared playlists", e));
    }
  });
}

/** Reloads which of the signed-in account's playlists are shared. */
export async function refreshShares(): Promise<Set<string>> {
  const uid = getAccount().user?.uid;
  if (!uid) return new Set();
  const snapshot = await getDocs(query(collection(db, PLAYLISTS), where('ownerUid', '==', uid), where('visibility', '==', LINK)));
  if (getAccount().user?.uid !== uid) return new Set();
  const next = new Set(snapshot.docs.map((d) => d.id));
  loadedFor = uid;
  setShared(next);
  return next;
}

/** The link a playlist is shared at, or null if it isn't shared. */
export function useShareLink(id: string): string | null {
  const find = (ids: Set<string>) => (ids.has(id) ? shareLink(id) : null);
  const [link, setLink] = useState(() => find(shared));
  useEffect(() => {
    setLink(find(shared));
    const listener = (ids: Set<string>) => setLink(find(ids));
    listeners.add(listener);
    return () => void listeners.delete(listener);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [id]);
  return link;
}

async function loadNames(tabIds: string[]): Promise<Names> {
  const names: Names = new Map();
  if (!tabIds.length) return names;
  try {
    const tabs = await fetchTabs(tabIds);
    for (const id of tabIds) {
      const tab = tabs.get(normalizeTabId(id));
      if (tab) names.set(id, { songName: tab.songName, artistName: tab.artistName });
    }
  } catch (e) {
    console.warn("Couldn't load tab names for a shared playlist", e);
  }
  return names;
}

/**
 * Share a playlist, or return its link if it's already shared. Waits for the server to accept the
 * change, so the link works as soon as it's returned.
 */
export async function sharePlaylist(id: string): Promise<string> {
  const account = getAccount();
  const uid = account.user?.uid;
  if (!uid) throw new ShareError('Sign in to share playlists.');
  if (!account.isPlus) throw new ShareError('Sharing playlists needs Tabs Lite Pro.');
  const playlist = getPlaylist(getLibrary(), id);
  if (!playlist || id === FAVORITES_ID || !isPlaylistId(id)) throw new ShareError("This playlist can't be shared.");

  try {
    const ids = loadedFor === uid ? shared : await refreshShares();
    if (ids.has(id)) return shareLink(id);

    const ref = doc(db, PLAYLISTS, id);
    const existing = await getDoc(ref);
    if (existing.exists()) {
      // fill in the names of tabs the account's copy doesn't have, so people opening the link see them
      const data = existing.data();
      const names = namesOf(data);
      const entries = Array.isArray(data.entries) ? (data.entries as Record<string, unknown>[]) : [];
      const missing = entries.map((e) => e.tabId).filter((t): t is string => typeof t === 'string' && !names.has(t));
      const loaded = await loadNames(missing);
      const named = entries.map((e) => {
        const name = typeof e.tabId === 'string' ? loaded.get(e.tabId) : undefined;
        return name ? { ...e, ...name } : e;
      });
      await updateDoc(ref, loaded.size ? { visibility: LINK, entries: named } : { visibility: LINK });
    } else {
      // not synced to the account yet: upload it now, shared
      const entries = playlist.entries.map((e) => ({ tabId: e.tabId, transpose: e.transpose, dateAdded: e.dateAdded }));
      const content = contentOf(id, playlist.title, playlist.description, entries);
      const names = await loadNames(entries.map((e) => e.tabId));
      await setDoc(ref, { ...playlistDocument(uid, playlist.dateCreated, content, names), visibility: LINK, updatedAt: serverTimestamp() }, { merge: true });
    }
    await refreshShares();
    return shareLink(id);
  } catch (e) {
    console.warn(`Couldn't share playlist ${id}`, e);
    throw new ShareError("Couldn't share the playlist. Check your internet connection and try again.");
  }
}

/** Stop sharing a playlist, so its link stops working. */
export async function stopSharing(id: string): Promise<void> {
  if (!shared.has(id)) return;
  try {
    await updateDoc(doc(db, PLAYLISTS, id), { visibility: PRIVATE });
    await refreshShares();
  } catch (e) {
    console.warn(`Couldn't stop sharing playlist ${id}`, e);
    throw new ShareError("Couldn't stop sharing the playlist. Check your internet connection and try again.");
  }
}
