import { collection, doc, getDoc, getDocs, limit, query, setDoc, where } from 'firebase/firestore/lite';
import { db } from '../firebase';
import { newArtistDocument, newSongDocument, newTabDocument, type NewTabFields, type SongInfo } from '../model/newTab';
import { cacheTab, toTab, type Tab } from './tabs';

/*
 * Creating songs, artists and tabs, as the app's BackendConnection does. Everything is created
 * with status `pending`, and the Firestore rules check each document's shape.
 */

/** The ID of the artist with exactly this name (case-sensitive), or null if there isn't one. */
export async function fetchArtistId(artistName: string): Promise<string | null> {
  if (!artistName.trim()) return null;
  const snapshot = await getDocs(query(collection(db, 'artists'), where('artist_name', '==', artistName), limit(1)));
  return snapshot.empty ? null : snapshot.docs[0].id;
}

/** Creates a pending artist and returns its ID. */
export async function createArtist(artistName: string): Promise<string> {
  const ref = doc(collection(db, 'artists'));
  await setDoc(ref, newArtistDocument(ref.id, artistName));
  return ref.id;
}

/**
 * Creates a pending song and returns its ID. If a song with the same name, artist and genre
 * already exists, returns that one instead.
 */
export async function createSong(songName: string, artistId: string, artistName: string, songGenre: string): Promise<string> {
  if (!songName.trim()) throw new Error('Song name cannot be blank');
  if (!artistName.trim()) throw new Error('Artist name cannot be blank');
  if (!artistId) throw new Error('Artist ID cannot be blank - ensure the artist has been created first.');
  if (!songGenre) throw new Error('Song genre cannot be blank');

  const existing = await getDocs(
    query(
      collection(db, 'songs'),
      where('song_name', '==', songName),
      where('artist_name', '==', artistName),
      where('artist_id', '==', artistId),
      where('song_genre', '==', songGenre),
      limit(1),
    ),
  );
  if (!existing.empty) return existing.docs[0].id;

  const ref = doc(collection(db, 'songs'));
  await setDoc(ref, newSongDocument(ref.id, songName, artistId, artistName, songGenre));
  return ref.id;
}

/** The song fields a new tab copies, read straight from `songs/{songId}`. */
export async function fetchSongInfo(songId: string): Promise<SongInfo | null> {
  const snapshot = await getDoc(doc(db, 'songs', songId));
  if (!snapshot.exists()) return null;
  const d = snapshot.data();
  const str = (v: unknown) => (typeof v === 'string' ? v : '');
  return {
    songId,
    songName: str(d.song_name),
    artistId: str(d.artist_id),
    artistName: str(d.artist_name),
    songGenre: str(d.song_genre),
  };
}

/** Creates a pending tab for a song and returns it. */
export async function createTab(songId: string, fields: NewTabFields): Promise<Tab> {
  // The rules compare the tab's song fields with the song document, so copy them from there.
  const song = await fetchSongInfo(songId);
  if (!song) throw new Error(`Song ${songId} not found in database`);

  const ref = doc(collection(db, 'tabs'));
  const data = newTabDocument(ref.id, song, fields, Date.now());
  await setDoc(ref, data);
  const tab = toTab(data);
  cacheTab(tab);
  return tab;
}
