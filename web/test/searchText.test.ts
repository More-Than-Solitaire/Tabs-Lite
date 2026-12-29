import { describe, expect, it } from 'vitest';
import { findByText, fold, matchesClauses, parseSearchText, punctuatedWords, typeButton, withoutSyntax, type TextButton } from '../src/model/searchText';

/** What `text` is read as: each clause's sign, scope and folded text, quoted for a phrase */
const read = (text: string) =>
  parseSearchText(text)
    .map((c) => `${c.exclude ? '-' : '+'}${c.scope ? `${c.scope}:` : ''}${c.phrase ? `"${c.text}"` : c.text}`)
    .join(' ');

const matches = (text: string, songName: string, artistName = '', content = '') => matchesClauses(parseSearchText(text), { songName, artistName, content });

// the same cases as the app's SearchTextTest
describe('parseSearchText', () => {
  it('scopes words and phrases', () => {
    expect(read('artist:oasis wonderwall')).toBe('+artist:oasis +wonderwall');
    expect(read('by:"meir ariel"')).toBe('+artist:"meir ariel"');
    expect(read('Title: wonder')).toBe('+song:wonder');
    expect(read('lyrics:"backbeat the word"')).toBe('+lyrics:"backbeat the word"');
  });
  it('makes phrases of quotes and leaves out after a minus', () => {
    expect(read('"let it be"')).toBe('+"let it be"');
    expect(read('hallelujah -live')).toBe('+hallelujah -live');
    expect(read('-artist:cohen hallelujah')).toBe('-artist:cohen +hallelujah');
    expect(read('-live')).toBe('-live');
  });
  it('takes anything else as text', () => {
    expect(read('re: stacks')).toBe('+re +stacks');
    expect(read('"let it be')).toBe('+let +it +be');
    expect(read('artist:')).toBe('');
    expect(read('oasis -artist:')).toBe('+oasis');
    expect(read('a - b')).toBe('+a +b');
    expect(read('  ')).toBe('');
  });
  it('keeps the punctuation of names, without brackets or commas', () => {
    expect(punctuatedWords('P!nk (Live), AC/DC Beyonc\u00e9\'s')).toEqual(['p!nk', 'live', 'ac/dc', 'beyonces']);
  });
  it('ignores the marks most people leave out', () => {
    expect(fold('Cafe\u0301')).toBe('cafe');
    expect(fold('CAF\u00c9')).toBe('cafe');
    expect(fold('\u05e9\u05b8\u05dc\u05d5\u05b9\u05dd')).toBe('\u05e9\u05dc\u05d5\u05dd');
    expect(fold('\u03b1\u03b3\u03ac\u03c0\u03b7')).toBe('\u03b1\u03b3\u03b1\u03c0\u03b7');
    expect(fold('\u0401\u043b\u043a\u0430')).toBe('\u0435\u043b\u043a\u0430');
    // composed again, as Korean syllables fall apart into letters
    expect(fold('\ud55c\uad6d')).toBe('\ud55c\uad6d');
  });
  it('leaves the syntax out for suggestions', () => {
    expect(withoutSyntax('artist:oasis wonder -live')).toBe('oasis wonder');
    expect(withoutSyntax('P!nk So')).toBe('P!nk So');
  });
});

describe('matchesClauses', () => {
  it('matches half typed words from the start of a word', () => {
    expect(matches('oas wond', 'Wonderwall', 'Oasis')).toBe(true);
    expect(matches('wall', 'Wonderwall', 'Oasis')).toBe(false);
    expect(matches('beyonce', 'Halo', 'Beyonc\u00e9')).toBe(true);
  });
  it('only looks where the scope says', () => {
    expect(matches('artist:queen', 'Radio Ga Ga', 'Queen')).toBe(true);
    expect(matches('artist:queen', 'Dancing Queen', 'ABBA')).toBe(false);
    expect(matches('lyrics:saviour', 'Wonderwall', 'Oasis', 'my [ch]Em[/ch]saviour')).toBe(true);
    expect(matches('lyrics:em', 'Wonderwall', 'Oasis', 'my [ch]Em[/ch]saviour')).toBe(false);
    expect(matches('saviour', 'Wonderwall', 'Oasis', 'my saviour')).toBe(false);
  });
  it('needs whole words in order for a phrase', () => {
    expect(matches('"let it be"', 'Let It Be (Live)')).toBe(true);
    expect(matches('"let it be"', 'Let Me Be')).toBe(false);
    expect(matches('"let it b"', 'Let It Be')).toBe(false);
  });
  it('leaves out whole words', () => {
    expect(matches('-live', 'Let It Be (Live)')).toBe(false);
    expect(matches('-liv', 'Let It Be (Live)')).toBe(true);
    expect(matches('-artist:cohen hallelujah', 'Hallelujah', 'Jeff Buckley')).toBe(true);
    expect(matches('-artist:cohen hallelujah', 'Hallelujah', 'Leonard Cohen')).toBe(false);
  });
  it('needs typed punctuation, unless nothing has it', () => {
    expect(matches('p!n', 'So What', 'P!nk')).toBe(true);
    expect(matches('off!', 'Off', 'Off')).toBe(false);
    expect(matches('ac/dc', 'Thunderstruck', 'AC/DC')).toBe(true);
    const off = { songName: 'Off', artistName: 'Off' };
    const withMark = { songName: 'Off!', artistName: 'Off' };
    expect(findByText([off], 'off!', (s) => s)).toEqual([off]);
    expect(findByText([off, withMark], 'off!', (s) => s)).toEqual([withMark]);
  });
});

describe('typeButton', () => {
  /** What a tap leaves of `marked`, where | is the cursor or [ and ] the ends of the selection */
  const typed = (button: TextButton, marked: string) => {
    const start = marked.search(/[|[]/);
    const end = marked.includes(']') ? marked.indexOf(']') - 1 : start;
    const { text, cursor } = typeButton(button, marked.replace(/[|[\]]/g, ''), start, end);
    return `${text.slice(0, cursor)}|${text.slice(cursor)}`;
  };
  // the same cases as the app's SearchTextButtonTest
  it.each<[TextButton, string, string]>([
    ['artist', '|', 'artist:|'],
    ['artist', 'wonderwall|', 'wonderwall artist:|'],
    ['song', 'wonderwall |', 'wonderwall title:|'],
    ['lyrics', 'a |b', 'a lyrics:| b'],
    ['phrase', '|', '"|"'],
    ['phrase', 'artist:|', 'artist:"|"'],
    ['phrase', 'oasis|', 'oasis "|"'],
    ['leave_out', 'hallelujah|', 'hallelujah -|'],
    ['artist', 'hallelujah -|', 'hallelujah -artist:|'],
    ['artist', '[meir ariel]', 'artist:"meir ariel"|'],
    ['artist', '[oasis] wonderwall', 'artist:oasis| wonderwall'],
    ['phrase', '[let it be]', '"let it be"|'],
  ])('%s after %s', (button, before, after) => expect(typed(button, before)).toBe(after));
});
