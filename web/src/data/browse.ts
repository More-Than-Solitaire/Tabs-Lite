import {
  collection,
  getDocs,
  limit,
  orderBy,
  query,
  startAfter,
  where,
  type DocumentData,
  type Query,
  type QueryDocumentSnapshot,
} from 'firebase/firestore/lite';
import { db } from '../firebase';
import { APPROVED, PENDING } from '../model/tab';
import { artistsOf, letterRanges, takeMerged, type ArtistSummary } from '../model/browse';
import { fetchPopularSongs, toSong, type Song } from './songs';

const PAGE = 50;
/** Popular artists are the artists of this many most-voted songs. */
const POPULAR_ARTIST_SONGS = 200;

export interface ArtistItem {
  artistId: string;
  artistName: string;
}

/**
 * Whether the song or artist `d` has been reviewed. Anyone can add one, even signed out, and its name shows here. Some were
 * never marked approved themselves, though a tab of theirs was, so a pending one counts if it has an approved tab.
 */
async function isReviewed(d: QueryDocumentSnapshot, idField: 'song_id' | 'artist_id'): Promise<boolean> {
  if (d.get('status') !== PENDING) return true;
  const tabs = await getDocs(query(collection(db, 'tabs'), where('status', '==', APPROVED), where(idField, '==', d.id), limit(1)));
  return !tabs.empty;
}

interface StreamState<T> {
  base: Query;
  cursor?: QueryDocumentSnapshot;
  buffer: T[];
  done: boolean;
}

/** A list that loads a page at a time */
export interface Pages<T> {
  /** Whether everything has been returned */
  readonly done: boolean;
  /** The next items to show, or an empty array when there are no more. A failed page can be asked for again. */
  next(): Promise<T[]>;
}

/**
 * Pages through one or more sorted queries, merging them in name order (see `takeMerged`).
 * Each `next()` returns the next items to show, or an empty array when there are no more. Songs and
 * artists someone added that aren't reviewed yet are left out.
 */
export class Pager<T> implements Pages<T> {
  private streams: StreamState<T>[];

  constructor(
    queries: Query[],
    private convert: (d: QueryDocumentSnapshot<DocumentData>) => T,
    private nameOf: (item: T) => string,
    /** The field of a tab with the ID of what's listed */
    private idField: 'song_id' | 'artist_id',
  ) {
    this.streams = queries.map((base) => ({ base, buffer: [], done: false }));
  }

  get done(): boolean {
    return this.streams.every((s) => s.done && s.buffer.length === 0);
  }

  async next(): Promise<T[]> {
    for (;;) {
      await Promise.all(this.streams.filter((s) => !s.done && s.buffer.length === 0).map((s) => this.fetch(s)));
      const { shown, buffers } = takeMerged(this.streams, this.nameOf);
      buffers.forEach((b, i) => (this.streams[i].buffer = b));
      if (shown.length || this.done) return shown;
    }
  }

  private async fetch(stream: StreamState<T>) {
    const q = stream.cursor ? query(stream.base, startAfter(stream.cursor), limit(PAGE)) : query(stream.base, limit(PAGE));
    const snapshot = await getDocs(q);
    const listed = await Promise.all(snapshot.docs.map((d) => isReviewed(d, this.idField)));
    stream.buffer.push(...snapshot.docs.filter((_, i) => listed[i]).map(this.convert));
    stream.cursor = snapshot.docs[snapshot.docs.length - 1] ?? stream.cursor;
    if (snapshot.docs.length < PAGE) stream.done = true;
  }
}

/** Songs, most voted first. */
export function popularSongsPager(): Pager<Song> {
  return new Pager([query(collection(db, 'songs'), orderBy('total_votes', 'desc'))], (d) => toSong(d.id, d.data()), (s) => s.songName, 'song_id');
}

/** Songs whose name starts with a letter (or `#`), alphabetically. */
export function songsByLetterPager(letter: string): Pager<Song> {
  return new Pager(
    letterRanges(letter).map(({ start, end }) =>
      query(collection(db, 'songs'), where('song_name', '>=', start), where('song_name', '<', end), orderBy('song_name')),
    ),
    (d) => toSong(d.id, d.data()),
    (s) => s.songName,
    'song_id',
  );
}

/** Artists whose name starts with a letter (or `#`), alphabetically. */
export function artistsByLetterPager(letter: string): Pager<ArtistItem> {
  return new Pager(
    letterRanges(letter).map(({ start, end }) =>
      query(collection(db, 'artists'), where('artist_name', '>=', start), where('artist_name', '<', end), orderBy('artist_name')),
    ),
    (d) => {
      const data = d.data();
      return { artistId: typeof data.artist_id === 'string' && data.artist_id ? data.artist_id : d.id, artistName: String(data.artist_name ?? '') };
    },
    (a) => a.artistName,
    'artist_id',
  );
}

/** Artists of the most-voted songs. There's no artist popularity field, so it's derived. */
export async function fetchPopularArtists(): Promise<ArtistSummary[]> {
  return artistsOf(await fetchPopularSongs(POPULAR_ARTIST_SONGS));
}
