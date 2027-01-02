/**
 * The chords of a tab in playing order, for following them (Smart Scroll). Port of the app's `data/chord/ChordSequence.kt`;
 * keep both in step.
 */
import { SECTION_HEADER } from './markup';
import { chordNotes } from './pianoChord';
import type { ContentBlock } from './tabContent';

/** A chord in the tab. Pitch classes have C = 0. */
export interface ChordEvent {
  /** This chord's position in `ChordSequence.events` */
  index: number;
  /** The index of the block the chord is in */
  blockIndex: number;
  /** The index of the chord's line in that block */
  lineIndex: number;
  /** The character of that line the chord is attached to, counting an inline chord's name as part of the line */
  column: number;
  /** The chord's name as shown, trimmed */
  name: string;
  /** The pitch class of the chord's root */
  root: number;
  /** The pitch class of a slash chord's bass note, or null */
  bass: number | null;
  /** Every pitch class in the chord, the bass included: bit n is set for pitch class n, so equal chords have equal numbers */
  pitchClasses: number;
  /** The line of the tab the chord is on, counting every line of every block from 0 */
  line: number;
}

/** Chords whose names can't be understood (e.g. N.C.) are left out. Plain data, so it can be sent to a worker. */
export interface ChordSequence {
  /** The chords in the order they appear in the tab */
  events: ChordEvent[];
  /** Indexes into `events` of the first chord after each section header, where a player is likely to jump back to for a repeat */
  sectionStarts: number[];
}

/** The set of `notes` (pitch classes, or semitones above a C) as the bits `ChordEvent.pitchClasses` uses */
export function pitchClassSet(notes: Iterable<number>): number {
  let set = 0;
  for (const note of notes) set |= 1 << (note % 12);
  return set;
}

/** The first chord of each name, in order */
export function distinctChords(sequence: ChordSequence): ChordEvent[] {
  const names = new Set<string>();
  return sequence.events.filter(({ name }) => !names.has(name) && names.add(name));
}

/** The index of the first chord after `index` with a different name, or null if there's none */
export function nextDifferentChord({ events }: ChordSequence, index: number): number | null {
  for (let i = index + 1; i < events.length; i++) if (events[i].name !== events[index].name) return i;
  return null;
}

/** The last chord at or before `column` of a block's line, or else the next one in the tab; null if there are no more. */
export function eventAt(sequence: ChordSequence, blockIndex: number, lineIndex: number, column: number): ChordEvent | null {
  const before = sequence.events.filter(
    (e) => e.blockIndex === blockIndex && (e.lineIndex < lineIndex || (e.lineIndex === lineIndex && e.column <= column)),
  );
  return before.at(-1) ?? sequence.events.find((e) => e.blockIndex >= blockIndex) ?? null;
}

/** The chord sequence of a tab's blocks, as `parseTabContent` returns them */
export function chordSequence(blocks: readonly ContentBlock[]): ChordSequence {
  const events: ChordEvent[] = [];
  const sectionStarts: number[] = [];
  let sectionPending = false;
  let line = 0;
  blocks.forEach((block, blockIndex) => {
    linesOf(block).forEach(({ text, chords }, lineIndex) => {
      if (chords.length === 0 && SECTION_HEADER.test(text)) sectionPending = true;
      for (const { column, chord } of chords) {
        const name = chord.trim();
        const notes = chordNotes(name);
        if (!notes) continue;
        if (sectionPending) sectionStarts.push(events.length);
        sectionPending = false;
        const { root, bass, intervals } = notes;
        const pitchClasses = pitchClassSet([...intervals.map((i) => i + root), ...(bass === null ? [] : [bass])]);
        events.push({ index: events.length, blockIndex, lineIndex, column, name, root, bass, pitchClasses, line });
      }
      line++;
    });
  });
  return { events, sectionStarts };
}

/** `blocks`, which `sequence` is of, with each chord's index in it, so that it can be found on the page */
export function withEvents(blocks: readonly ContentBlock[], { events }: ChordSequence): ContentBlock[] {
  let next = 0;
  /** The index of the chord at this place, if it's in the sequence; called for each chord in order */
  const eventHere = (blockIndex: number, lineIndex: number, column: number, chord: string): { event?: number } => {
    const e = events[next];
    if (!e || e.blockIndex !== blockIndex || e.lineIndex !== lineIndex || e.column !== column || e.name !== chord.trim()) return {};
    return { event: next++ };
  };
  return blocks.map((block, b) => {
    if (block.tab) {
      const lines = block.lines.map((line, l) => ({
        ...line,
        chords: [...line.chords].sort((a, c) => a.column - c.column).map((chord) => ({ ...chord, ...eventHere(b, l, chord.column, chord.chord) })),
      }));
      return { ...block, lines };
    }
    const lines = block.lines.map((parts, l) => {
      let column = 0;
      return parts.map((part) => {
        const shown = part.kind === 'chord' ? { ...part, ...eventHere(b, l, column, part.chord) } : part;
        column += part.kind === 'chord' ? part.chord.length : part.text.length;
        return shown;
      });
    });
    return { ...block, lines };
  });
}

/** A block's lines as text, each with its chords in order */
function linesOf(block: ContentBlock): { text: string; chords: { column: number; chord: string }[] }[] {
  if (block.tab) return block.lines.map(({ text, chords }) => ({ text, chords: [...chords].sort((a, b) => a.column - b.column) }));
  return block.lines.map((parts) => {
    let text = '';
    const chords: { column: number; chord: string }[] = [];
    for (const part of parts) {
      if (part.kind === 'chord') chords.push({ column: text.length, chord: part.chord });
      text += part.kind === 'chord' ? part.chord : part.text;
    }
    return { text, chords };
  });
}
