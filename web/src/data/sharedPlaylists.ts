import { doc, getDoc } from 'firebase/firestore/lite';
import { db } from '../firebase';
import { parseShared, PLAYLISTS } from '../model/remotePlaylists';
import { parseSharedPlaylist, type SharedPlaylist } from '../model/sharedPlaylist';
import { isMember } from '../model/sharing';
import { rememberTabNames } from './tabs';

/** `member`: shared with this account by invitation, rather than with a link */
export interface FetchedSharedPlaylist {
  playlist: SharedPlaylist;
  member: boolean;
}

/** The playlist `shareId` as `uid` (or a signed-out visitor) may read it, or null if it isn't shared with them. */
export async function fetchSharedPlaylist(shareId: string, uid: string | null | undefined): Promise<FetchedSharedPlaylist | null> {
  try {
    const snap = await getDoc(doc(db, PLAYLISTS, shareId));
    const data = snap.exists() ? snap.data() : undefined;
    if (data && isMember(data, uid)) return { playlist: parseSharedPlaylist(shareId, data), member: true };
    const linked = data ? parseShared(shareId, data) : null;
    // not for one shared with an account: it can hold private tabs, whose names mustn't outlast signing out
    for (const entry of linked?.entries ?? []) if (entry.songName) rememberTabNames([entry.tabId], entry);
    return linked ? { playlist: linked, member: false } : null;
  } catch (e) {
    // permission-denied: the playlist is private (not shared with this account) or was deleted
    if ((e as { code?: string }).code === 'permission-denied') return null;
    throw e;
  }
}
