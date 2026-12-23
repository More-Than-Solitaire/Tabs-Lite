/**
 * Tells a suggested fix from what's really another version of the tab (the app's `FixSize`): moderators decline fixes
 * that remove or rewrite large parts of a tab, or change its key or arrangement.
 */
import { isTablatureLine, parseMarkup } from './tabMarkup';

/** The share of a tab's chords, words or tablature that a fix can change before it's a big change */
const BIG_SHARE = 0.3;
/** How many chords have to change for it to count, so a short tab can still be fixed */
const MIN_CHORDS = 8;
/** As `MIN_CHORDS`, in words */
const MIN_WORDS = 20;
/** As `MIN_CHORDS`, in bars of tablature, counted on each string */
const MIN_BARS = 12;

/** What's played and sung in a tab, in order. Spacing, and where chords sit in their line, aren't part of it. */
interface Music {
  chords: string[];
  words: string[];
  bars: string[];
}

const wordsOf = (text: string): string[] => text.toLowerCase().match(/[\p{L}\p{N}]+/gu) ?? [];

/** The music in `content`, without the lines of text that `description` has word for word */
function musicOf(content: string, description: string): Music {
  const music: Music = { chords: [], words: [], bars: [] };
  const described = ` ${wordsOf(description).join(' ')} `;
  for (const block of parseMarkup(content).blocks) {
    for (const line of block.lines) {
      if (line.kind === 'chord') music.chords.push(...line.chords.map((c) => c.name.trim().replace(/\s+/g, ' ')));
      if (isTablatureLine(line.text)) {
        // the first part names the string
        music.bars.push(...line.text.split('|').slice(1).map((bar) => bar.replace(/[\s-]+/g, '-')).filter((bar) => /[^-]/.test(bar)));
        continue;
      }
      const words = wordsOf(line.text);
      if (!described.includes(` ${words.join(' ')} `)) music.words.push(...words);
    }
  }
  return music;
}

/** How many of `before` were removed or replaced, or how many were added, whichever is more */
function changedCount(before: string[], after: string[]): number {
  let start = 0;
  while (start < before.length && start < after.length && before[start] === after[start]) start++;
  let end = 0;
  while (end < before.length - start && end < after.length - start && before[before.length - 1 - end] === after[after.length - 1 - end]) end++;
  const a = before.slice(start, before.length - end);
  const b = after.slice(start, after.length - end);
  // the longest run of both, in order, is what stayed
  let kept = new Array<number>(b.length + 1).fill(0);
  for (const item of a) {
    const next = new Array<number>(b.length + 1).fill(0);
    for (let i = 0; i < b.length; i++) next[i + 1] = item === b[i] ? kept[i] + 1 : Math.max(kept[i + 1], next[i]);
    kept = next;
  }
  return Math.max(a.length, b.length) - kept[b.length];
}

const isBig = (before: string[], after: string[], min: number): boolean => {
  const changed = changedCount(before, after);
  return changed >= min && changed >= before.length * BIG_SHARE;
};

/**
 * Whether changing a tab's content from `original` to `edited` is too big for a fix. Lines moved into `description`,
 * as the rules ask for, don't count as removed.
 */
export function isBigChange(original: string, edited: string, description: string): boolean {
  const before = musicOf(original, description);
  const after = musicOf(edited, description);
  return isBig(before.chords, after.chords, MIN_CHORDS) || isBig(before.words, after.words, MIN_WORDS) || isBig(before.bars, after.bars, MIN_BARS);
}
