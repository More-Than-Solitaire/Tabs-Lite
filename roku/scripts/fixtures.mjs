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

/** The answer to a request for `url` as {status, body} */
export function answer(url) {
  const { pathname, searchParams } = new URL(url, 'http://localhost');
  if (pathname === '/top') return { status: 200, body: { songs: SONGS } };
  if (pathname === '/search') {
    const query = searchParams.get('q').toLowerCase();
    return { status: 200, body: { songs: SONGS.filter((s) => s.song_name.toLowerCase().includes(query)), hasMore: false, fuzzy: false } };
  }
  if (pathname === '/tabs') {
    const id = searchParams.get('ids');
    const found = SONGS.find((s) => s.versions.some((v) => v.id === id));
    const tab = found && { ...found.versions.find((v) => v.id === id), song_name: found.song_name, artist_name: found.artist_name, capo: 2, tuning: 'E A D G B E', tonality_name: 'G', content: AMAZING_GRACE };
    return { status: 200, body: { tabs: tab ? [tab] : [] } };
  }
  return { status: 404, body: { error: 'Not found' } };
}
