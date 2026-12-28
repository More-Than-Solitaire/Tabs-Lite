/**
 * Pro that someone sponsors for everyone, or an admin for one account, as in the app's `Sponsorship` and `SponsorshipRepository`: who sponsors it,
 * and when the dialog that says so shows. Keep both in step.
 */

/** Someone paying for Tabs Lite Pro for every account (`sponsorships/{id}`) */
export interface Sponsorship {
  /** The same for every year of one that renews */
  id: string;
  /** Null until the maintainer has approved it */
  name: string | null;
  /** The end of the last year paid for */
  endsAt: Date;
  /** When everyone's Pro from it stops, a few days after `endsAt` while it renews */
  proUntil: Date;
}

/** Pro an admin sponsors for one account, from its entitlement */
export interface AccountSponsorship {
  /** Different each time the account is sponsored */
  id: string;
  /** Who to say it's from ("Tabs Lite staff"), or null to say nothing */
  name: string | null;
  /** When it ends */
  until: Date;
}

/** The dialog that says who sponsors the Pro the user has */
export interface SponsorNotice {
  /** The approved names of everyone who sponsors Pro now, or of who sponsors it for this account; at least one */
  names: string[];
  /** When the last of their sponsorships ends */
  until: Date;
  /** The sponsorships in it, which Thanks goes to */
  ids: string[];
  /** Whether it's sponsored for only this account, rather than for everyone */
  forAccount: boolean;
}

/** The parts of an entitlement that say whose Pro it is; missing in ones saved before sponsorships existed */
export interface ProOwner {
  /** When the Pro someone sponsors for everyone ends, or null if the account has none */
  sponsoredUntil?: Date | null;
  /** The Pro an admin sponsors for only this account, or null if it has none */
  accountSponsorship?: AccountSponsorship | null;
  /** Whether this account sponsors Pro for everyone */
  isSponsor?: boolean;
  /** When the account's own Pro ends, from whichever other source lasts longest; null if it has none */
  ownProUntil?: Date | null;
  /** Whether a store subscription may renew it, which earns it `RENEWAL_GRACE_MS`. Missing in ones saved before it existed. */
  renews?: boolean;
}

/** How long past its end a renewing subscription still gives Pro, in ms (the app's `RENEWAL_GRACE`) */
export const RENEWAL_GRACE_MS = 10 * 60 * 1000;

/** When Pro paid until `end` goes off: a renewing subscription's renewal takes a while to arrive, and Pro stays on meanwhile */
export function proEndsAt(end: Date, renews = false): Date {
  return renews ? new Date(end.getTime() + RENEWAL_GRACE_MS) : end;
}

/** The account's own sponsorship, or null if it has ended */
export function accountSponsorship(e: ProOwner | null, now = new Date()): AccountSponsorship | null {
  return e?.accountSponsorship && e.accountSponsorship.until > now ? e.accountSponsorship : null;
}

/** Whether the account has the Pro someone sponsors for everyone, with or without other Pro */
function hasProForEveryone(e: ProOwner | null, now: Date): boolean {
  return !!e?.sponsoredUntil && e.sponsoredUntil > now;
}

/** Whether the account has Pro only because someone sponsors it, for everyone or for this account */
export function isOnlySponsored(e: ProOwner | null, now = new Date()): boolean {
  if (!e || (!hasProForEveryone(e, now) && !accountSponsorship(e, now))) return false;
  return !(e.ownProUntil && proEndsAt(e.ownProUntil, e.renews) > now);
}

/** The date to show for its end: while a renewal is late, the paid year is already over but Pro isn't */
export function shownEnd(s: Sponsorship, now = new Date()): Date {
  return s.endsAt > now ? s.endsAt : s.proUntil;
}

/** When the last of the active ones ends, or null if none is active */
export function sponsoredUntil(sponsorships: Sponsorship[], now = new Date()): Date | null {
  const ends = sponsorships.filter((s) => s.proUntil > now).map((s) => shownEnd(s, now).getTime());
  return ends.length ? new Date(Math.max(...ends)) : null;
}

/** The approved names of the active ones */
export function sponsorNames(sponsorships: Sponsorship[], now = new Date()): string[] {
  return sponsorships.filter((s) => s.proUntil > now && s.name).map((s) => s.name!);
}

/**
 * The notice to show an account when the site opens or it uses a Pro feature, or null: it shows only to those whose Pro is only sponsored,
 * once a name is approved, and again when there's one this browser hasn't shown (`shownIds`). Who sponsors it for only
 * this account comes first.
 */
export function noticeFor(owner: ProOwner | null, sponsorships: Sponsorship[], shownIds: string[], now = new Date()): SponsorNotice | null {
  if (!isOnlySponsored(owner, now)) return null;
  const own = accountSponsorship(owner, now);
  if (own?.name && !shownIds.includes(own.id)) return { names: [own.name], until: own.until, ids: [own.id], forAccount: true };
  if (owner?.isSponsor || !hasProForEveryone(owner, now)) return null;
  const named = sponsorships.filter((s) => s.proUntil > now && s.name);
  if (!named.some((s) => !shownIds.includes(s.id))) return null;
  return { names: sponsorNames(named, now), until: sponsoredUntil(named, now)!, ids: named.map((s) => s.id), forAccount: false };
}

/** Names as a list: "Sam", "Sam and Kim", "Sam, Kim and Lee" */
export function joinNames(names: string[]): string {
  return names.length < 2 ? names.join() : `${names.slice(0, -1).join(', ')} and ${names[names.length - 1]}`;
}

/** Longest sponsor name the backend accepts */
export const MAX_SPONSOR_NAME = 40;

/** Whether a name can be shown as a sponsor's once it's approved, by the backend's rules (`cleanSponsorName`) */
export function isUsableSponsorName(name: string): boolean {
  const trimmed = name.trim();
  if (!trimmed || [...trimmed].length > MAX_SPONSOR_NAME) return false;
  return !/[\p{Cc}\p{Cf}\p{Zl}\p{Zp}]/u.test(trimmed) && !/:\/\/|www\.|@|\S\.\p{L}{2,}/iu.test(trimmed);
}

/** A date as the pages show it, such as December 24, 2027 */
export const longDate = (date: Date) => date.toLocaleDateString(undefined, { dateStyle: 'long' });
