import { useEffect, useState } from 'preact/hooks';
import { collection, deleteDoc, doc, getDocs, query, serverTimestamp, setDoc, updateDoc, where } from 'firebase/firestore/lite';
import { fetchTabs } from '../data/tabs';
import { db } from '../firebase';
import { FAVORITES_ID, getPlaylist, type Playlist } from '../model/playlists';
import { parseSharedPlaylist, planRepublish, SHARED_PLAYLISTS, shareLink, snapshotOf, toDocument, type Published, type Snapshot } from '../model/sharedPlaylist';
import { getLibrary } from '../store/library';
import { getAccount, subscribeAccount } from './account';

/**
 * Publishes read-only snapshots of playlists that Plus subscribers share with a link, like the
 * app's PlaylistShareManager. The account's shares are found by querying for its `ownerUid`, so
 * the web and the app see the same shares. Account sync calls [republish] after each sync so the
 * snapshots follow playlist edits made here.
 */

export class ShareError extends Error {}

let published: Published[] = [];
/** The published content of each share, used to keep names of tabs that fail to load */
let publishedContent = new Map<string, Snapshot>();
let loadedFor: string | null = null;
const listeners = new Set<(p: Published[]) => void>();

function setPublished(next: Published[], content: Map<string, Snapshot>) {
  published = next;
  publishedContent = content;
  listeners.forEach((l) => l(next));
}

export function startSharing() {
  subscribeAccount((account) => {
    const uid = account.user?.uid ?? null;
    if (uid !== loadedFor) {
      loadedFor = null;
      setPublished([], new Map());
      if (uid) void refreshShares().catch((e) => console.warn("Couldn't load shared playlists", e));
    }
  });
}

/** Reloads the signed-in account's published snapshots. */
export async function refreshShares(): Promise<Published[]> {
  const uid = getAccount().user?.uid;
  if (!uid) return [];
  const snapshot = await getDocs(query(collection(db, SHARED_PLAYLISTS), where('ownerUid', '==', uid)));
  if (getAccount().user?.uid !== uid) return [];
  const next: Published[] = [];
  const content = new Map<string, Snapshot>();
  for (const d of snapshot.docs) {
    const data = d.data();
    if (typeof data.syncId !== 'string') continue;
    next.push({ shareId: d.id, syncId: data.syncId, hash: typeof data.hash === 'string' ? data.hash : '' });
    content.set(d.id, parseSharedPlaylist(d.id, data));
  }
  loadedFor = uid;
  setPublished(next, content);
  return next;
}

/** The link a playlist is shared under, or null if it isn't shared. */
export function useShareLink(syncId: string): string | null {
  const find = (shares: Published[]) => {
    const share = shares.find((s) => s.syncId === syncId);
    return share ? shareLink(share.shareId) : null;
  };
  const [link, setLink] = useState(() => find(published));
  useEffect(() => {
    setLink(find(published));
    const listener = (shares: Published[]) => setLink(find(shares));
    listeners.add(listener);
    return () => void listeners.delete(listener);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [syncId]);
  return link;
}

/** The sync IDs of the playlists the signed-in account shares. */
export function useSharedSyncIds(): Set<string> {
  const toIds = (shares: Published[]) => new Set(shares.map((s) => s.syncId));
  const [ids, setIds] = useState(() => toIds(published));
  useEffect(() => {
    setIds(toIds(published));
    const listener = (shares: Published[]) => setIds(toIds(shares));
    listeners.add(listener);
    return () => void listeners.delete(listener);
  }, []);
  return ids;
}

async function snapshotFor(playlist: Playlist, previous?: Snapshot): Promise<Snapshot> {
  let names = new Map<string, { songName: string; artistName: string }>();
  try {
    names = await fetchTabs(playlist.entries.map((e) => e.tabId));
  } catch (e) {
    console.warn("Couldn't load tab names for a shared playlist", e);
  }
  return snapshotOf(playlist, names, previous);
}

/**
 * Publish a playlist, or return its existing link if it's already shared. Waits for the server to
 * accept the snapshot, so the link works as soon as it's returned.
 */
export async function sharePlaylist(syncId: string): Promise<string> {
  const account = getAccount();
  const uid = account.user?.uid;
  if (!uid) throw new ShareError('Sign in to share playlists.');
  if (!account.isPlus) throw new ShareError('Sharing playlists needs Tabs Lite Plus.');
  const playlist = getPlaylist(getLibrary(), syncId);
  if (!playlist || syncId === FAVORITES_ID) throw new ShareError("This playlist can't be shared.");

  try {
    const shares = loadedFor === uid ? published : await refreshShares();
    const existing = shares.find((s) => s.syncId === syncId);
    if (existing) return shareLink(existing.shareId);

    const ref = doc(collection(db, SHARED_PLAYLISTS));
    const snapshot = await snapshotFor(playlist);
    await setDoc(ref, { ...toDocument(snapshot), updatedAt: serverTimestamp(), ownerUid: uid, syncId });
    await refreshShares();
    return shareLink(ref.id);
  } catch (e) {
    console.warn(`Couldn't share playlist ${syncId}`, e);
    throw new ShareError("Couldn't share the playlist. Check your internet connection and try again.");
  }
}

/** Stop sharing a playlist: its published snapshots are deleted and their links stop working. */
export async function stopSharing(syncId: string): Promise<void> {
  try {
    await Promise.all(published.filter((s) => s.syncId === syncId).map((s) => deleteDoc(doc(db, SHARED_PLAYLISTS, s.shareId))));
    await refreshShares();
  } catch (e) {
    console.warn(`Couldn't stop sharing playlist ${syncId}`, e);
    throw new ShareError("Couldn't stop sharing the playlist. Check your internet connection and try again.");
  }
}

/** Delete the snapshots of a playlist that was deleted (called by account sync). */
export async function deleteSharesOf(syncId: string): Promise<void> {
  const shares = published.filter((s) => s.syncId === syncId);
  if (!shares.length) return;
  await Promise.all(
    shares.map((s) => deleteDoc(doc(db, SHARED_PLAYLISTS, s.shareId)).catch((e) => console.warn(`Couldn't delete shared copy of ${syncId}`, e))),
  );
  setPublished(
    published.filter((s) => s.syncId !== syncId),
    publishedContent,
  );
}

/** Update every published snapshot whose playlist changed in this browser (called by account sync). */
export async function republish(): Promise<void> {
  const shares = await refreshShares();
  if (!shares.length) return;
  const library = getLibrary();
  const local = new Map<string, Snapshot>();
  for (const share of shares) {
    const playlist = share.syncId === FAVORITES_ID ? undefined : getPlaylist(library, share.syncId);
    if (playlist && !local.has(share.syncId)) local.set(share.syncId, await snapshotFor(playlist, publishedContent.get(share.shareId)));
  }
  const stale = planRepublish(shares, local);
  if (!stale.length) return;
  await Promise.all(
    stale.map(([shareId, snapshot]) =>
      // updateDoc keeps ownerUid and syncId, and fails rather than recreating a deleted share
      updateDoc(doc(db, SHARED_PLAYLISTS, shareId), { ...toDocument(snapshot), updatedAt: serverTimestamp() }).catch((e) =>
        console.warn(`Couldn't update shared playlist ${shareId}`, e),
      ),
    ),
  );
  await refreshShares();
}
