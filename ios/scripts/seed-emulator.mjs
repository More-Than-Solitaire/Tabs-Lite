#!/usr/bin/env node
// Writes a sample song and tab to the local Firestore emulator (project demo-tabslite), for the CI screenshots
// of the app on the shared code: CI builds point the app at the emulators so they never touch production.
//   node ios/scripts/seed-emulator.mjs   (with `firebase emulators:start --only firestore,auth --project demo-tabslite` running)
const base = 'http://localhost:8080/v1/projects/demo-tabslite/databases/(default)/documents';

const value = (v) =>
  typeof v === 'string' ? { stringValue: v }
  : typeof v === 'boolean' ? { booleanValue: v }
  : Number.isInteger(v) ? { integerValue: String(v) }
  : typeof v === 'number' ? { doubleValue: v }
  : Array.isArray(v) ? { arrayValue: { values: v.map(value) } }
  : { mapValue: { fields: Object.fromEntries(Object.entries(v).map(([k, x]) => [k, value(x)])) } };

async function put(path, fields) {
  const response = await fetch(`${base}/${path}`, {
    method: 'PATCH',
    // the emulator lets the "owner" token past the rules
    headers: { Authorization: 'Bearer owner', 'Content-Type': 'application/json' },
    body: JSON.stringify({ fields: Object.fromEntries(Object.entries(fields).map(([k, v]) => [k, value(v)])) }),
  });
  if (!response.ok) throw new Error(`${path}: ${response.status} ${await response.text()}`);
}

const song = { song_id: 'emulator-song-amazing-grace', song_name: 'Amazing Grace', artist_name: 'John Newton', artist_id: 'emulator-artist-newton', song_genre: 'religious music', status: 'approved' };
await put(`songs/${song.song_id}`, song);
await put('tabs/emulator-amazing-grace', {
  id: 'emulator-amazing-grace',
  song_id: song.song_id,
  song_name: song.song_name,
  artist_name: song.artist_name,
  artist_id: song.artist_id,
  song_genre: song.song_genre,
  type: 'Chords',
  version: 1,
  votes: 120,
  rating: 4.8,
  status: 'approved',
  difficulty: 'novice',
  tuning: 'E A D G B E',
  capo: 0,
  tonality_name: 'G',
  contributor: { user_id: '0', username: '' },
  content: '[Verse 1]\n[tab]A[ch]G[/ch]mazing grace, how [ch]C[/ch]sweet the [ch]G[/ch]sound\nThat saved a wretch like [ch]D[/ch]me[/tab]\n[tab]I [ch]G[/ch]once was lost, but [ch]C[/ch]now am [ch]G[/ch]found\nWas [ch]Em[/ch]blind, but [ch]D[/ch]now I [ch]G[/ch]see[/tab]',
});
console.log('Seeded the Firestore emulator');
