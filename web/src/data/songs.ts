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
import { APPROVED, toTab, type Tab } from '../model/tab';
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

/**
 * A song's approved versions, best first. Includes content, which the version list doesn't show.
 * Pending tabs open from their link but aren't listed until they're approved.
 */
export async function fetchSongVersions(songId: string): Promise<Tab[]> {
  // `status ==` plus `song_id ==` works without a composite index; ordering by rating
  // would need one, so sort here.
  const q = query(collection(db, 'tabs'), where('status', '==', APPROVED), where('song_id', '==', songId), limit(100));
  const snapshot = await getDocs(q);
  const versions = snapshot.docs.map((d) => toTab(d.data(), d.id)).sort(byRatingThenVotes);
  for (const tab of versions) rememberTabNames([tab.id], tab);
  fetchedVersions.set(songId, versions);
  return versions;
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

/** An artist's songs, most voted first, and the artist's name. */
export async function fetchArtistSongs(artistId: string): Promise<{ artistName: string; songs: Song[] }> {
  // equality on one field needs no composite index; sort here
  const [found, artist] = await Promise.all([
    run(query(songs(), where('artist_id', '==', artistId), limit(300))),
    getDoc(doc(db, 'artists', artistId)).catch(() => null),
  ]);
  found.sort((a, b) => b.votes - a.votes || a.songName.localeCompare(b.songName));
  const stored = artist?.exists() ? artist.data().artist_name : undefined;
  return { artistName: typeof stored === 'string' && stored ? stored : (found[0]?.artistName ?? ''), songs: found };
}

/** Where an artist's name links to: their song list, or a search if the ID is unknown. */
export function artistUrl(artistId: string | undefined, artistName: string): string {
  return artistId ? `/artist/${encodeURIComponent(artistId)}` : `/search?q=${encodeURIComponent(artistName)}`;
}

/** Most-voted songs, for the home page. */
export async function fetchPopularSongs(count = 20): Promise<Song[]> {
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
