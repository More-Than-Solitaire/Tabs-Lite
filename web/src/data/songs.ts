import {
  collection,
  doc,
  getDoc,
  getDocs,
  limit,
  orderBy,
  query,
  where,
  type DocumentData,
  type Query,
} from 'firebase/firestore/lite';
import { db } from '../firebase';
import { prefixEnd, queryVariants, rankSongs, songArtistSplits, type SongHit } from '../model/search';
import { str } from '../model/parse';
import { APPROVED, PENDING, toTab, type Tab } from '../model/tab';
import { rememberTabNames } from './tabs';

export type Song = SongHit;

const songs = () => collection(db, 'songs');

export async function fetchSong(songId: string): Promise<Song | null> {
  const snapshot = await getDoc(doc(db, 'songs', songId));
  return snapshot.exists() ? toSong(snapshot.id, snapshot.data()) : null;
}

/** The versions this page has fetched, by song ID, so listing them again doesn't read them again */
const fetchedVersions = new Map<string, Tab[]>();

/** What `fetchSongVersions` last returned for a song on this page, or null if it hasn't. */
export const knownSongVersions = (songId: string): Tab[] | null => fetchedVersions.get(songId) ?? null;

/** The most versions of a song that are read, as in the app. */
const MAX_VERSIONS = 150;

/**
 * A song's approved versions, best first. Includes content, which the version list doesn't show.
 * Pending tabs open from their link but aren't listed until they're approved.
 */
export async function fetchSongVersions(songId: string): Promise<Tab[]> {
  // `status ==` plus `song_id ==` works without a composite index; ordering by rating
  // would need one, so sort here.
  const q = query(collection(db, 'tabs'), where('status', '==', APPROVED), where('song_id', '==', songId), limit(MAX_VERSIONS));
  const snapshot = await getDocs(q);
  const versions = snapshot.docs.map((d) => toTab(d.data(), d.id)).sort(byRatingThenVotes);
  for (const tab of versions) rememberTabNames([tab.id], tab);
  fetchedVersions.set(songId, versions);
  return versions;
}

/** The songs named exactly `songName` that have public tabs, also ones waiting for review, which search leaves out (the app's `fetchTabsBySongName`). */
export async function fetchSongsNamed(songName: string): Promise<Pick<Tab, 'songId' | 'songName' | 'artistName'>[]> {
  const snapshot = await getDocs(query(collection(db, 'tabs'), where('status', 'in', [APPROVED, PENDING]), where('song_name', '==', songName), limit(20)));
  return snapshot.docs.map((d) => toTab(d.data(), d.id));
}

/** Best first: the rating pulled toward an average one until a version has enough votes to trust. */
export function byRatingThenVotes(a: Tab, b: Tab): number {
  return weightedRating(b) - weightedRating(a) || b.votes - a.votes;
}

const PRIOR_RATING = 3.5;
const PRIOR_VOTES = 25;

export function weightedRating(tab: Pick<Tab, 'rating' | 'votes'>): number {
  return (tab.rating * tab.votes + PRIOR_RATING * PRIOR_VOTES) / (tab.votes + PRIOR_VOTES);
}

/** Where an artist's name links to: their song list, or a search if the ID is unknown. */
export function artistUrl(artistId: string | undefined, artistName: string): string {
  return artistId ? `/artist/${encodeURIComponent(artistId)}` : `/search?q=${encodeURIComponent(artistName)}`;
}

/** The `count` most-voted songs. */
export async function fetchPopularSongs(count: number): Promise<Song[]> {
  return run(query(songs(), orderBy('total_votes', 'desc'), limit(count)));
}

/**
 * Finds songs by name or artist, for the create page's song picker (which needs songs without
 * versions too, which `/api/v1/search` leaves out). Runs a handful of small exact and prefix
 * queries in the spellings names are stored in, then merges and ranks them.
 */
export async function searchSongs(text: string): Promise<Song[]> {
  const queries: Query[] = [];
  for (const v of queryVariants(text)) {
    // Exact names come from the == queries, so the prefix ranges start just after them.
    queries.push(
      query(songs(), where('song_name', '==', v), orderBy('total_votes', 'desc'), limit(20)),
      query(songs(), where('artist_name', '==', v), orderBy('total_votes', 'desc'), limit(30)),
      query(songs(), where('song_name', '>', v), where('song_name', '<', prefixEnd(v)), orderBy('song_name'), limit(20)),
      query(songs(), where('artist_name', '>', v), where('artist_name', '<', prefixEnd(v)), orderBy('artist_name'), limit(10)),
    );
  }
  for (const { song, artist } of songArtistSplits(text)) {
    queries.push(query(songs(), where('song_name', '==', song), where('artist_name', '==', artist), limit(10)));
  }

  const results = await Promise.allSettled(queries.map(run));
  const found = results.flatMap((r) => (r.status === 'fulfilled' ? r.value : []));
  const firstError = results.find((r) => r.status === 'rejected');
  if (found.length === 0 && firstError) throw (firstError as PromiseRejectedResult).reason;
  return rankSongs(found, text);
}

async function run(q: Query): Promise<Song[]> {
  const snapshot = await getDocs(q);
  return snapshot.docs.map((d) => toSong(d.id, d.data()));
}

export function toSong(id: string, d: DocumentData): Song {
  return {
    id: str(d.song_id) || id,
    songName: str(d.song_name),
    artistName: str(d.artist_name),
    artistId: str(d.artist_id),
    votes: Number(d.total_votes) || 0,
    versions: Number(d.versions_count) || 0,
  };
}
