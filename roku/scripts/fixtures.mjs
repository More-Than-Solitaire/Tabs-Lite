/** Answers for the app's requests, in the API's shape. The songs are in the public domain, so screenshots can show them. */

const lines = (text) => text.trim().split('\n').join('\r\n');

const AMAZING_GRACE = lines(`
Intro: {ch:G}  {ch:G7}  {ch:C}  {ch:G}   x2

[Verse 1]
[tab]A{ch:G}mazing {ch:G7}grace, how {ch:C}sweet the {ch:G}sound[/tab]
[tab]That {ch:G}saved a {ch:Em}wretch like {ch:D}me[/tab]
[tab]I {ch:G}once was {ch:G7}lost, but {ch:C}now am {ch:G}found[/tab]
[tab]Was {ch:Em}blind, but {ch:D}now I {ch:G}see[/tab]

[Solo]
[tab]e|-----------------|-----3---0-------|-----0-----------|-----------------|
B|---------0---3---|-----------------|-------------3---|-0-------0---3---|
G|-0---------------|-----------------|-----------------|---------0-------|
D|-----------------|-----------------|-----------------|-----------------|
A|-----------------|-----------------|-----------------|-----------------|
E|-----------------|-----------------|-----------------|-----------------|[/tab]

[Verse 2]
[tab]'Twas {ch:G}grace that {ch:G7}taught my {ch:C}heart to {ch:G}fear[/tab]
[tab]And {ch:G}grace my {ch:Em}fears re{ch:D}lieved[/tab]
[tab]How {ch:G}precious {ch:G7}did that {ch:C}grace ap{ch:G}pear[/tab]
[tab]The {ch:Em}hour I {ch:D}first be{ch:G}lieved[/tab]

[Verse 3]
[tab]Through {ch:G}many {ch:G7}dangers, {ch:C}toils and {ch:G}snares[/tab]
[tab]I {ch:G}have al{ch:Em}ready {ch:D}come[/tab]
[tab]'Tis {ch:G}grace hath {ch:G7}brought me {ch:C}safe thus {ch:G}far[/tab]
[tab]And {ch:Em}grace will {ch:D}lead me {ch:G}home[/tab]
`);

const version = (id, type, n, votes, rating) => ({ id, type, version: n, votes, rating, part: '', status: 'approved' });
const song = (name, artist, ...versions) => ({ song_id: `s-${name}`, song_name: name, artist_name: artist, versions });

export const SONGS = [
  song('Amazing Grace', 'John Newton', version('1-1', 'Chords', 1, 5857, 4.85), version('1-2', 'Chords', 2, 912, 4.61), version('1-3', 'Tabs', 1, 240, 4.4)),
  song('Greensleeves', 'Traditional', version('1-4', 'Tabs', 1, 3120, 4.79)),
  song('House of the Rising Sun', 'Traditional', version('1-5', 'Chords', 1, 2874, 4.82)),
  song('Scarborough Fair', 'Traditional', version('1-6', 'Chords', 1, 2210, 4.7)),
  song('Danny Boy', 'Frederic Weatherly', version('1-7', 'Chords', 1, 1505, 4.66)),
  song('Auld Lang Syne', 'Robert Burns', version('1-8', 'Chords', 1, 1190, 4.58)),
  song('Shenandoah', 'Traditional', version('1-9', 'Chords', 1, 840, 4.52)),
  song('Oh! Susanna', 'Stephen Foster', version('1-10', 'Chords', 1, 610, 4.33)),
  song('Home on the Range', 'Traditional', version('1-11', 'Chords', 1, 455, 4.29)),
];

/** Shapes of the chords in the songs, as the API stores them: highest string first */
const SHAPES = {
  G: { frets: [3, 0, 0, 0, 2, 3], fingers: [3, 0, 0, 0, 1, 2] },
  G7: { frets: [1, 0, 0, 0, 2, 3], fingers: [1, 0, 0, 0, 2, 3] },
  C: { frets: [0, 1, 0, 2, 3, -1], fingers: [0, 1, 0, 2, 3, 0] },
  D: { frets: [2, 3, 2, 0, -1, -1], fingers: [2, 3, 1, 0, 0, 0] },
  Em: { frets: [0, 0, 0, 2, 2, 0], fingers: [0, 0, 0, 3, 2, 0] },
  A: { frets: [0, 2, 2, 2, 0, -1], fingers: [0, 3, 2, 1, 0, 0] },
  E: { frets: [0, 0, 1, 2, 2, 0], fingers: [0, 0, 1, 3, 2, 0] },
  'F#m': { frets: [2, 2, 2, 4, 4, 2], fingers: [0, 0, 0, 4, 3, 0], listCapos: [{ fret: 2, startString: 0, lastString: 5, finger: 1 }] },
};

/** The answer to a request for `url` as {status, body} */
export function answer(url) {
  const { pathname, searchParams } = new URL(url, 'http://localhost');
  if (pathname === '/top') return { status: 200, body: { songs: SONGS } };
  if (pathname === '/search') {
    // any song with all of the letters, as the test can't type a word
    const query = searchParams.get('q').toLowerCase();
    const artist = searchParams.get('artist') ?? '';
    return { status: 200, body: { songs: SONGS.filter((s) => [...query].every((letter) => s.song_name.toLowerCase().includes(letter)) && s.artist_name.includes(artist)), hasMore: false, fuzzy: false } };
  }
  if (pathname === '/tabs') {
    const tabs = searchParams.get('ids').split(',').flatMap((id) => {
      const found = SONGS.find((s) => s.versions.some((v) => v.id === id));
      return found ? [{ ...found.versions.find((v) => v.id === id), song_id: found.song_id, song_name: found.song_name, artist_name: found.artist_name, capo: 2, tuning: 'E A D G B E', tonality_name: 'G', content: AMAZING_GRACE }] : [];
    });
    return { status: 200, body: { tabs } };
  }
  if (pathname.startsWith('/chords/')) {
    const names = searchParams.get('names').split(',');
    return { status: 200, body: { chords: names.filter((n) => SHAPES[n]).map((n) => ({ chord: n, variations: [SHAPES[n]] })) } };
  }
  if (pathname === '/views') return { status: 200, body: {} };
  return { status: 404, body: { error: 'Not found' } };
}
