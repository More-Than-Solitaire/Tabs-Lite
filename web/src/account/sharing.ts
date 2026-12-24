import { REJECTED } from '../model/tab';
import { useEffect, useState } from 'preact/hooks';
import {
  arrayRemove,
  arrayUnion,
  collection,
  deleteDoc,
  doc,
  getDoc,
  getDocs,
  limit,
  query,
  runTransaction,
  serverTimestamp,
  setDoc,
  Timestamp,
  updateDoc,
  where,
  writeBatch,
  type DocumentData,
  type DocumentReference,
  type QueryConstraint,
} from 'firebase/firestore/lite';
import { fetchTabs, normalizeTabId, refreshTab, refreshTabs, type Tab } from '../data/tabs';
import { db } from '../firebase';
import { isDeniedOrMissing } from '../model/errors';
import { FAVORITES_ID, getPlaylist, type Playlist } from '../model/playlists';
import { contentOf } from '../model/playlistSync';
import { isPlaylistId, MAX_PLAYLISTS, namesOf, playlistDocument, PLAYLISTS, VISIBILITY_LINK, VISIBILITY_PRIVATE, type Names } from '../model/remotePlaylists';
import { entriesOf, shareLink } from '../model/sharedPlaylist';
import {
  accessDocument,
  checkInvite,
  INVITE_LIFETIME_DAYS,
  inviteLink,
  isAuthor,
  isPrivate,
  isSharedWithPeople,
  MAX_SHARED_WITH,
  newInvite,
  newSecret,
  normalizeName,
  parseAccess,
  parseInvite,
  peopleWithAccess,
  tabsToShareVia,
  uidsOf,
  cameThroughPlaylist,
  canEditDirectly,
  tabsSharedThrough,
  type Access,
  type InviteTarget,
} from '../model/sharing';
import { getLibrary } from '../store/library';
import { findSavedTabs } from '../store/offline';
import { getAccount, loadAuth, subscribeAccount, useAccount, type AccountState } from './account';
import { onProFeatureUsed } from './sponsorship';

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

/** Forgets that a playlist has invites, once they're cancelled. */
function forgetInvites(playlistId: string) {
  const { [playlistId]: _, ...others } = invitedPlaylists();
  try {
    localStorage.setItem(INVITED_KEY, JSON.stringify(others));
  } catch {
    // storage disabled: nothing was remembered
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
  let current: string | null = null;
  let requested = false;
  const onAccount = (account: AccountState) => {
    const uid = account.user?.uid ?? null;
    if (uid !== current) {
      current = uid;
      requested = false;
      loadedFor = null;
      setShares(new Map());
    }
    // with Pro, playlist sync reads the same documents and calls `updateShares`
    if (!uid || requested || !account.plusKnown || account.isPlus) return;
    requested = true;
    void refreshShares().catch((e) => console.warn("Couldn't load shared playlists", e));
  };
  subscribeAccount(onAccount);
  // subscribers aren't told the state as it is now
  onAccount(getAccount());
}

/** How a playlist document is shared, or null if it isn't. */
function shareOf(id: string, data: DocumentData, invited: Record<string, number>, now: number): PlaylistShare | null {
  if (data.deleted === true) return null;
  const share = {
    link: data.visibility === VISIBILITY_LINK,
    members: uidsOf(data.members).length,
    withPeople: isSharedWithPeople(data, invited[id], now),
  };
  return share.link || share.withPeople ? share : null;
}

/** Takes `docs`, the documents of all of `uid`'s playlists by ID, as how its playlists are shared now. */
function setSharesFrom(uid: string, docs: Iterable<[string, DocumentData]>): Map<string, PlaylistShare> {
  const now = Date.now();
  const invited = invitedPlaylists();
  const next = new Map<string, PlaylistShare>();
  for (const [id, data] of docs) {
    const share = shareOf(id, data, invited, now);
    if (share) next.set(id, share);
  }
  loadedFor = uid;
  setShares(next);
  return next;
}

/**
 * Updates how the account's playlists are shared from their documents, as read by playlist sync,
 * and makes sure the private tabs in those shared with people can be joined through them.
 */
export async function updateShares(uid: string, docs: Map<string, DocumentData>): Promise<void> {
  if (getAccount().user?.uid !== uid) return;
  for (const [id, share] of setSharesFrom(uid, docs)) if (share.withPeople) await shareTabsThrough(id, uid);
}

/** Reloads how the signed-in account's playlists are shared. */
export async function refreshShares(): Promise<Map<string, PlaylistShare>> {
  const uid = getAccount().user?.uid;
  if (!uid) return new Map();
  // deleted ones (tombstones, kept for good) are never shared
  const snapshot = await getDocs(query(collection(db, PLAYLISTS), where('ownerUid', '==', uid), where('deleted', '==', false), limit(MAX_PLAYLISTS)));
  if (getAccount().user?.uid !== uid) return new Map();
  return setSharesFrom(
    uid,
    snapshot.docs.map((d) => [d.id, d.data()]),
  );
}

/** Reloads how one of the account's playlists is shared, after changing it. */
async function refreshShare(uid: string, id: string): Promise<void> {
  if (loadedFor !== uid) return void (await refreshShares());
  const data = (await getDoc(doc(db, PLAYLISTS, id))).data();
  if (loadedFor !== uid) return; // another account signed in meanwhile
  const share = data ? shareOf(id, data, invitedPlaylists(), Date.now()) : null;
  const next = new Map(shares);
  if (share) next.set(id, share);
  else next.delete(id);
  setShares(next);
}

/** What `select` makes of how the account's playlists are shared, kept up to date. It's run again when `key` changes. */
function useShares<T>(select: (shares: Map<string, PlaylistShare>) => T, key?: string): T {
  const [selected, setSelected] = useState(() => select(shares));
  useEffect(() => {
    setSelected(select(shares));
    const listener = (s: Map<string, PlaylistShare>) => setSelected(select(s));
    listeners.add(listener);
    return () => void listeners.delete(listener);
  }, [key]);
  return selected;
}

/**
 * How a playlist is shared now, or null if it isn't. Without Pro nothing is: the rules pause sharing
 * until the account has it again.
 */
export function usePlaylistShare(id: string): PlaylistShare | null {
  const { isPlus } = useAccount();
  const share = useShares((s) => s.get(id) ?? null, id);
  return isPlus ? share : null;
}

/** IDs of the account's playlists shared with a link, even while that's paused without Pro, since it comes back. */
export function useShareLinks(): Set<string> {
  return useShares((s) => new Set([...s].filter(([, share]) => share.link).map(([id]) => id)));
}

/** Song and artist names of the tabs that can be loaded, by the IDs given. */
export async function loadNames(tabIds: string[]): Promise<Names> {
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
function shareablePlaylist(id: string): Playlist {
  const playlist = getPlaylist(getLibrary(), id);
  if (!playlist || id === FAVORITES_ID || !isPlaylistId(id)) throw new ShareError("This playlist can't be shared.");
  return playlist;
}

/**
 * Gives the playlist's document `visibility`, uploading the playlist first if it isn't synced to the account yet, and
 * fills in names for tabs the document doesn't have names for, so people opening it see them.
 */
async function writeSharedDocument(playlist: Playlist, uid: string, visibility: string): Promise<void> {
  const { id } = playlist;
  const ref = doc(db, PLAYLISTS, id);
  const entries = playlist.entries.map((e) => ({ tabId: e.tabId, transpose: e.transpose, dateAdded: e.dateAdded }));
  const known = await getDoc(ref);
  const named = namesOf(known.data());
  const loaded = await loadNames([...entriesOf(known.data() ?? {}), ...entries].map((e) => e.tabId).filter((t) => !named.has(t)));
  // The entries are read again with the write: a sync here or on another device may have changed them while the names
  // loaded, and writing the older ones back would undo that on every device.
  await runTransaction(db, async (transaction) => {
    const data = (await transaction.get(ref)).data();
    if (!data) {
      const content = contentOf(id, playlist.title, playlist.description, entries);
      transaction.set(ref, { ...playlistDocument(uid, playlist.dateCreated, content, loaded), visibility, updatedAt: serverTimestamp() });
      return;
    }
    const names = namesOf(data);
    const change: Record<string, unknown> = {};
    if (data.visibility !== visibility) change.visibility = visibility;
    const current = entriesOf(data);
    if (current.some((e) => !names.has(e.tabId) && loaded.has(e.tabId))) {
      change.entries = current.map((e) => (names.has(e.tabId) ? e : { ...e, ...loaded.get(e.tabId) }));
    }
    if (Object.keys(change).length) transaction.update(ref, change);
  });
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
    await writeSharedDocument(playlist, uid, VISIBILITY_LINK);
    await refreshShare(uid, id);
    void onProFeatureUsed();
    return shareLink(id);
  } catch (e) {
    if (e instanceof ShareError) throw e;
    console.warn(`Couldn't share playlist ${id}`, e);
    throw new ShareError("Couldn't share the playlist. Check your internet connection and try again.");
  }
}

/** Stop sharing a playlist with a link, so the link stops working. */
export async function stopSharing(id: string): Promise<void> {
  const uid = getAccount().user?.uid;
  if (!uid || !shares.get(id)?.link) return;
  try {
    await updateDoc(doc(db, PLAYLISTS, id), { visibility: VISIBILITY_PRIVATE });
    await refreshShare(uid, id);
  } catch (e) {
    console.warn(`Couldn't stop sharing playlist ${id}`, e);
    throw new ShareError("Couldn't stop sharing the playlist. Check your internet connection and try again.");
  }
}

/**
 * Creates an invite to `target`, `invites/{secret}` = `{by, expiresAt}` under it, made by `uid`, and
 * returns its secret and when it expires (epoch milliseconds).
 */
async function createInvite(target: DocumentReference, uid: string): Promise<{ secret: string; expiresAt: number }> {
  const secret = newSecret();
  const invite = newInvite(uid, Date.now());
  await setDoc(doc(target, 'invites', secret), { by: invite.by, expiresAt: Timestamp.fromMillis(invite.expiresAt) });
  void onProFeatureUsed();
  return { secret, expiresAt: invite.expiresAt };
}

const inviteTarget = (what: InviteTarget, id: string) => doc(db, what === 'tab' ? 'tabs' : PLAYLISTS, id);
const liveInvites = () => where('expiresAt', '>', Timestamp.now());
/** Every `access/{uid}` record: the rules give each a `joinedAt`, so it filters nothing out, but every query has a where clause. */
const allAccess = () => where('joinedAt', '>', Timestamp.fromMillis(0));

/** Whether the author's tab or the owner's playlist `id` has invite links that still work. */
export async function hasLiveInvites(what: InviteTarget, id: string): Promise<boolean> {
  return !(await getDocs(query(collection(inviteTarget(what, id), 'invites'), liveInvites(), limit(1)))).empty;
}

/** The most invites read at once while cancelling them. */
const INVITES_PER_QUERY = 100;

/** Deletes the invites to `target` that match `filter`, so their links stop working. */
async function cancelInvites(target: DocumentReference, filter: QueryConstraint): Promise<void> {
  for (;;) {
    const found = await getDocs(query(collection(target, 'invites'), filter, limit(INVITES_PER_QUERY)));
    await Promise.all(found.docs.map((d) => deleteDoc(d.ref)));
    if (found.size < INVITES_PER_QUERY) return;
  }
}

/** Cancels every invite link to the author's tab or the owner's playlist `id`, whoever made it. People who joined stay. */
export async function cancelInviteLinks(what: InviteTarget, id: string): Promise<void> {
  await cancelInvites(inviteTarget(what, id), liveInvites());
  if (what === 'playlist') forgetInvites(id);
}

/**
 * A new invite link to a playlist (Pro). Whoever opens it before it expires and signs in can view
 * the playlist and the account's private tabs in it.
 */
export async function invitePlaylist(id: string): Promise<string> {
  const uid = sharerUid();
  const playlist = shareablePlaylist(id);
  try {
    const current = loadedFor === uid ? shares : await refreshShares();
    if (current.get(id)?.link) throw new ShareError('Stop sharing this playlist with a link before inviting people to it.');
    await writeSharedDocument(playlist, uid, VISIBILITY_PRIVATE);
    const { secret, expiresAt } = await createInvite(doc(db, PLAYLISTS, id), uid);
    rememberInvite(id, expiresAt);
    await shareTabsThrough(id, uid);
    await refreshShare(uid, id);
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
 * people. Whoever opens the link before it expires and signs in can view the tab.
 */
export async function inviteToTab(tab: Tab): Promise<string> {
  const uid = sharerUid();
  if (!isPrivate(tab)) throw new ShareError('Only private tabs are shared by invitation. Anyone can open this tab with its link.');
  try {
    const { secret } = await createInvite(doc(db, 'tabs', tab.id), uid);
    return inviteLink('tab', tab.id, secret);
  } catch (e) {
    if (e instanceof ShareError) throw e;
    console.warn(`Couldn't invite people to tab ${tab.id}`, e);
    throw new ShareError("Couldn't create the invite. Check your internet connection and try again.");
  }
}

/** Thrown when an invite can't be used: it expired, was deleted, or the link is wrong. */
export class InviteError extends Error {}

const deadInvite = (what: InviteTarget) => new InviteError(`This invite doesn't work any more. Ask whoever sent it for a new link to the ${what}.`);

function joinError(e: unknown, what: InviteTarget): Error {
  if (e instanceof InviteError) return e;
  if (isDeniedOrMissing(e)) return deadInvite(what);
  return new Error(`Couldn't join the ${what}. Check your internet connection and try again.`);
}

async function joinerUid(): Promise<string> {
  await loadAuth();
  const uid = getAccount().user?.uid;
  if (!uid) throw new Error('Sign in first.');
  return uid;
}

/** Who made the invite `invites/{secret}` to `target`, if it can still be used. Throws [InviteError] if not. */
async function inviteBy(target: DocumentReference, secret: string, what: InviteTarget): Promise<string> {
  const snapshot = await getDoc(doc(target, 'invites', secret));
  const check = checkInvite(snapshot.exists() ? parseInvite(snapshot.data()) : null, Date.now());
  if (check.kind === 'expired') {
    throw new InviteError(`This invite has expired. Invites last ${INVITE_LIFETIME_DAYS} days; ask whoever sent it for a new link to the ${what}.`);
  }
  if (check.kind === 'missing') throw deadInvite(what);
  return check.by;
}

/**
 * Joins `target`, a tab or a playlist, with an invite from its link, showing `name` to its owner.
 * Reads the invite (for who made it), then one batch: the access document naming the invite, and
 * this account added to `field`.
 */
async function joinWithInvite(target: DocumentReference, field: 'readers' | 'members', secret: string, name: string, what: InviteTarget): Promise<void> {
  const uid = await joinerUid();
  try {
    const invitedBy = await inviteBy(target, secret, what);
    const batch = writeBatch(db);
    batch.set(doc(target, 'access', uid), {
      ...accessDocument(uid, name, { invite: secret, invitedBy }),
      joinedAt: serverTimestamp(),
    });
    batch.update(target, { [field]: arrayUnion(uid) });
    await batch.commit();
  } catch (e) {
    console.warn(`Couldn't join ${what} ${target.id}`, e);
    throw joinError(e, what);
  }
}

/** Joins a private tab with an invite from its link, showing `name` to its author, and returns the tab. */
export async function joinTab(tabId: string, secret: string, name: string): Promise<Tab | null> {
  const id = normalizeTabId(tabId);
  await joinWithInvite(doc(db, 'tabs', id), 'readers', secret, name, 'tab');
  return refreshTab(id);
}

/** Joins a playlist with an invite from its link, showing `name` to its owner. */
export function joinPlaylist(playlistId: string, secret: string, name: string): Promise<void> {
  return joinWithInvite(doc(db, PLAYLISTS, playlistId), 'members', secret, name, 'playlist');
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
      if (!isDeniedOrMissing(e)) throw e;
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
  const snapshot = await getDocs(query(collection(db, 'tabs', tab.id, 'access'), allAccess(), limit(MAX_SHARED_WITH)));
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
  const playlist = await getDoc(doc(db, PLAYLISTS, playlistId));
  // one that isn't uploaded yet is shared with nobody, and the rules refuse reading who has access to it
  if (!playlist.exists()) return [];
  const access = await getDocs(query(collection(db, PLAYLISTS, playlistId, 'access'), allAccess(), limit(MAX_SHARED_WITH)));
  const members = uidsOf(playlist.data().members);
  return peopleWithAccess(members, access.docs.map((d) => parseAccess(d.id, d.data())), uid);
}

/**
 * Removes one person from the author's private tab: off `readers`, and their access document deleted.
 * Invites they made to it are cancelled, so they can't use one to come back.
 */
export async function removeTabReader(tab: Tab, readerUid: string): Promise<void> {
  await cancelInvites(doc(db, 'tabs', tab.id), where('by', '==', readerUid));
  const batch = writeBatch(db);
  batch.update(doc(db, 'tabs', tab.id), { readers: arrayRemove(readerUid), updated_at: serverTimestamp() });
  batch.delete(doc(db, 'tabs', tab.id, 'access', readerUid));
  await batch.commit();
  await refreshTab(tab.id);
}

/**
 * Removes one person from a playlist the account owns: off the account's private and pending tabs
 * they joined through it, then off `members` with their access document deleted, then off those
 * tabs again in case they joined one in between. Their tabs go first, so if removing them fails
 * partway they're still listed and it can be tried again.
 */
export async function removePlaylistMember(playlistId: string, memberUid: string): Promise<void> {
  const uid = getAccount().user?.uid;
  if (!uid) throw new ShareError('Sign in first.');
  await removeFromTabsSharedThrough(playlistId, memberUid, uid);
  const batch = writeBatch(db);
  batch.update(doc(db, PLAYLISTS, playlistId), { members: arrayRemove(memberUid) });
  batch.delete(doc(db, PLAYLISTS, playlistId, 'access', memberUid));
  await batch.commit();
  await removeFromTabsSharedThrough(playlistId, memberUid, uid);
  await refreshShare(uid, playlistId).catch(() => undefined);
}

/**
 * Takes `memberUid` off `uid`'s private and pending tabs that they joined through the playlist:
 * those in it, and those saved in this browser that were taken out of it but still share through it.
 */
async function removeFromTabsSharedThrough(playlistId: string, memberUid: string, uid: string): Promise<void> {
  const inPlaylist = new Set(getPlaylist(getLibrary(), playlistId)?.entries.map((e) => e.tabId) ?? []);
  const saved = [...(await fetchTabs([...inPlaylist])).values()];
  const elsewhere = await findSavedTabs((tab) => tab.sharedVia.includes(playlistId)).catch(() => []);
  const own = tabsSharedThrough([...saved, ...elsewhere], new Set([...saved].map((tab) => tab.id)), playlistId, uid);
  // who can read them now, not when they were saved here, since people join the tabs from their own devices
  const tabs = await refreshTabs(own);
  for (const tab of tabs.values()) {
    if (!canEditDirectly(tab, uid) || tab.status === REJECTED || !tab.readers.includes(memberUid)) continue;
    const access = await getDoc(doc(db, 'tabs', tab.id, 'access', memberUid));
    if (!cameThroughPlaylist(access.exists() ? parseAccess(memberUid, access.data()) : null, playlistId)) continue;
    await removeTabReader(tab, memberUid);
  }
}
