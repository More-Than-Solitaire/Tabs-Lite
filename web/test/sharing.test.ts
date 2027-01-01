import { describe, expect, it } from 'vitest';
import {
  accessDocument,
  cameThroughPlaylist,
  canEditDirectly,
  checkInvite,
  INVITE_LIFETIME_MS,
  inviteExpiry,
  inviteLink,
  isMember,
  isSecret,
  isSharedWithOthers,
  isSharedWithPeople,
  MAX_NAME_LENGTH,
  MAX_SHARED_VIA,
  newInvite,
  newSecret,
  nextStatuses,
  normalizeName,
  parseAccess,
  parseInvite,
  parseInviteLink,
  peopleWithAccess,
  sharingRole,
  statusActions,
  suggestedName,
  tabsToJoin,
  tabsSharedThrough,
  tabsToShareVia,
  validateName,
  type PrivateTabInfo,
} from '../src/model/sharing';

const DAY = 24 * 60 * 60 * 1000;

describe('invite secrets', () => {
  it('encodes 32 bytes as unpadded base64url', () => {
    const bytes = new Uint8Array(32).map((_, i) => (i * 37 + 251) % 256);
    const secret = newSecret(bytes);
    expect(secret).toHaveLength(43);
    expect(secret).not.toMatch(/[+/=]/);
    expect(isSecret(secret)).toBe(true);
    // round trip through standard base64
    const decoded = Uint8Array.from(atob(secret.replace(/-/g, '+').replace(/_/g, '/') + '='), (c) => c.charCodeAt(0));
    expect([...decoded]).toEqual([...bytes]);
  });

  it('uses - and _ where base64 has + and /', () => {
    expect(newSecret(new Uint8Array(32).fill(0xfb))).toMatch(/^[-_A-Za-z0-9]+$/);
    expect(newSecret(new Uint8Array(32).fill(0xfb))).toContain('-');
    expect(newSecret(new Uint8Array(32).fill(0xff))).toContain('_');
  });

  it('makes a different secret each time', () => {
    expect(newSecret()).not.toBe(newSecret());
    expect(isSecret(newSecret())).toBe(true);
  });

  it('rejects text that is not a secret', () => {
    expect(isSecret('')).toBe(false);
    expect(isSecret('a'.repeat(42))).toBe(false);
    expect(isSecret('a'.repeat(44))).toBe(false);
    expect(isSecret('a'.repeat(42) + '=')).toBe(false);
    expect(isSecret('a'.repeat(42) + '+')).toBe(false);
  });

});

describe('invite links', () => {
  const secret = newSecret(new Uint8Array(32).fill(7));

  it('builds tab and playlist links', () => {
    expect(inviteLink('tab', 'abc', secret)).toBe(`https://tabslite.com/tab/abc?invite=${secret}`);
    expect(inviteLink('playlist', '0123456789abcdef0123456789abcdef', secret)).toBe(
      `https://tabslite.com/playlist/0123456789abcdef0123456789abcdef?invite=${secret}`,
    );
  });

  it('parses the links it builds', () => {
    expect(parseInviteLink(inviteLink('tab', 'abc', secret))).toEqual({ target: 'tab', id: 'abc', secret });
    expect(parseInviteLink(inviteLink('playlist', 'p1', secret))).toEqual({ target: 'playlist', id: 'p1', secret });
  });

  it('parses links on other origins and with a trailing slash', () => {
    expect(parseInviteLink(`http://localhost:5173/tab/abc/?invite=${secret}`)).toEqual({ target: 'tab', id: 'abc', secret });
  });

  it('ignores links without a valid invite', () => {
    expect(parseInviteLink('https://tabslite.com/tab/abc')).toBeNull();
    expect(parseInviteLink('https://tabslite.com/tab/abc?invite=short')).toBeNull();
    expect(parseInviteLink(`https://tabslite.com/song/abc?invite=${secret}`)).toBeNull();
    expect(parseInviteLink('not a url')).toBeNull();
  });
});

describe('invites', () => {
  const now = 1_800_000_000_000;

  it('expires a little under seven days after it is made', () => {
    expect(INVITE_LIFETIME_MS).toBe(7 * DAY);
    expect(inviteExpiry(now)).toBeLessThanOrEqual(now + 7 * DAY);
    expect(inviteExpiry(now)).toBeGreaterThan(now + 7 * DAY - 60 * 60 * 1000);
  });

  it('records who made it and when it expires', () => {
    expect(newInvite('me', now)).toEqual({ by: 'me', expiresAt: inviteExpiry(now) });
  });

  it('reads Timestamps, Dates and numbers, and rejects malformed documents', () => {
    expect(parseInvite({ expiresAt: { toMillis: () => 5 }, by: 'u1' })).toEqual({ expiresAt: 5, by: 'u1' });
    expect(parseInvite({ expiresAt: new Date(6), by: 'u2' })).toEqual({ expiresAt: 6, by: 'u2' });
    expect(parseInvite({ expiresAt: 7, by: 'u3' })).toEqual({ expiresAt: 7, by: 'u3' });
    expect(parseInvite({ expiresAt: 7 })).toBeNull();
    expect(parseInvite({ by: 'u' })).toBeNull();
    expect(parseInvite(undefined)).toBeNull();
  });

  it('can be used until it expires', () => {
    expect(checkInvite({ expiresAt: now + 1, by: 'u' }, now)).toEqual({ kind: 'live', by: 'u' });
    expect(checkInvite({ expiresAt: now, by: 'u' }, now)).toEqual({ kind: 'expired' });
    expect(checkInvite(null, now)).toEqual({ kind: 'missing' });
  });
});

describe('joining', () => {
  it('tidies the name the owner sees', () => {
    expect(normalizeName('  Ada   Lovelace \n')).toBe('Ada Lovelace');
    expect(normalizeName('x'.repeat(150))).toHaveLength(MAX_NAME_LENGTH);
    expect(validateName('   ')).not.toBeNull();
    expect(validateName('Ada')).toBeNull();
    expect(suggestedName(null)).toBe('');
    expect(suggestedName(' Ada ')).toBe('Ada');
  });

  it('writes the access document for an invite or a playlist', () => {
    expect(accessDocument('me', ' Ada ', { invite: 'secret', invitedBy: 'owner' })).toEqual({
      uid: 'me',
      name: 'Ada',
      invite: 'secret',
      invitedBy: 'owner',
    });
    expect(accessDocument('me', 'Ada', { playlist: 'p' })).toEqual({ uid: 'me', name: 'Ada', playlist: 'p' });
  });

  it('tries joining the tabs that did not load, once each', () => {
    expect(tabsToJoin(['a', 'b', 'c', 'b'], new Set(['a']))).toEqual(['b', 'c']);
    expect(tabsToJoin(['a', 'b', 'c'], new Set(['a']), new Set(['c']))).toEqual(['b']);
  });

  it('knows the members of a playlist', () => {
    expect(isMember({ members: ['a', 'b'] }, 'b')).toBe(true);
    expect(isMember({ members: ['a'] }, 'b')).toBe(false);
    expect(isMember({ members: ['b'], deleted: true }, 'b')).toBe(false);
    expect(isMember({ members: ['b'] }, null)).toBe(false);
  });
});

describe('private tabs', () => {
  it('takes nobody for its author or a reader until the session is restored', () => {
    const tab = { contributorUid: 'alice' };
    expect(sharingRole(tab, undefined)).toBeNull();
    expect(sharingRole(tab, 'alice')).toBe('author');
    expect(sharingRole(tab, 'bob')).toBe('reader');
  });

  const tab = (change: Partial<PrivateTabInfo>): PrivateTabInfo => ({
    id: 't',
    status: 'private',
    readers: ['owner'],
    sharedVia: [],
    contributorUid: 'owner',
    ...change,
  });

  it('moves between private and pending only', () => {
    expect(nextStatuses('private')).toEqual(['pending']);
    expect(nextStatuses('pending')).toEqual(['private']);
    expect(nextStatuses('approved')).toEqual([]);
    expect(nextStatuses('takedown')).toEqual([]);
  });

  it('submits a declined tab again, or makes it private', () => {
    expect(nextStatuses('rejected')).toEqual(['pending', 'private']);
  });

  it('lets the author edit their tab unless it is approved', () => {
    expect(canEditDirectly(tab({}), 'owner')).toBe(true);
    expect(canEditDirectly(tab({ status: 'pending' }), 'owner')).toBe(true);
    expect(canEditDirectly(tab({ status: 'rejected' }), 'owner')).toBe(true);
    expect(canEditDirectly(tab({ status: 'approved' }), 'owner')).toBe(false);
    expect(canEditDirectly(tab({}), 'reader')).toBe(false);
    expect(canEditDirectly(tab({}), null)).toBe(false);
  });

  it("offers the author what they can do about their tab's review, and publishing to admins", () => {
    const offered = (status: PrivateTabInfo['status'], isAdmin = false, uid = 'owner') => statusActions(tab({ status }), uid, isAdmin);
    expect(offered('private')).toEqual(['submit']);
    expect(offered('private', true)).toEqual(['publish']);
    expect(offered('pending')).toEqual(['takeBack']);
    expect(offered('pending', true)).toEqual(['publish', 'takeBack']);
    for (const status of ['rejected', 'approved'] as const) expect(offered(status, true)).toEqual([]);
    expect(offered('private', true, 'reader')).toEqual([]);
  });

  it('is shared with others once it has another reader', () => {
    expect(isSharedWithOthers(tab({}))).toBe(false);
    expect(isSharedWithOthers(tab({ readers: ['owner', 'friend'] }))).toBe(true);
    expect(isSharedWithOthers(tab({ status: 'pending', readers: ['owner', 'friend'] }))).toBe(false);
  });

  it("adds a shared playlist to the owner's own private tabs that don't list it", () => {
    const full = Array.from({ length: MAX_SHARED_VIA }, (_, i) => `p${i}`);
    const tabs = [
      tab({ id: 'mine' }),
      tab({ id: 'listed', sharedVia: ['P'] }),
      tab({ id: 'public', status: 'approved' }),
      tab({ id: 'theirs', contributorUid: 'someone' }),
      tab({ id: 'full', sharedVia: full }),
      tab({ id: 'mine' }),
    ];
    expect(tabsToShareVia(tabs, 'P', 'owner')).toEqual(['mine']);
  });

  it("checks the owner's private and pending tabs in or shared through a playlist when someone leaves it", () => {
    const tabs = [
      tab({ id: 'in' }),
      tab({ id: 'pending', status: 'pending' }),
      tab({ id: 'taken-out', sharedVia: ['P'] }),
      tab({ id: 'other-playlist', sharedVia: ['Q'] }),
      tab({ id: 'public', status: 'approved' }),
      tab({ id: 'theirs', contributorUid: 'someone' }),
    ];
    const inPlaylist = new Set(['in', 'pending', 'public', 'theirs']);
    expect(tabsSharedThrough(tabs, inPlaylist, 'P', 'owner')).toEqual(['in', 'pending', 'taken-out']);
  });
});

describe('playlists shared with people', () => {
  const now = 1_800_000_000_000;

  it('counts members, and invites this browser made that may still be used', () => {
    expect(isSharedWithPeople({ members: ['a'] }, undefined, now)).toBe(true);
    expect(isSharedWithPeople({ members: [] }, now + 1, now)).toBe(true);
    expect(isSharedWithPeople({ members: [] }, now, now)).toBe(false);
    expect(isSharedWithPeople({}, undefined, now)).toBe(false);
    expect(isSharedWithPeople({ members: ['a'], deleted: true }, undefined, now)).toBe(false);
    expect(isSharedWithPeople({ members: [], visibility: 'link' }, now + 1, now)).toBe(false);
    expect(isSharedWithPeople(undefined, now + 1, now)).toBe(false);
  });
});

describe('access lists', () => {
  it('reads access documents', () => {
    expect(parseAccess('u1', { uid: 'u1', name: 'Ada', joinedAt: { toMillis: () => 3 }, invite: 's' })).toEqual({
      uid: 'u1',
      name: 'Ada',
      joinedAt: 3,
      playlist: null,
    });
    expect(parseAccess('u2', { playlist: 'p' })).toEqual({ uid: 'u2', name: '', joinedAt: 0, playlist: 'p' });
  });

  it('lists everyone but the owner, by name, with people without a name last', () => {
    const access = [
      { uid: 'b', name: 'Bea', joinedAt: 2, playlist: null },
      { uid: 'a', name: 'Al', joinedAt: 1, playlist: null },
      { uid: 'gone', name: 'Gone', joinedAt: 1, playlist: null },
    ];
    expect(peopleWithAccess(['owner', 'b', 'x', 'a', 'a'], access, 'owner').map((p) => p.uid)).toEqual(['a', 'b', 'x']);
  });

  it('knows who came in through a playlist', () => {
    expect(cameThroughPlaylist({ uid: 'u', name: '', joinedAt: 0, playlist: 'p' }, 'p')).toBe(true);
    expect(cameThroughPlaylist({ uid: 'u', name: '', joinedAt: 0, playlist: null }, 'p')).toBe(false);
    expect(cameThroughPlaylist(null, 'p')).toBe(false);
  });
});
