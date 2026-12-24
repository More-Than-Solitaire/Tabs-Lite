/**
 * Pro that someone sponsors for everyone, as in the app's `Sponsorship` and `SponsorshipRepository`: who sponsors it,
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

/** The dialog that says who sponsors the Pro the user has */
export interface SponsorNotice {
  /** The approved names of everyone who sponsors Pro now, at least one */
  names: string[];
  /** When the last of their sponsorships ends */
  until: Date;
  /** The sponsorships in it, which Thanks goes to */
  ids: string[];
}

/** The parts of an entitlement that say whose Pro it is; missing in ones saved before sponsorships existed */
export interface ProOwner {
  /** When the Pro someone sponsors for everyone ends, or null if the account has none */
  sponsoredUntil?: Date | null;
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

/** Whether the account has Pro only because someone sponsors it for everyone */
export function isOnlySponsored(e: ProOwner | null, now = new Date()): boolean {
  return !!e?.sponsoredUntil && e.sponsoredUntil > now && !(e.ownProUntil && proEndsAt(e.ownProUntil, e.renews) > now);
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
 * The notice to show an account that uses a Pro feature, or null: it shows only to those whose Pro is only sponsored,
 * once a name is approved, and again when there's one this browser hasn't shown (`shownIds`).
 */
export function noticeFor(owner: ProOwner | null, sponsorships: Sponsorship[], shownIds: string[], now = new Date()): SponsorNotice | null {
  if (!isOnlySponsored(owner, now) || owner?.isSponsor) return null;
  const named = sponsorships.filter((s) => s.proUntil > now && s.name);
  if (!named.some((s) => !shownIds.includes(s.id))) return null;
  return { names: sponsorNames(named, now), until: sponsoredUntil(named, now)!, ids: named.map((s) => s.id) };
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
