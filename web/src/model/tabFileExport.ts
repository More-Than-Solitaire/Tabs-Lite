/**
 * Writing a tab to a text file, ported from the export half of the app's `TabFile.kt` and the file names in its
 * `TabFileNames.kt`. Keep them in step: test/tabFileExport.test.ts has the same cases as their tests.
 */
import { CHORD_TAG, TAB_BLOCK, TAB_END, TAB_START } from './markup';
import { isBlankLine } from './tabDocument';
import { normalize, sectionName, UG_CHORD_END, UG_CHORD_START } from './tabFile';
import { parseLine, parseMarkup, serializeLine } from './tabMarkup';

/** The files a tab can be exported to, with the app's names for them in metrics */
export type TabFileFormat = 'pdf' | 'chordpro' | 'ultimateguitar' | 'plaintext';

/** Each format's file name extension and type; ChordPro files have no registered type */
export const FILE_TYPES: Record<TabFileFormat, { extension: string; mimeType: string }> = {
  pdf: { extension: 'pdf', mimeType: 'application/pdf' },
  chordpro: { extension: 'cho', mimeType: 'application/octet-stream' },
  ultimateguitar: { extension: 'txt', mimeType: 'text/plain' },
  plaintext: { extension: 'txt', mimeType: 'text/plain' },
};

/** What a ChordPro file says about its song */
export interface SongDetails {
  songName: string;
  artistName: string;
  /** The fret, or 0 for none */
  capo: number;
}

/** Any opening or closing Ultimate Guitar tag */
const UG_TAGS = /\[\/?(ch|tab)\]/g;

/** The text of a file with `content` (app markup) in `format`. */
export function writeTabFile(format: Exclude<TabFileFormat, 'pdf'>, content: string, song: SongDetails): string {
  switch (format) {
    case 'chordpro':
      return toChordPro(content, song);
    case 'ultimateguitar':
      return toUgMarkup(content);
    case 'plaintext':
      return toPlainText(content);
  }
}

/** `content` (app markup) as a ChordPro file, with the title, artist and capo as directives when they're set. */
export function toChordPro(content: string, { songName, artistName, capo }: SongDetails): string {
  const out: string[] = [];
  if (songName.trim()) out.push(`{title: ${songName.trim()}}`);
  if (artistName.trim()) out.push(`{artist: ${artistName.trim()}}`);
  if (capo > 0) out.push(`{capo: ${capo}}`);
  if (out.length > 0) out.push('');

  let inTabEnvironment = false;
  const endTab = () => {
    if (inTabEnvironment) {
      // blank lines after the last stave go after the section
      let end = out.length;
      while (out[end - 1] === '') end--;
      out.splice(end, 0, '{end_of_tab}');
    }
    inTabEnvironment = false;
  };

  for (const block of parseMarkup(content).blocks) {
    // several lines in one [tab] block without chords (a chord chart, say) are shown in a monospace font to keep
    // them lined up
    const preformatted =
      block.inTab && block.lines.filter((line) => line.text.trim()).length > 1 && !block.lines.some((line) => line.kind === 'chord' && line.chords.length > 0);
    for (const line of block.lines) {
      if ((line.kind === 'raw' || preformatted) && line.text.trim()) {
        if (!inTabEnvironment) out.push('{start_of_tab}');
        inTabEnvironment = true;
        out.push(line.text.replace(CHORD_TAG, (_, name: string) => chordProChord(name)));
      } else if (isBlankLine(line)) {
        // a blank line between two staves stays inside the tablature section
        out.push('');
      } else {
        endTab();
        const section = line.kind === 'chord' && line.chords.length === 0 ? sectionName(line.text) : null;
        out.push(section !== null ? `{comment: ${section}}` : serializeLine(line, chordProChord));
      }
    }
  }
  endTab();
  return out.join('\n').trimEnd() + '\n';
}

/** A chord as ChordPro writes it */
const chordProChord = (name: string) => `[${name}]`;

/**
 * `content` as Ultimate Guitar markup: inside `[tab]` blocks, each line of lyrics with chords becomes a line of `[ch]`
 * tags above the lyrics; elsewhere chords stay where they are, as `[ch]` tags.
 */
export function toUgMarkup(content: string): string {
  const normalized = normalize(content);
  let out = '';
  let lastIndex = 0;
  for (const match of normalized.matchAll(TAB_BLOCK)) {
    out += toUgChords(normalized.substring(lastIndex, match.index));
    out += TAB_START + match[1].split('\n').map(ugTabLine).join('\n') + TAB_END;
    lastIndex = match.index + match[0].length;
  }
  return out + toUgChords(normalized.substring(lastIndex));
}

/** `text` with its chord tags written as Ultimate Guitar's */
function toUgChords(text: string): string {
  return text.replace(CHORD_TAG, (_, name: string) => UG_CHORD_START + name + UG_CHORD_END);
}

/** A line of a `[tab]` block as a line of chords above the lyrics, or as it is if it has no chords or is tablature */
function ugTabLine(line: string): string {
  const parsed = parseLine(line);
  if (parsed.kind !== 'chord' || parsed.chords.length === 0) return toUgChords(line);

  let chords = '';
  let column = 0;
  for (const { offset, name } of [...parsed.chords].sort((a, b) => a.offset - b.offset)) {
    // a chord that would touch the one before it moves right, so the two stay readable
    const position = column === 0 ? offset : Math.max(offset, column + 1);
    chords += ' '.repeat(position - column) + UG_CHORD_START + name + UG_CHORD_END;
    column = position + name.length;
  }
  return parsed.text.trim() ? `${chords}\n${parsed.text.trimEnd()}` : chords;
}

/** `content` with its chords on lines of their own. The tags don't count towards the columns, so the chords stay above the right characters. */
export function toPlainText(content: string): string {
  return toUgMarkup(content).replace(UG_TAGS, '');
}

/** The most bytes of UTF-8 a name gets, leaving room for an extension in the 255 most file systems allow */
const MAX_NAME_BYTES = 180;
/** Characters Windows, Android or iOS don't allow in a file name */
const NOT_ALLOWED = /[\\/:*?"<>|\u0000-\u001f\u007f-\u009f]/g;
/** Names Windows keeps for devices, whatever the extension */
const RESERVED = /^(con|prn|aux|nul|com\d|lpt\d)(\..*)?$/i;

/** `name` with what file systems don't allow replaced, and cut short if it's too long; `fallback` if nothing is left. */
export function safeFileName(name: string, fallback: string): string {
  const allowed = name.replace(NOT_ALLOWED, '_').trim().replace(/^\.+/, '');
  const encoder = new TextEncoder();
  let cut = '';
  let bytes = 0;
  for (const character of allowed) {
    bytes += encoder.encode(character).length;
    if (bytes > MAX_NAME_BYTES) break;
    cut += character;
  }
  // Windows drops a dot or space at the end
  const trimmed = cut.replace(/[. ]+$/, '').trimStart();
  if (/^_*$/.test(trimmed)) return fallback;
  return RESERVED.test(trimmed) ? `_${trimmed}` : trimmed;
}

/** What a tab's exported file is called, which Import folder in the app reads back as the same song. */
export function exportFileName(songName: string, artistName: string, format: TabFileFormat): string {
  const song = [songName.trim(), artistName.trim()].filter(Boolean).join(' - ');
  return `${safeFileName(song, 'tab')}.${FILE_TYPES[format].extension}`;
}
