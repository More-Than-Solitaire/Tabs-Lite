import { describe, expect, it } from 'vitest';
import { parseTabContent, type ContentBlock } from '../src/model/tabContent';
import { heightRatio } from '../src/model/tabLayout';
import { availableViewModes, blocksInMode, TAB_VIEW_MODES, type TabViewMode } from '../src/model/tabViewMode';

/** The blocks of `content` in `mode` */
function shown(content: string, mode: TabViewMode): ContentBlock[] {
  const { blocks } = parseTabContent(content);
  const result = blocksInMode(mode, blocks);
  expect(result).toHaveLength(blocks.length); // every block keeps its index
  return result;
}

/** A block's text, with its chords in place */
const blockText = (block: ContentBlock): string =>
  block.tab
    ? block.lines.map((line) => line.text).join('\n')
    : block.lines.map((parts) => parts.map((part) => (part.kind === 'chord' ? part.chord : part.text)).join('')).join('\n');

/** The text of each block of `content` with something to show in `mode`, with the room kept for chords' buttons as a single space */
const text = (content: string, mode: TabViewMode): string[] =>
  shown(content, mode)
    .map((block) => blockText(block).replace(/[ \u00A0]+/g, ' ').replace(/ \n/g, '\n').trim())
    .filter(Boolean);

const chordsOf = (blocks: ContentBlock[]): string[] =>
  blocks.flatMap((block) => (block.tab ? block.lines.flatMap((line) => line.chords.map((c) => c.chord)) : block.lines.flat().flatMap((part) => (part.kind === 'chord' ? [part.chord] : []))));

// ported from the app's TabViewModeTest.kt
describe('lyrics only', () => {
  it('leaves out chords and keeps section names', () => {
    const content = '[Intro]\n{ch:G} {ch:D} x2\n\n[Verse 1]\n[tab]{ch:G}Paper lanterns {ch:D}on the water[/tab]\n[tab]{ch:Em}drifting slowly[/tab]';
    expect(text(content, 'LyricsOnly')).toEqual(['[Intro]\n\n[Verse 1]', 'Paper lanterns on the water', 'drifting slowly']);
    expect(chordsOf(shown(content, 'LyricsOnly'))).toEqual([]);
  });

  it('closes the room made for chords', () => {
    expect(shown('[tab]{ch:C}Hold     the {ch:D}  light {ch:G}[/tab]', 'LyricsOnly').map(blockText)).toEqual(['Hold the light']);
    expect(shown('Hold {ch:C} the light', 'LyricsOnly').map(blockText)).toEqual(['Hold the light']);
    expect(shown('[tab]Hold{ch:C} the light[/tab]', 'LyricsOnly').map(blockText)).toEqual(['Hold the light']);
  });

  it('leaves out tablature but keeps its section', () => {
    const content = "[Solo]\n[tab]e|--------3-0----|\nB|-1-0-1---------|[/tab]\n[Verse]\nThere's a kettle on the ember (x2)";
    expect(text(content, 'LyricsOnly')).toEqual(['[Solo]', "[Verse]\nThere's a kettle on the ember (x2)"]);
  });

  it('keeps the gap before a block that is left out', () => {
    const content = '[tab]{ch:G}Paper lanterns[/tab]\n\n[tab]{ch:G} {ch:D}[/tab]\n[tab]{ch:G}Hold the light[/tab]';
    expect(shown(content, 'LyricsOnly').map((block) => block.spaceBefore)).toEqual([false, false, true]);
  });

  it('keeps links on their text', () => {
    const [block] = shown('[tab]{ch:G}See   www.example.com now[/tab]', 'LyricsOnly');
    expect(block.lines[0]).toContainEqual({ kind: 'link', text: 'www.example.com', href: 'https://www.example.com' });
  });
});

describe('chord map', () => {
  it("lists each section's chords", () => {
    const content = '[Verse 1]\n[tab]{ch:G}Paper {ch:G}lanterns {ch:D}on[/tab]\n[tab]{ch:Em}drifting {ch:C}slowly[/tab]\n[Chorus]\n[tab]{ch:C}Hold the light[/tab]';
    expect(text(content, 'ChordMap')).toEqual(['[Verse 1]\nG D · Em C', '[Chorus]\nC']);
    expect(chordsOf(shown(content, 'ChordMap').slice(0, 1))).toEqual(['G', 'D', 'Em', 'C']);
  });

  it('keeps the chord the tab has for a simplified one', () => {
    const { blocks } = parseTabContent('[tab]{ch:G}Paper[/tab]', ['G7']);
    expect(blocksInMode('ChordMap', blocks)[0].lines[1]).toContainEqual({ kind: 'chord', chord: 'G', original: 'G7' });
  });

  it('folds repeated lines', () => {
    const verse = '{ch:G}aa {ch:D}bb\n{ch:Em}cc {ch:C}dd\n';
    expect(text(`[Verse]\n${verse}${verse}{ch:G}end`, 'ChordMap')).toEqual(['[Verse]\n( G D · Em C ) ×2 · G']);
    expect(text('[Intro]\n{ch:G} {ch:D}\n{ch:G} {ch:D}\n{ch:G} {ch:D}', 'ChordMap')).toEqual(['[Intro]\nG D ×3']);
  });

  it('names sections without headers by their first words', () => {
    const content = '{ch:Am}Under the bridge we waited for the morning train\n{ch:F}and more\n\n{ch:C}Morning came';
    expect(text(content, 'ChordMap')).toEqual(['Under the bridge we waited for…\nAm · F\n\nMorning came\nC']);
  });

  it('keeps the name of a section without chords', () => {
    const content = '[Solo]\n[tab]e|--------3-0----|\nB|-1-0-1---------|[/tab]\n[Verse]\n{ch:G}Paper';
    expect(text(content, 'ChordMap')).toEqual(['[Solo]', '[Verse]\nG']);
  });
});

it("doesn't offer a mode with nothing to show", () => {
  const available = (content: string) => availableViewModes(parseTabContent(content).blocks);
  expect(available('[tab]{ch:G}Paper lanterns[/tab]')).toEqual([...TAB_VIEW_MODES]);
  expect(available('[Intro]\n{ch:G} {ch:Am7} x2')).toEqual(['Default', 'ChordMap']);
  expect(available('[Solo]\n[tab]e|--------3-0----|\nB|-1-0-1---------|[/tab]')).toEqual(['Default']);
});

describe('height ratio', () => {
  it('is smaller for shorter views', () => {
    const { blocks } = parseTabContent('[Verse]\n[tab]{ch:G}Paper lanterns[/tab]\n[tab]{ch:G}on the water[/tab]');
    expect(heightRatio(blocks, blocks, false)).toBe(1);
    const lyrics = heightRatio(blocksInMode('LyricsOnly', blocks), blocks, false);
    expect(lyrics).toBeGreaterThan(0.4);
    expect(lyrics).toBeLessThan(0.9);
  });

  it('is smaller with compact spacing in every mode', () => {
    const { blocks } = parseTabContent('[Intro]\n{ch:G} {ch:D}\n\n[Verse]\n[tab]{ch:G}Paper lanterns[/tab]\n\n[tab]{ch:G}on the water[/tab]');
    for (const mode of TAB_VIEW_MODES) {
      const inMode = blocksInMode(mode, blocks);
      expect(heightRatio(inMode, blocks, true), mode).toBeLessThan(heightRatio(inMode, blocks, false));
    }
  });
});
