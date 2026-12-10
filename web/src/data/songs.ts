import { collection, getDocs, limit, orderBy, query, where, type DocumentData, type Query } from 'firebase/firestore/lite';
import { db } from '../firebase';
import { prefixEnd, queryVariants, rankSongs, songArtistSplits, type SongHit } from '../model/search';

export type Song = SongHit;

const songs = () => collection(db, 'songs');

/**
 * Finds songs by name or artist, for picking the song a new tab belongs to. Firestore has no
 * full-text search, so this runs a handful of small exact and prefix queries in the spellings names
 * are stored in, then merges and ranks them.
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

function toSong(id: string, d: DocumentData): Song {
  return {
    id: typeof d.song_id === 'string' && d.song_id ? d.song_id : id,
    songName: typeof d.song_name === 'string' ? d.song_name : '',
    artistName: typeof d.artist_name === 'string' ? d.artist_name : '',
    artistId: typeof d.artist_id === 'string' ? d.artist_id : '',
    votes: Number(d.total_votes) || 0,
    versions: Number(d.versions_count) || 0,
  };
}
