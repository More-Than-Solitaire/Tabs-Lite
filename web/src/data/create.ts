import { collection, deleteField, doc, getDoc, getDocs, limit, query, serverTimestamp, setDoc, updateDoc, where, writeBatch } from 'firebase/firestore/lite';
import { getAccount, loadAuth } from '../account/account';
import { db } from '../firebase';
import {
  newArtistDocument,
  newSongDocument,
  newTabDocument,
  newTabEditDocument,
  ownTabUpdate,
  type NewTabFields,
  type NewTabType,
  type SongInfo,
  type TabFixFields,
} from '../model/newTab';
import { str } from '../model/parse';
import { nextStatuses } from '../model/sharing';
import type { SongWriter } from '../model/songPicker';
import { APPROVED, PENDING, PRIVATE, REJECTED, toTab, type Tab } from '../model/tab';
import { publishSubmission } from './publish';
import { forgetReviewResponse, reviewResponseDoc } from './reviewResponses';
import { forgetPendingFix, rememberPendingFix } from './ownFixes';
import { cacheTab, refreshTab } from './tabs';

/*
 * Creating songs, artists and tabs, and suggesting fixes to tabs, as the app's BackendConnection
 * does. Everything is submitted as the signed-in user with status `pending` (or, for a tab, kept
 * `private`), and the Firestore rules check each document's shape. Authors edit their own private
 * and pending tabs in place, and move them between the two. What an admin submits is then published
 * at once; if that fails, it waits for review like anyone's.
 */

/** The signed-in user's uid, which submissions are made under. Throws if nobody is signed in. */
async function submitterUid(): Promise<string> {
  // Firestore only sends the user's token once Auth is loaded
  await loadAuth();
  const uid = getAccount().user?.uid;
  if (!uid) throw new Error('Sign in to submit songs, tabs and fixes.');
  return uid;
}

/** The ID of the artist with exactly this name (case-sensitive), or null if there isn't one. */
export async function fetchArtistId(artistName: string): Promise<string | null> {
  if (!artistName.trim()) return null;
  const snapshot = await getDocs(query(collection(db, 'artists'), where('artist_name', '==', artistName), limit(1)));
  return snapshot.empty ? null : snapshot.docs[0].id;
}

/** Creates a pending artist and returns its ID. */
export async function createArtist(artistName: string): Promise<string> {
  const uid = await submitterUid();
  const ref = doc(collection(db, 'artists'));
  await setDoc(ref, newArtistDocument(ref.id, artistName, uid));
  return ref.id;
}

/**
 * Creates a pending song and returns its ID. If a song with the same name, artist and genre
 * already exists, returns that one instead. Throws if any of them is blank.
 */
export async function createSong(songName: string, artistId: string, artistName: string, songGenre: string): Promise<string> {
  const uid = await submitterUid();
  if (!songName.trim()) throw new Error('Song name cannot be blank');
  if (!artistName.trim()) throw new Error('Artist name cannot be blank');
  if (!artistId) throw new Error('Artist ID cannot be blank - ensure the artist has been created first.');
  if (!songGenre) throw new Error('Song genre cannot be blank');

  const existing = await getDocs(
    query(
      collection(db, 'songs'),
      where('song_name', '==', songName),
      where('artist_name', '==', artistName),
      where('artist_id', '==', artistId),
      where('song_genre', '==', songGenre),
      limit(1),
    ),
  );
  if (!existing.empty) return existing.docs[0].id;

  const ref = doc(collection(db, 'songs'));
  await setDoc(ref, newSongDocument(ref.id, songName, artistId, artistName, songGenre, uid));
  return ref.id;
}

/** The song fields a new tab copies, read straight from `songs/{songId}`. */
export async function fetchSongInfo(songId: string): Promise<SongInfo | null> {
  const snapshot = await getDoc(doc(db, 'songs', songId));
  if (!snapshot.exists()) return null;
  const d = snapshot.data();
  return {
    songId,
    songName: str(d.song_name),
    artistId: str(d.artist_id),
    artistName: str(d.artist_name),
    songGenre: str(d.song_genre),
  };
}

/** The tab as it is once an admin's submission of it is published, or as it was if it waits for review. */
async function publishIfAdmin(tab: Tab): Promise<Tab> {
  // publishing takes it off the people a private tab was shared with, since everyone can read it now
  return tab.status === PENDING && (await publishSubmission('tab', tab.id)) ? { ...tab, status: APPROVED, readers: [] } : tab;
}

/** An ID for a new tab, chosen before it's sent so that sending it again can't add another */
export const newTabId = (): string => doc(collection(db, 'tabs')).id;

/** Whether the server refused a write, so it certainly didn't arrive; after any other failure it may have */
export const wasRefused = (e: unknown): boolean => (e as { code?: string } | null)?.code === 'permission-denied';

/**
 * Creates a tab for a song and returns it: private (readable only by its author until they share
 * it), waiting for review, or published if the author is an admin. If an earlier try with the same
 * `id` (from `newTabId`) did arrive, brings that tab up to date instead.
 */
export async function createTab(id: string, songId: string, fields: NewTabFields, isPrivate: boolean, type: NewTabType): Promise<Tab> {
  const uid = await submitterUid();
  // The rules compare the tab's song fields with the song document, so copy them from there.
  const song = await fetchSongInfo(songId);
  if (!song) throw new Error(`Song ${songId} not found in database`);

  const ref = doc(db, 'tabs', id);
  const data = newTabDocument(id, song, fields, Date.now(), uid, isPrivate, type);
  let created = toTab(data);
  try {
    await setDoc(ref, data);
  } catch (e) {
    if (!wasRefused(e)) throw e;
    // the rules refuse creating a tab that's already there
    try {
      await updateDoc(ref, {
        ...ownTabUpdate({ ...fields, tuning: data.tuning }),
        // may have changed since the earlier try, and the tuning has to fit the instrument
        type: data.type,
        instrument: data.instrument ?? deleteField(),
        updated_at: serverTimestamp(),
      });
    } catch {
      // it was published already, or it was never there, so why creating it was refused is what matters
      if (!(await isPublished(id, fields.content, uid))) throw e;
      created = { ...created, status: APPROVED };
    }
  }
  const tab = await publishIfAdmin(created);
  cacheTab(tab);
  return tab;
}

/** Whether the tab with `id` is online with this content, by `uid`, and approved */
async function isPublished(id: string, content: string, uid: string): Promise<boolean> {
  try {
    const online = (await getDoc(doc(db, 'tabs', id))).data();
    return online?.status === APPROVED && online.content === content && online.contributor?.user_id === uid;
  } catch {
    return false;
  }
}

/**
 * Submits the signed-in user's suggested fix to the tab with `tabId`, replacing their earlier one if
 * it's still waiting for review. An admin applies it to the tab once it's approved. Forgets their
 * answer to an earlier one. Returns whether it was published already, by an admin's own account.
 */
export async function submitTabFix(tabId: string, fields: TabFixFields): Promise<boolean> {
  const uid = await submitterUid();
  const batch = writeBatch(db);
  batch.set(doc(db, 'tabs', tabId, 'edits', uid), { ...newTabEditDocument(tabId, fields), updated_at: serverTimestamp() });
  batch.delete(reviewResponseDoc(tabId, uid));
  await batch.commit();
  rememberPendingFix(tabId, fields);
  forgetReviewResponse(tabId);
  if (!(await publishSubmission('fix', tabId))) return false;
  try {
    await refreshTab(tabId);
    // only now, so the tab never shows as it was before the fix
    forgetPendingFix(tabId);
  } catch (e) {
    // the tab page checks again
    console.warn("Couldn't load the tab with the published fix", e);
  }
  return true;
}

/**
 * Saves the author's edit to their own private or pending tab in place (no review while it's
 * private; a pending one is reviewed as it is when moderators get to it) and returns the tab. A
 * declined one is submitted for review again with the edit. An admin's is published, unless it's private.
 */
export async function updateOwnTab(tab: Tab, fields: NewTabFields): Promise<Tab> {
  const uid = await submitterUid();
  if (tab.contributorUid !== uid) throw new Error('Only the author can edit this tab.');
  const change = { ...ownTabUpdate(fields), updated_at: serverTimestamp() };
  const resubmit = tab.status === REJECTED;
  // it's reviewed from the start as it is now, so what was said about it before is forgotten
  if (resubmit || tab.status === PENDING) {
    const batch = writeBatch(db);
    batch.update(doc(db, 'tabs', tab.id), { ...change, status: PENDING });
    batch.delete(reviewResponseDoc(tab.id));
    await batch.commit();
    forgetReviewResponse(tab.id);
  } else {
    await updateDoc(doc(db, 'tabs', tab.id), change);
  }
  const updated = await publishIfAdmin({
    ...tab,
    status: resubmit ? PENDING : tab.status,
    content: fields.content,
    versionDescription: fields.versionDescription,
    difficulty: fields.difficulty,
    tuning: fields.tuning,
    capo: fields.capo,
  });
  cacheTab(updated);
  return updated;
}

/**
 * Moves the author's own tab between private and pending: submitting it for review, or taking it
 * back while it's waiting. A declined one can go to either, which forgets the moderators' answer. A
 * admin's is published instead of waiting. Returns the tab as it is now.
 */
export async function setOwnTabStatus(tab: Tab, status: typeof PRIVATE | typeof PENDING): Promise<Tab> {
  const uid = await submitterUid();
  if (tab.contributorUid !== uid) throw new Error('Only the author can change this tab.');
  if (!nextStatuses(tab.status).includes(status)) throw new Error(`A ${tab.status} tab can't become ${status}.`);
  const change: Record<string, unknown> = { status, updated_at: serverTimestamp() };
  // tabs submitted before private tabs existed have no readers, and the author must be one to read it once it's private
  let readers = tab.readers;
  if (status === PRIVATE && !readers.includes(uid)) {
    readers = [uid, ...readers];
    change.readers = readers;
  }
  const batch = writeBatch(db);
  batch.update(doc(db, 'tabs', tab.id), change);
  batch.delete(reviewResponseDoc(tab.id));
  await batch.commit();
  forgetReviewResponse(tab.id);
  const updated = await publishIfAdmin({ ...tab, status, readers });
  cacheTab(updated);
  return updated;
}

/** Publishes an admin's own tab that's waiting for review, and returns it as it is now: still waiting if that failed. */
export async function publishOwnTab(tab: Tab): Promise<Tab> {
  const updated = await publishIfAdmin(tab);
  cacheTab(updated);
  return updated;
}

/** Adds a new song, and its artist if they're new, as a new tab is submitted (`songIdToSubmit`). */
export const songWriter: SongWriter = { findArtistId: fetchArtistId, createArtist, createSong };
