import { collection, getDocs, limit, query, where, type DocumentData } from 'firebase/firestore/lite';
import { db } from '../firebase';

/** A tab as stored in the Firestore `tabs` collection (subset of `TabRequestType`). */
export interface Tab {
  id: string;
  songId: string;
  songName: string;
  artistName: string;
  type: string;
  part: string;
  version: number;
  votes: number;
  rating: number;
  capo: number;
  tuning: string;
  tonality: string;
  difficulty: string;
  versionDescription: string;
  contributor: string;
  content: string;
}

/** Firestore rules only allow tab queries that filter on these statuses. */
export const READABLE_STATUSES = ['approved', 'pending'];

/** Prefix for tab IDs imported from ultimate-guitar.com. Old share links used the bare number. */
const UG_ID_PREFIX = '7567-';

export function normalizeTabId(tabId: string): string {
  return /^\d+$/.test(tabId) ? UG_ID_PREFIX + tabId : tabId;
}

export async function fetchTab(tabId: string): Promise<Tab | null> {
  const q = query(
    collection(db, 'tabs'),
    where('status', 'in', READABLE_STATUSES),
    where('id', '==', normalizeTabId(tabId)),
    limit(1),
  );
  const snapshot = await getDocs(q);
  return snapshot.empty ? null : toTab(snapshot.docs[0].data());
}

export function toTab(d: DocumentData): Tab {
  return {
    id: str(d.id),
    songId: str(d.song_id),
    songName: str(d.song_name),
    artistName: str(d.artist_name),
    type: str(d.type),
    part: str(d.part),
    version: num(d.version),
    votes: num(d.votes),
    rating: num(d.rating),
    capo: num(d.capo),
    tuning: str(d.tuning),
    tonality: str(d.tonality_name),
    difficulty: str(d.difficulty),
    versionDescription: str(d.version_description),
    contributor: str(d.contributor?.username),
    content: str(d.content),
  };
}

const str = (v: unknown): string => (typeof v === 'string' ? v : '');
const num = (v: unknown): number => (typeof v === 'number' ? v : Number(v) || 0);
