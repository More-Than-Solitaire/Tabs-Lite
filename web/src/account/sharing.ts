import { useEffect, useState } from 'preact/hooks';
import {
  arrayRemove,
  arrayUnion,
  collection,
  doc,
  getDoc,
  getDocs,
  query,
  serverTimestamp,
  setDoc,
  Timestamp,
  updateDoc,
  where,
  writeBatch,
  type DocumentData,
} from 'firebase/firestore/lite';
import { fetchTabs, normalizeTabId, refreshTab, type Tab } from '../data/tabs';
import { db } from '../firebase';
import { FAVORITES_ID, getPlaylist } from '../model/playlists';
import { contentOf } from '../model/playlistSync';
import { isPlaylistId, LINK, namesOf, playlistDocument, PLAYLISTS, PRIVATE, type Names } from '../model/remotePlaylists';
import { shareLink } from '../model/sharedPlaylist';
import {
  accessDocument,
  checkInvite,
  inviteLink,
  isAuthor,
  isPrivate,
  isSharedWithPeople,
  newInvite,
  newSecret,
  normalizeName,
  parseAccess,
  parseInvite,
  peopleWithAccess,
  tabsToShareVia,
  uidsOf,
  cameThroughPlaylist,
  type Access,
} from '../model/sharing';
import { getLibrary } from '../store/library';
import { getAccount, loadAuth, subscribeAccount } from './account';

/**
 * Sharing, like the app's PlaylistSharing and TabRepository:
 * - A Pro subscriber's playlist can be shared with a link: its synced document (`playlists/{id}`)
 *   gets `visibility: 'link'`, so the link always shows the current playlist.
 * - Or with specific people (Pro): an invite link adds whoever opens it to the playlist's `members`,
 *   and they can then join the owner's private tabs in it (the tabs list the playlist in
 *   `shared_via`, which is kept in step here as tabs are added).
 * - A private tab can be shared with specific people the same way (Pro), by its author or by anyone
 *   it's shared with.
 * The owner sees who has access, by the name each person chose, and can remove anyone.
 * See model/sharing.ts for invites and joining.
 */

export class ShareError extends Error {}

/** How one of the account's playlists is shared. */
export interface PlaylistShare {
  /** Shared with a link that anyone can open */
  link: boolean;
  /** How many people it's shared with (`members`) */
  members: number;
  /** Shared with people, or invited people from this browser lately, so its private tabs are shared through it */
  withPeople: boolean;
}

/** Playlists this browser invited people to, with when the last invite expires (epoch milliseconds). */
const INVITED_KEY = 'tabslite:invitedPlaylists';

function invitedPlaylists(): Record<string, number> {
  try {
    const saved = JSON.parse(localStorage.getItem(INVITED_KEY) ?? '{}') as unknown;
    return saved && typeof saved === 'object' ? (saved as Record<string, number>) : {};
  } catch {
    return {};
  }
}

/** Remembers that a playlist has an invite until `until`, forgetting ones that have expired. */
function rememberInvite(playlistId: string, until: number, now = Date.now()) {
  const next: Record<string, number> = {};
  for (const [id, at] of Object.entries(invitedPlaylists())) if (typeof at === 'number' && at > now) next[id] = at;
  next[playlistId] = Math.max(next[playlistId] ?? 0, until);
  try {
    localStorage.setItem(INVITED_KEY, JSON.stringify(next));
  } catch {
    // storage disabled: tabs added later are shared once someone has joined
  }
}

let shares = new Map<string, PlaylistShare>();
let loadedFor: string | null = null;
const listeners = new Set<(s: Map<string, PlaylistShare>) => void>();

function setShares(next: Map<string, PlaylistShare>) {
  shares = next;
  listeners.forEach((l) => l(next));
}

export function startSharing() {
  subscribeAccount((account) => {
    const uid = account.user?.uid ?? null;
    if (uid !== loadedFor) {
      loadedFor = null;
      setShares(new Map());
      if (uid) void refreshShares().catch((e) => console.warn("Couldn't load shared playlists", e));
    }
  });
}

/** How a playlist document is shared, or null if it isn't. */
function shareOf(id: string, data: DocumentData, invited: Record<string, number>, now: number): PlaylistShare | null {
  if (data.deleted === true) return null;
  const share = {
    link: data.visibility === LINK,
    members: uidsOf(data.members).length,
    withPeople: isSharedWithPeople(data, invited[id], now),
  };
  return share.link || share.withPeople ? share : null;
}

/**
 * Updates how the account's playlists are shared from their documents, as read by playlist sync,
 * and makes sure the private tabs in those shared with people can be joined through them.
 */
export async function updateShares(uid: string, docs: Map<string, DocumentData>): Promise<void> {
  if (getAccount().user?.uid !== uid) return;
  const now = Date.now();
  const invited = invitedPlaylists();
  const next = new Map<string, PlaylistShare>();
  docs.forEach((data, id) => {
    const share = shareOf(id, data, invited, now);
    if (share) next.set(id, share);
  });
  loadedFor = uid;
  setShares(next);
  for (const [id, share] of next) if (share.withPeople) await shareTabsThrough(id, uid);
}

/** Reloads how the signed-in account's playlists are shared. */
export async function refreshShares(): Promise<Map<string, PlaylistShare>> {
  const uid = getAccount().user?.uid;
  if (!uid) return new Map();
  const snapshot = await getDocs(query(collection(db, PLAYLISTS), where('ownerUid', '==', uid)));
  if (getAccount().user?.uid !== uid) return new Map();
  const now = Date.now();
  const invited = invitedPlaylists();
  const next = new Map<string, PlaylistShare>();
  for (const d of snapshot.docs) {
    const share = shareOf(d.id, d.data(), invited, now);
    if (share) next.set(d.id, share);
  }
  loadedFor = uid;
  setShares(next);
  return next;
}

/** How a playlist is shared, or null if it isn't. */
export function usePlaylistShare(id: string): PlaylistShare | null {
  const [share, setShare] = useState(() => shares.get(id) ?? null);
  useEffect(() => {
    setShare(shares.get(id) ?? null);
    const listener = (s: Map<string, PlaylistShare>) => setShare(s.get(id) ?? null);
    listeners.add(listener);
    return () => void listeners.delete(listener);
  }, [id]);
  return share;
}

/** IDs of the account's playlists shared with a link. */
export function useShareLinks(): Set<string> {
  const linked = (s: Map<string, PlaylistShare>) => new Set([...s].filter(([, share]) => share.link).map(([id]) => id));
  const [ids, setIds] = useState(() => linked(shares));
  useEffect(() => {
    setIds(linked(shares));
    const listener = (s: Map<string, PlaylistShare>) => setIds(linked(s));
    listeners.add(listener);
    return () => void listeners.delete(listener);
  }, []);
  return ids;
}

/** The link a playlist is shared at, or null if it isn't shared with a link. */
export function useShareLink(id: string): string | null {
  return usePlaylistShare(id)?.link ? shareLink(id) : null;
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

/** The signed-in Pro account's uid, for sharing. */
function sharerUid(): string {
  const account = getAccount();
  const uid = account.user?.uid;
  if (!uid) throw new ShareError('Sign in to share.');
  if (!account.isPlus) throw new ShareError('Sharing needs Tabs Lite Pro.');
  return uid;
}

/** The account's playlist `id` in this browser, if it can be shared. */
function shareablePlaylist(id: string) {
  const playlist = getPlaylist(getLibrary(), id);
  if (!playlist || id === FAVORITES_ID || !isPlaylistId(id)) throw new ShareError("This playlist can't be shared.");
  return playlist;
}

/**
 * The playlist's document, uploading the playlist first if it isn't synced to the account yet,
 * with names filled in for tabs the document doesn't have names for, so people opening it see them.
 */
async function playlistDocumentFor(id: string, uid: string, visibility: string): Promise<DocumentData> {
  const playlist = shareablePlaylist(id);
  const ref = doc(db, PLAYLISTS, id);
  const existing = await getDoc(ref);
  if (existing.exists()) {
    const data = existing.data();
    const names = namesOf(data);
    const entries = Array.isArray(data.entries) ? (data.entries as Record<string, unknown>[]) : [];
    const missing = entries.map((e) => e.tabId).filter((t): t is string => typeof t === 'string' && !names.has(t));
    const loaded = await loadNames(missing);
    const named = entries.map((e) => {
      const name = typeof e.tabId === 'string' ? loaded.get(e.tabId) : undefined;
      return name ? { ...e, ...name } : e;
    });
    const change: Record<string, unknown> = {};
    if (data.visibility !== visibility) change.visibility = visibility;
    if (loaded.size) change.entries = named;
    if (Object.keys(change).length) await updateDoc(ref, change);
    return { ...data, ...change };
  }
  // not synced to the account yet: upload it now
  const entries = playlist.entries.map((e) => ({ tabId: e.tabId, transpose: e.transpose, dateAdded: e.dateAdded }));
  const content = contentOf(id, playlist.title, playlist.description, entries);
  const names = await loadNames(entries.map((e) => e.tabId));
  const data = { ...playlistDocument(uid, playlist.dateCreated, content, names), visibility, updatedAt: serverTimestamp() };
  await setDoc(ref, data, { merge: true });
  return data;
}

/**
 * Share a playlist with a link, or return its link if it's already shared. Waits for the server to
 * accept the change, so the link works as soon as it's returned. Playlists shared with people, or
 * with private tabs in them, can't also be shared with a link.
 */
export async function sharePlaylist(id: string): Promise<string> {
  const uid = sharerUid();
  const playlist = shareablePlaylist(id);
  try {
    const current = loadedFor === uid ? shares : await refreshShares();
    const share = current.get(id);
    if (share?.link) return shareLink(id);
    if (share?.members) throw new ShareError('This playlist is shared with people. Remove them before sharing it with a link.');
    const tabs = await fetchTabs(playlist.entries.map((e) => e.tabId));
    if ([...tabs.values()].some(isPrivate)) {
      throw new ShareError('This playlist has private tabs in it, so it can only be shared with people you invite.');
    }
    await playlistDocumentFor(id, uid, LINK);
    await refreshShares();
    return shareLink(id);
  } catch (e) {
    if (e instanceof ShareError) throw e;
    console.warn(`Couldn't share playlist ${id}`, e);
    throw new ShareError("Couldn't share the playlist. Check your internet connection and try again.");
  }
}

/** Stop sharing a playlist with a link, so the link stops working. */
export async function stopSharing(id: string): Promise<void> {
  if (!shares.get(id)?.link) return;
  try {
    await updateDoc(doc(db, PLAYLISTS, id), { visibility: PRIVATE });
    await refreshShares();
  } catch (e) {
    console.warn(`Couldn't stop sharing playlist ${id}`, e);
    throw new ShareError("Couldn't stop sharing the playlist. Check your internet connection and try again.");
  }
}

/**
 * Creates an invite, `{parent}/invites/{secret}` = `{by, expiresAt}`, made by `uid`, and returns its
 * secret and when it expires (epoch milliseconds).
 */
async function createInvite(parent: string[], uid: string): Promise<{ secret: string; expiresAt: number }> {
  const secret = newSecret();
  const invite = newInvite(uid, Date.now());
  const [first, ...rest] = parent;
  await setDoc(doc(db, first, ...rest, 'invites', secret), { by: invite.by, expiresAt: Timestamp.fromMillis(invite.expiresAt) });
  return { secret, expiresAt: invite.expiresAt };
}

/**
 * A new invite link to a playlist (Pro). Whoever opens it within 7 days and signs in can view the
 * playlist and the account's private tabs in it.
 */
export async function invitePlaylist(id: string): Promise<string> {
  const uid = sharerUid();
  try {
    const current = loadedFor === uid ? shares : await refreshShares();
    if (current.get(id)?.link) throw new ShareError('Stop sharing this playlist with a link before inviting people to it.');
    await playlistDocumentFor(id, uid, PRIVATE);
    const { secret, expiresAt } = await createInvite([PLAYLISTS, id], uid);
    rememberInvite(id, expiresAt);
    await shareTabsThrough(id, uid);
    await refreshShares();
    return inviteLink('playlist', id, secret);
  } catch (e) {
    if (e instanceof ShareError) throw e;
    console.warn(`Couldn't invite people to playlist ${id}`, e);
    throw new ShareError("Couldn't create the invite. Check your internet connection and try again.");
  }
}

/**
 * Adds a playlist to `shared_via` on the account's own private tabs in it, so its members can
 * join them. Runs when the playlist gets an invite and after each sync, so tabs added later are
 * shared too.
 */
async function shareTabsThrough(playlistId: string, uid: string): Promise<void> {
  const playlist = getPlaylist(getLibrary(), playlistId);
  if (!playlist?.entries.length) return;
  try {
    const tabs = await fetchTabs(playlist.entries.map((e) => e.tabId));
    for (const tabId of tabsToShareVia([...tabs.values()], playlistId, uid)) {
      await updateDoc(doc(db, 'tabs', tabId), { shared_via: arrayUnion(playlistId), updated_at: serverTimestamp() });
      await refreshTab(tabId);
    }
  } catch (e) {
    console.warn(`Couldn't share the private tabs in playlist ${playlistId}`, e);
  }
}

/**
 * A new invite link to a private tab (Pro). Its author and anyone it's shared with can invite more
 * people. Whoever opens the link within 7 days and signs in can view the tab.
 */
export async function inviteToTab(tab: Tab): Promise<string> {
  const uid = sharerUid();
  if (!isPrivate(tab)) throw new ShareError('Only private tabs are shared by invitation. Anyone can open this tab with its link.');
  try {
    const { secret } = await createInvite(['tabs', tab.id], uid);
    return inviteLink('tab', tab.id, secret);
  } catch (e) {
    if (e instanceof ShareError) throw e;
    console.warn(`Couldn't invite people to tab ${tab.id}`, e);
    throw new ShareError("Couldn't create the invite. Check your internet connection and try again.");
  }
}

/** Thrown when an invite can't be used: it expired, was deleted, or the link is wrong. */
export class InviteError extends Error {}

function joinError(e: unknown, what: string): Error {
  if (e instanceof InviteError) return e;
  const code = (e as { code?: string })?.code;
  if (code === 'permission-denied' || code === 'not-found') {
    return new InviteError(`This invite doesn't work any more. Ask whoever sent it for a new link to the ${what}.`);
  }
  return new Error(`Couldn't join the ${what}. Check your internet connection and try again.`);
}

async function joinerUid(): Promise<string> {
  await loadAuth();
  const uid = getAccount().user?.uid;
  if (!uid) throw new Error('Sign in first.');
  return uid;
}

/** Who made the invite `{parent}/invites/{secret}`, if it can still be used. Throws [InviteError] if not. */
async function inviteBy(parent: string[], secret: string, what: string): Promise<string> {
  const [first, ...rest] = parent;
  const snapshot = await getDoc(doc(db, first, ...rest, 'invites', secret));
  const check = checkInvite(snapshot.exists() ? parseInvite(snapshot.data()) : null, Date.now());
  if (check.kind === 'expired') {
    throw new InviteError(`This invite has expired. Invites last 7 days; ask whoever sent it for a new link to the ${what}.`);
  }
  if (check.kind === 'missing') throw new InviteError(`This invite doesn't work any more. Ask whoever sent it for a new link to the ${what}.`);
  return check.by;
}

/**
 * Joins a private tab with an invite from its link, showing `name` to its author, and returns the
 * tab. Reads the invite (for who made it), then one batch: the access document naming the invite,
 * and this account added to `readers`.
 */
export async function joinTab(tabId: string, secret: string, name: string): Promise<Tab | null> {
  const uid = await joinerUid();
  const id = normalizeTabId(tabId);
  try {
    const invitedBy = await inviteBy(['tabs', id], secret, 'tab');
    const batch = writeBatch(db);
    batch.set(doc(db, 'tabs', id, 'access', uid), {
      ...accessDocument(uid, name, { invite: secret, invitedBy }),
      joinedAt: serverTimestamp(),
    });
    batch.update(doc(db, 'tabs', id), { readers: arrayUnion(uid) });
    await batch.commit();
  } catch (e) {
    console.warn(`Couldn't join tab ${id}`, e);
    throw joinError(e, 'tab');
  }
  return refreshTab(id);
}

/**
 * Joins a playlist with an invite from its link, showing `name` to its owner. Reads the invite (for
 * who made it), then one batch: the access document naming the invite, and this account added to
 * `members`.
 */
export async function joinPlaylist(playlistId: string, secret: string, name: string): Promise<void> {
  const uid = await joinerUid();
  try {
    const invitedBy = await inviteBy([PLAYLISTS, playlistId], secret, 'playlist');
    const batch = writeBatch(db);
    batch.set(doc(db, PLAYLISTS, playlistId, 'access', uid), {
      ...accessDocument(uid, name, { invite: secret, invitedBy }),
      joinedAt: serverTimestamp(),
    });
    batch.update(doc(db, PLAYLISTS, playlistId), { members: arrayUnion(uid) });
    await batch.commit();
  } catch (e) {
    console.warn(`Couldn't join playlist ${playlistId}`, e);
    throw joinError(e, 'playlist');
  }
}

/** The name this account showed the owner when it joined a playlist, to show the tabs' authors too. */
export async function nameInPlaylist(playlistId: string): Promise<string> {
  const uid = await joinerUid();
  const snapshot = await getDoc(doc(db, PLAYLISTS, playlistId, 'access', uid));
  return snapshot.exists() ? parseAccess(uid, snapshot.data()).name : '';
}

/**
 * Joins private tabs in a playlist this account is a member of, one batch each (the rules look up
 * the playlist for every one). Tabs that can't be joined (not the owner's, or not shared through
 * the playlist) are skipped. Returns the tabs joined.
 */
export async function joinTabsThroughPlaylist(playlistId: string, tabIds: string[], name: string): Promise<Map<string, Tab>> {
  const uid = await joinerUid();
  const joined = new Map<string, Tab>();
  const shownName = normalizeName(name) || 'Playlist member';
  for (const tabId of tabIds) {
    const id = normalizeTabId(tabId);
    const batch = writeBatch(db);
    batch.set(doc(db, 'tabs', id, 'access', uid), {
      ...accessDocument(uid, shownName, { playlist: playlistId }),
      joinedAt: serverTimestamp(),
    });
    batch.update(doc(db, 'tabs', id), { readers: arrayUnion(uid) });
    try {
      await batch.commit();
      const tab = await refreshTab(id);
      if (tab) joined.set(tabId, tab);
    } catch (e) {
      const code = (e as { code?: string })?.code;
      if (code !== 'permission-denied' && code !== 'not-found') throw e;
    }
  }
  return joined;
}

/** Stop having access to a tab someone shared: off its `readers`, and the access document deleted. */
export async function leaveTab(tab: Tab): Promise<void> {
  const uid = await joinerUid();
  if (isAuthor(tab, uid)) throw new ShareError('You wrote this tab, so you always have access to it.');
  const batch = writeBatch(db);
  batch.update(doc(db, 'tabs', tab.id), { readers: arrayRemove(uid) });
  batch.delete(doc(db, 'tabs', tab.id, 'access', uid));
  await batch.commit();
  await refreshTab(tab.id).catch(() => null);
}

/** Who a private tab is shared with, for its author: everyone in `readers` but them, with their names. */
export async function tabAccessList(tab: Tab): Promise<Access[]> {
  const snapshot = await getDocs(collection(db, 'tabs', tab.id, 'access'));
  const fresh = (await refreshTab(tab.id)) ?? tab;
  return peopleWithAccess(
    fresh.readers,
    snapshot.docs.map((d) => parseAccess(d.id, d.data())),
    tab.contributorUid,
  );
}

/** Who a playlist is shared with, for its owner: its `members`, with their names. */
export async function playlistAccessList(playlistId: string): Promise<Access[]> {
  const uid = getAccount().user?.uid ?? '';
  const [playlist, access] = await Promise.all([
    getDoc(doc(db, PLAYLISTS, playlistId)),
    getDocs(collection(db, PLAYLISTS, playlistId, 'access')),
  ]);
  const members = playlist.exists() ? uidsOf(playlist.data().members) : [];
  return peopleWithAccess(members, access.docs.map((d) => parseAccess(d.id, d.data())), uid);
}

/** Removes one person from the author's private tab: off `readers`, and their access document deleted. */
export async function removeTabReader(tab: Tab, readerUid: string): Promise<void> {
  const batch = writeBatch(db);
  batch.update(doc(db, 'tabs', tab.id), { readers: arrayRemove(readerUid), updated_at: serverTimestamp() });
  batch.delete(doc(db, 'tabs', tab.id, 'access', readerUid));
  await batch.commit();
  await refreshTab(tab.id);
}

/**
 * Removes one person from a playlist the account owns: off `members`, their access document
 * deleted, and off the account's private tabs in it that they joined through the playlist.
 */
export async function removePlaylistMember(playlistId: string, memberUid: string): Promise<void> {
  const uid = getAccount().user?.uid;
  if (!uid) throw new ShareError('Sign in first.');
  const batch = writeBatch(db);
  batch.update(doc(db, PLAYLISTS, playlistId), { members: arrayRemove(memberUid) });
  batch.delete(doc(db, PLAYLISTS, playlistId, 'access', memberUid));
  await batch.commit();

  const playlist = getPlaylist(getLibrary(), playlistId);
  const tabs = await fetchTabs(playlist?.entries.map((e) => e.tabId) ?? []);
  for (const tab of tabs.values()) {
    if (!isPrivate(tab) || !isAuthor(tab, uid) || !tab.readers.includes(memberUid)) continue;
    const access = await getDoc(doc(db, 'tabs', tab.id, 'access', memberUid));
    if (!cameThroughPlaylist(access.exists() ? parseAccess(memberUid, access.data()) : null, playlistId)) continue;
    await removeTabReader(tab, memberUid);
  }
  await refreshShares().catch(() => undefined);
}

