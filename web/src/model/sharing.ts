/**
 * Private tabs and sharing them, and private playlists, with specific people through invite links.
 * Pure logic shared by the pages and `account/sharing.ts`; the app mirrors it in `SharingRules`
 * (shared Kotlin), so keep the two in step.
 *
 * - A private tab is a `tabs/{id}` document with `status: 'private'`, readable by the uids in its
 *   `readers` (always including the author).
 * - A private playlist with `members` is shared with those people.
 * - An invite is a random secret in a link, and the ID of an `invites/{secret}` document under the
 *   tab or playlist, holding who made it and when it expires. Joining reads it (to show "expired"
 *   and to learn `by`), then in one batch writes an `access/{uid}` document naming the invite (or,
 *   for a tab, the playlist it was shared through) and adds the joiner to `readers` or `members`;
 *   the Firestore rules check the two together.
 */
import { strings } from './parse';
import { VISIBILITY_LINK } from './remotePlaylists';
import { PENDING, PRIVATE, REJECTED, type Tab, type TabStatus } from './tab';

/**
 * How long an invite link works. The Firestore rules' `maxInviteLifetime()` and the app's
 * `SharingRules` have the same value; change all three together.
 */
export const INVITE_LIFETIME_DAYS = 7;
export const INVITE_LIFETIME_MS = INVITE_LIFETIME_DAYS * 24 * 60 * 60 * 1000;
/**
 * How much earlier than the full lifetime invites expire, so a device clock running a little fast
 * doesn't put the expiry past what the rules allow.
 */
const EXPIRY_MARGIN_MS = 5 * 60 * 1000;

/** The most people a private tab or playlist can be shared with (the rules' `maxSharedWith()`). */
export const MAX_SHARED_WITH = 50;
/** The most playlists a private tab can be shared through. */
export const MAX_SHARED_VIA = 20;
/** The longest name someone can show the owner when they join. */
export const MAX_NAME_LENGTH = 100;

/** Where the links people share lead, whichever host the site is open on. */
export const LINK_ORIGIN = 'https://tabslite.com';
const SECRET_BYTES = 32;

/** 32 random bytes, base64url without padding (43 characters). */
export function newSecret(bytes: Uint8Array = crypto.getRandomValues(new Uint8Array(SECRET_BYTES))): string {
  let binary = '';
  for (const b of bytes) binary += String.fromCharCode(b);
  return btoa(binary).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
}

/** Whether `text` has the shape of an invite secret. */
export function isSecret(text: string): boolean {
  return /^[A-Za-z0-9_-]{43}$/.test(text);
}

/** When an invite made at `now` expires (epoch milliseconds). */
export function inviteExpiry(now: number): number {
  return now + INVITE_LIFETIME_MS - EXPIRY_MARGIN_MS;
}

export type InviteTarget = 'tab' | 'playlist';

export function inviteLink(target: InviteTarget, id: string, secret: string): string {
  return `${LINK_ORIGIN}/${target}/${encodeURIComponent(id)}?invite=${encodeURIComponent(secret)}`;
}

/**
 * The invite in a tab or playlist link, or null if it isn't one. Any origin, so local builds work too.
 * The pages read the link's parts from the router instead; this is kept in step with `SharingRules`.
 */
export function parseInviteLink(url: string): { target: InviteTarget; id: string; secret: string } | null {
  let parsed: URL;
  try {
    parsed = new URL(url);
  } catch {
    return null;
  }
  const match = parsed.pathname.match(/^\/(tab|playlist)\/([^/]+)\/?$/);
  const secret = parsed.searchParams.get('invite');
  if (!match || !secret || !isSecret(secret)) return null;
  return { target: match[1] as InviteTarget, id: decodeURIComponent(match[2]), secret };
}

export interface Invite {
  /** Epoch milliseconds */
  expiresAt: number;
  /** The uid of whoever made it */
  by: string;
}

/** Reads an `invites/{secret}` document. Firestore Timestamps, Dates and numbers are accepted for `expiresAt`. */
export function parseInvite(data: Record<string, unknown> | undefined): Invite | null {
  const expiresAt = toMillis(data?.expiresAt);
  if (!data || expiresAt === null || typeof data.by !== 'string') return null;
  return { expiresAt, by: data.by };
}

function toMillis(value: unknown): number | null {
  if (typeof value === 'number') return value;
  if (value instanceof Date) return value.getTime();
  if (value && typeof (value as { toMillis?: unknown }).toMillis === 'function') return (value as { toMillis: () => number }).toMillis();
  return null;
}

/** The `invites/{secret}` document for a new invite made by `by` at `now` (`expiresAt` in epoch milliseconds). */
export function newInvite(by: string, now: number): Invite {
  return { by, expiresAt: inviteExpiry(now) };
}

export type InviteCheck = { kind: 'live'; by: string } | { kind: 'expired' } | { kind: 'missing' };

/** Whether an invite can still be used to join, from its document (or null if there isn't one). */
export function checkInvite(invite: Invite | null, now: number): InviteCheck {
  if (!invite) return { kind: 'missing' };
  return invite.expiresAt > now ? { kind: 'live', by: invite.by } : { kind: 'expired' };
}

/** The name someone joining shows the owner, tidied: trimmed, single spaces, at most `MAX_NAME_LENGTH`. */
export function normalizeName(name: string): string {
  return name.trim().replace(/\s+/g, ' ').slice(0, MAX_NAME_LENGTH).trim();
}

/** Why `name` can't be used to join, or null if it can. */
export function validateName(name: string): string | null {
  return normalizeName(name) ? null : 'Enter a name so the owner knows who you are.';
}

/** The name to suggest when joining: the account's display name, if it has one. */
export function suggestedName(displayName: string | null | undefined): string {
  return normalizeName(displayName ?? '');
}

/**
 * The `access/{uid}` document for joining a tab or playlist, without `joinedAt` (the server's
 * time): with an invite (its secret, and `by` from the invite's document), or for a tab, through
 * the playlist `playlist` that shares it.
 */
export function accessDocument(
  uid: string,
  name: string,
  via: { invite: string; invitedBy: string } | { playlist: string },
): { uid: string; name: string; invite?: string; invitedBy?: string; playlist?: string } {
  return { uid, name: normalizeName(name), ...via };
}

/** How someone got access to a tab or playlist, read from its `access/{uid}` document. */
export interface Access {
  uid: string;
  name: string;
  /** Epoch milliseconds, or 0 if unknown */
  joinedAt: number;
  /** The playlist a tab was shared through, if it was */
  playlist: string | null;
}

export function parseAccess(id: string, data: Record<string, unknown>): Access {
  return {
    uid: typeof data.uid === 'string' ? data.uid : id,
    name: typeof data.name === 'string' ? data.name : '',
    joinedAt: toMillis(data.joinedAt) ?? 0,
    playlist: typeof data.playlist === 'string' ? data.playlist : null,
  };
}

/**
 * The people with access, for the owner's list: everyone in `uids` except the owner, with the
 * name from their access document. People without one (it was deleted) are listed without a name.
 * Sorted by name, then when they joined.
 */
export function peopleWithAccess(uids: string[], access: Access[], ownerUid: string): Access[] {
  const byUid = new Map(access.map((a) => [a.uid, a]));
  return [...new Set(uids)]
    .filter((uid) => uid !== ownerUid)
    .map((uid) => byUid.get(uid) ?? { uid, name: '', joinedAt: 0, playlist: null })
    .sort((a, b) => (a.name || '￿').localeCompare(b.name || '￿') || a.joinedAt - b.joinedAt);
}

/** The tab fields sharing needs. */
export type PrivateTabInfo = Pick<Tab, 'id' | 'status' | 'readers' | 'sharedVia' | 'contributorUid'>;

export function isPrivate(tab: Pick<PrivateTabInfo, 'status'>): boolean {
  return tab.status === PRIVATE;
}

/** Whether `uid` wrote the tab. */
export function isAuthor(tab: Pick<PrivateTabInfo, 'contributorUid'>, uid: string | null | undefined): boolean {
  return !!uid && tab.contributorUid === uid;
}

/** What `uid` is to a private tab they can open: null while nobody is signed in, as before the session is restored. */
export function sharingRole(tab: Pick<PrivateTabInfo, 'contributorUid'>, uid: string | null | undefined): 'author' | 'reader' | null {
  if (!uid) return null;
  return isAuthor(tab, uid) ? 'author' : 'reader';
}

/** Whether a private tab is shared with anyone besides its author. Not used by the pages; kept in step with `SharingRules`. */
export function isSharedWithOthers(tab: Pick<PrivateTabInfo, 'status' | 'readers'>): boolean {
  return isPrivate(tab) && tab.readers.length > 1;
}

/** The statuses an author can move their own tab to from `status`: submitting it for review (again, if it was declined), or making it private. */
export function nextStatuses(status: Tab['status']): TabStatus[] {
  if (status === PRIVATE) return [PENDING];
  if (status === PENDING) return [PRIVATE];
  if (status === REJECTED) return [PENDING, PRIVATE];
  return [];
}

/** Whether `uid` can edit the tab directly, rather than suggesting a fix: their own tab while it's private or pending, or once it's declined. */
export function canEditDirectly(tab: Pick<PrivateTabInfo, 'status' | 'contributorUid'>, uid: string | null | undefined): boolean {
  return isAuthor(tab, uid) && (tab.status === PRIVATE || tab.status === PENDING || tab.status === REJECTED);
}

/** A change an author can make to where their tab is: publish it without review (admins), submit it for review, or take it back from review. */
export type StatusAction = 'publish' | 'submit' | 'takeBack';

/** What `uid` can do about their own tab's review, in the order it's offered: nothing once it's declined or public, or for anyone else's tab. */
export function statusActions(tab: Pick<PrivateTabInfo, 'status' | 'contributorUid'>, uid: string | null | undefined, isAdmin: boolean): StatusAction[] {
  if (!canEditDirectly(tab, uid) || tab.status === REJECTED) return [];
  if (tab.status === PRIVATE) return [isAdmin ? 'publish' : 'submit'];
  return isAdmin ? ['publish', 'takeBack'] : ['takeBack'];
}

/**
 * The tabs of a playlist shared with people that need `playlistId` added to their `shared_via`,
 * so members can join them: `owner`'s own private tabs that don't list it yet and have room.
 */
export function tabsToShareVia(tabs: PrivateTabInfo[], playlistId: string, owner: string): string[] {
  return [
    ...new Set(
      tabs
        .filter((t) => isPrivate(t) && isAuthor(t, owner) && !t.sharedVia.includes(playlistId) && t.sharedVia.length < MAX_SHARED_VIA)
        .map((t) => t.id),
    ),
  ];
}

/**
 * The playlist entries a member should try to join through the playlist: those whose tabs didn't
 * load, so they're private tabs the member can't read yet (or tabs that are gone).
 */
export function tabsToJoin(tabIds: string[], loaded: Set<string>, alreadyTried: Set<string> = new Set()): string[] {
  return [...new Set(tabIds)].filter((id) => !loaded.has(id) && !alreadyTried.has(id));
}

/** Whether a playlist document is shared with specific people (`members` isn't empty). */
export function hasMembers(data: Record<string, unknown> | undefined): boolean {
  return Array.isArray(data?.members) && data.members.length > 0;
}

/** The uids in a document's `members` or `readers`. */
export function uidsOf(value: unknown): string[] {
  return strings(value);
}

/**
 * Whether tabs added to a playlist should be shared through it: it has members, or this browser
 * made an invite to it that may still be used (`invitedUntil`, epoch milliseconds).
 */
export function isSharedWithPeople(data: Record<string, unknown> | undefined, invitedUntil: number | undefined, now: number): boolean {
  if (!data || data.deleted === true || data.visibility === VISIBILITY_LINK) return false;
  return hasMembers(data) || (invitedUntil ?? 0) > now;
}

/** Whether `uid` is a member of a playlist document that isn't deleted. */
export function isMember(data: Record<string, unknown> | undefined, uid: string | null | undefined): boolean {
  return !!uid && !!data && data.deleted !== true && uidsOf(data.members).includes(uid);
}

/**
 * The tabs someone removed from `playlistId` may have joined through it: `owner`'s private and
 * pending tabs (a pending tab keeps its readers for when its review is cancelled) that are in it
 * (`inPlaylist`) or still share through it after being taken out. Not declined ones, whose readers the
 * server only lets change once they're submitted again or made private.
 */
export function tabsSharedThrough(tabs: PrivateTabInfo[], inPlaylist: ReadonlySet<string>, playlistId: string, owner: string): string[] {
  return [
    ...new Set(
      tabs.filter((t) => canEditDirectly(t, owner) && t.status !== REJECTED && (inPlaylist.has(t.id) || t.sharedVia.includes(playlistId))).map((t) => t.id),
    ),
  ];
}

/**
 * Whether an access document says `uid` got into a tab through `playlistId`, so removing them from
 * the playlist also removes them from the tab.
 */
export function cameThroughPlaylist(access: Access | null, playlistId: string): boolean {
  return !!access && access.playlist === playlistId;
}
