import { isObject, str, strings } from './parse';

export const APPROVED = 'approved';
export const PENDING = 'pending';
/** Readable only by the uids in `readers` (see sharing.ts) */
export const PRIVATE = 'private';
/** Taken down after a copyright notice: readable only by its signed-in author */
export const TAKEDOWN = 'takedown';
/** Declined by moderators: readable only by its signed-in author, who can change it and submit it again */
export const REJECTED = 'rejected';

const TAB_STATUSES = [APPROVED, PENDING, PRIVATE, TAKEDOWN, REJECTED] as const;
export type TabStatus = (typeof TAB_STATUSES)[number];

/** A tab as stored in the Firestore `tabs` collection (subset of `TabRequestType`). */
export interface Tab {
  id: string;
  songId: string;
  songName: string;
  artistName: string;
  artistId: string;
  /** "Chords" or "Tabs", or an old combined name like "Ukulele Chords"; `typeOf` reads it with `instrument` */
  type: string;
  /** The instrument it's written for (`ukulele`, `bass`, `drums`, …); blank for guitar */
  instrument: string;
  part: string;
  version: number;
  votes: number;
  rating: number;
  capo: number;
  tuning: string;
  tonality: string;
  difficulty: string;
  versionDescription: string;
  content: string;
  /** Blank on copies saved before tabs had a status here */
  status: TabStatus | '';
  /** Who can read a private tab, including its author */
  readers: string[];
  /** Playlists whose members can add themselves to a private tab */
  sharedVia: string[];
  /** The uid of the account that wrote it, or "0" for tabs without a signed-in author */
  contributorUid: string;
}

/** Reads a `tabs` document. `documentId` is used when the document has no `id` field of its own. */
export function toTab(d: Record<string, unknown>, documentId = ''): Tab {
  return {
    id: str(d.id) || documentId,
    songId: str(d.song_id),
    songName: str(d.song_name),
    artistName: str(d.artist_name),
    artistId: str(d.artist_id),
    type: str(d.type),
    instrument: str(d.instrument),
    part: str(d.part),
    version: num(d.version),
    votes: num(d.votes),
    rating: num(d.rating),
    capo: num(d.capo),
    tuning: str(d.tuning),
    tonality: str(d.tonality_name),
    difficulty: str(d.difficulty),
    versionDescription: str(d.version_description),
    content: str(d.content),
    status: TAB_STATUSES.find((s) => s === d.status) ?? '',
    readers: strings(d.readers),
    sharedVia: strings(d.shared_via),
    contributorUid: isObject(d.contributor) ? str(d.contributor.user_id) : '',
  };
}

/** A saved copy of a tab with every field it was saved without (older versions had fewer) filled in. */
export function withDefaults(tab: Partial<Tab>): Tab {
  return { ...toTab({}), ...tab };
}

const num = (v: unknown): number => (typeof v === 'number' ? v : Number(v) || 0);

/** Prefix of tab IDs imported from ultimate-guitar.com. Old share links and playlist files used the bare number. */
export const UG_ID_PREFIX = '7567-';
