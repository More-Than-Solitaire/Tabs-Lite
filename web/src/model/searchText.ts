/**
 * What someone typed to find songs, read as tabslite.com's search reads it (`functions/src/searchQuery.ts` in the backend, and
 * `SearchText` and `SearchTextButton` in the app; change them together). Anything that isn't syntax is a word, so no text is an error.
 */

/** Where a word or phrase typed after `artist:`, `title:` or `lyrics:` must match */
export type SearchScope = 'song' | 'artist' | 'lyrics';

/** What can be typed before a colon; any other `word:` is only text, as in "Re: Stacks" */
const SCOPE_KEYS: Readonly<Record<string, SearchScope>> = { artist: 'artist', by: 'artist', song: 'song', title: 'song', lyrics: 'lyrics' };

/** One typed word or quoted phrase */
export interface Clause {
  /** Its words without punctuation; empty for one that's only punctuation ("!!!") */
  words: string[];
  /** The word or phrase folded, with its punctuation kept */
  text: string;
  /** Whether `text` has punctuation, so it must match a name's punctuation */
  punctuated: boolean;
  /** Whether it was in quotes: its words must be next to each other */
  phrase: boolean;
  /** Where it must match; the song or the artist without one */
  scope?: SearchScope;
  /** Whether it started with "-": songs that match it are left out */
  exclude: boolean;
}

/** What a search needs to know of a song; lyrics are only found with its `content` */
export interface SearchedSong {
  songName: string;
  artistName: string;
  content?: string;
}

/** The most clauses read; more than that is a whole lyric line, and 20 words find it */
const MAX_CLAUSES = 20;
const APOSTROPHES = /['\u2018\u2019]/g;
/** A decomposed Latin letter's accents; Greek and Cyrillic ones stay, except the ones in `ACCENTED` */
const LATIN_ACCENTS = /([A-Za-z])[\u0300-\u036f]+/g;
/** Hebrew niqqud and Arabic short vowels, which most people leave out */
const OPTIONAL_MARKS = /[\u0591-\u05bd\u05bf\u05c1\u05c2\u05c4\u05c5\u05c7\u064b-\u065f\u0670]/g;
/** Accented Greek and Russian letters, each followed by the letter it's compared as */
const ACCENTED = '\u03ac\u03b1\u03ad\u03b5\u03ae\u03b7\u03af\u03b9\u03cc\u03bf\u03cd\u03c5\u03ce\u03c9\u0386\u0391\u0388\u0395\u0389\u0397\u038a\u0399\u038c\u039f\u038e\u03a5\u038f\u03a9\u0451\u0435\u0401\u0415';
const ACCENTED_LETTER = /[\u0386\u0388-\u038f\u03ac-\u03af\u03cc-\u03ce\u0401\u0451]/g;
/** Characters around a word that are never part of a name: brackets, quotes, commas */
const EDGE_CHARACTERS = /^[(){}[\]"\u201c\u201d,;:]+|[(){}[\]"\u201c\u201d,;:]+$/g;
const PUNCTUATION = /[^\p{L}\p{N}\p{M}]/u;

/** `text` as it's compared: lower case, without apostrophes, Latin accents or the marks most people leave out */
export function fold(text: string): string {
  return text
    .normalize('NFD')
    .replace(LATIN_ACCENTS, '$1')
    .normalize('NFC')
    .replace(OPTIONAL_MARKS, '')
    .replace(ACCENTED_LETTER, (c) => ACCENTED[ACCENTED.indexOf(c) + 1])
    .replace(APOSTROPHES, '')
    .toLowerCase();
}

/** The words of `text` with their punctuation: "P!nk (Live)" is "p!nk" and "live" */
export const punctuatedWords = (text: string): string[] =>
  fold(text)
    .split(/\s+/)
    .map((word) => word.replace(EDGE_CHARACTERS, ''))
    .filter(Boolean);

/** The words of `text`, split at anything that isn't a letter or digit */
const plainWords = (text: string): string[] => fold(text).split(/[^\p{L}\p{N}\p{M}]+/u).filter(Boolean);

/** The clause for one typed word or phrase, or null if nothing is left of it */
function toClause(raw: string, phrase: boolean, scope: SearchScope | undefined, exclude: boolean): Clause | null {
  const text = punctuatedWords(raw).join(' ');
  const words = plainWords(raw);
  // a lone "-" or "&" between words separates them; a name that's only punctuation ("!!!") is longer
  if (!words.length && text.length < 2) return null;
  return { words, text, punctuated: PUNCTUATION.test(text.replaceAll(' ', '')), phrase, scope, exclude };
}

/**
 * Reads what was typed: `artist:` or `by:`, `title:` or `song:` and `lyrics:` say where the next word or "quoted phrase" must
 * match, and a leading `-` leaves out songs that match.
 */
export function parseSearchText(text: string): Clause[] {
  const clauses: Clause[] = [];
  const token = /(-(?=\S))?(?:(artist|by|song|title|lyrics):\s*)?(?:"([^"]*)"|(\S+))/giy;
  let rest = text.normalize('NFC').trim();
  while (rest && clauses.length < MAX_CLAUSES) {
    token.lastIndex = 0;
    const match = token.exec(rest);
    if (!match) break;
    const [all, minus, key, quoted, word] = match;
    const clause = toClause(quoted ?? word, quoted !== undefined, key ? SCOPE_KEYS[key.toLowerCase()] : undefined, !!minus);
    // a key with nothing after it is still being typed
    const isBareKey = !key && quoted === undefined && word.endsWith(':') && word.slice(0, -1).toLowerCase() in SCOPE_KEYS;
    if (clause && !isBareKey) clauses.push(clause);
    rest = rest.slice(all.length).trimStart();
  }
  return clauses;
}

/** `text` as it is, or only the words to match if it has syntax, for suggesting songs and searches */
export function withoutSyntax(text: string): string {
  const clauses = parseSearchText(text);
  if (!clauses.some((c) => c.scope || c.phrase || c.exclude)) return text;
  return clauses
    .filter((c) => !c.exclude)
    .map((c) => c.text)
    .join(' ');
}

/** Whether `words` are next to each other in `list` */
const hasInOrder = (list: string[], words: string[], lastMayBePrefix: boolean): boolean =>
  list.some((_, start) => words.every((word, i) => (lastMayBePrefix && i === words.length - 1 ? list[start + i]?.startsWith(word) : list[start + i] === word)));

/** The words of a tab's content without its chords, to find lyrics in; lines of tablature stay, as they have no words to find */
const lyricsOf = (content: string): string => content.replace(/\[ch\].*?\[\/ch\]/gi, '').replace(/\[[^\]\n]*\]/g, ' ');

/** Whether `text` has the clause, whether or not it's to be left out */
function has(text: string, clause: Clause, ignorePunctuation: boolean): boolean {
  if (clause.punctuated && !clause.exclude && !ignorePunctuation && clause.scope !== 'lyrics') {
    return hasInOrder(punctuatedWords(text), clause.text.split(' '), !clause.phrase);
  }
  // only punctuation, with punctuation ignored: nothing to match
  if (!clause.words.length) return !clause.exclude;
  // a word to leave out is whole, or typing "-live" would first leave out every word starting with "l"
  return hasInOrder(plainWords(text), clause.words, !clause.phrase && !clause.exclude);
}

/**
 * Whether a song matches every word and phrase and none of the ones to leave out. A word matches from the start of the name's
 * words, as it may be half typed.
 */
export function matchesClauses(clauses: readonly Clause[], song: SearchedSong, ignorePunctuation = false): boolean {
  return clauses.every((clause) => {
    const places =
      clause.scope === 'song' ? [song.songName] : clause.scope === 'artist' ? [song.artistName] : clause.scope === 'lyrics' ? [lyricsOf(song.content ?? '')] : [song.songName, song.artistName];
    return places.some((text) => has(text, clause, ignorePunctuation)) !== clause.exclude;
  });
}

/** The `items` whose song matches what was typed; all of them if nothing was. Ones without a song aren't known by name yet, so they can't be found. */
export function findByText<T>(items: readonly T[], text: string, song: (item: T) => SearchedSong | undefined): T[] {
  const clauses = parseSearchText(text);
  if (!clauses.length) return [...items];
  const matching = (ignorePunctuation: boolean) =>
    items.filter((item) => {
      const searched = song(item);
      return searched !== undefined && matchesClauses(clauses, searched, ignorePunctuation);
    });
  const found = matching(false);
  // tried again without punctuation, since some names were stored without theirs ("Off" for OFF!)
  return found.length || !clauses.some((c) => c.punctuated && !c.exclude && c.scope !== 'lyrics') ? found : matching(true);
}

/** The buttons that type a part of the syntax for the user, by what metrics call them */
export const TEXT_BUTTONS = { song: 'Title', artist: 'Artist', lyrics: 'Lyrics', phrase: 'Exact phrase', leave_out: 'Leave out' } as const;
export type TextButton = keyof typeof TEXT_BUTTONS;

/** What each button types; quotes go around the words instead */
const PREFIXES: Record<TextButton, string> = { song: 'title:', artist: 'artist:', lyrics: 'lyrics:', phrase: '', leave_out: '-' };

/**
 * What a tap on `button` leaves of `text`, with `start` to `end` selected (equal for a cursor), and where the cursor goes. It's put
 * before the selected words, or at the cursor, with a space between it and other words.
 */
export function typeButton(button: TextButton, text: string, start: number, end: number): { text: string; cursor: number } {
  const selected = text.slice(start, end).trim().replaceAll('"', '');
  let before = text.slice(0, selected ? start : end);
  if (before && !/[\s:-]$/.test(before)) before += ' ';
  const after = text.slice(end).trimStart();
  const quoted = button === 'phrase' || /\s/.test(selected);
  const typed = PREFIXES[button] + (quoted ? `"${selected}"` : selected);
  // inside empty quotes, and otherwise after what was typed
  const cursor = before.length + typed.length - (quoted && !selected ? 1 : 0);
  return { text: before + typed + (after ? ` ${after}` : ''), cursor };
}
