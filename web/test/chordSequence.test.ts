// Port of the app's `ChordSequenceTest.kt`.
import { expect, it } from 'vitest';
import { distinctChords, eventAt, nextDifferentChord, pitchClassSet } from '../src/model/chordSequence';
import { sequenceOf } from './syntheticGuitar';

const names = (content: string) => sequenceOf(content).events.map((e) => e.name);

it('has the chords in playing order', () => {
  const { events } = sequenceOf("[Intro]\n{ch:C} {ch:Em}\n[tab]{ch:Am}Hey there {ch:G}Delilah[/tab]\n[tab]What's it {ch:F}like[/tab]");
  expect(events.map((e) => e.name)).toEqual(['C', 'Em', 'Am', 'G', 'F']);
  expect(events.map((e) => e.index)).toEqual([0, 1, 2, 3, 4]);
});

it('leaves out chords it cannot read', () => {
  expect(names('{ch:C} {ch:C12345678901} {ch:Cadd99999999999} {ch:G}')).toEqual(['C', 'G']);
  expect(names('{ch:C} {ch:N.C.} {ch:x} {ch:G}')).toEqual(['C', 'G']);
  expect(names('just some words')).toEqual([]);
});

it('says where each chord is', () => {
  const inTab = sequenceOf('[Verse]\n[tab]first line\nHey {ch:G}there[/tab]').events[0];
  expect(inTab).toMatchObject({ blockIndex: 1, lineIndex: 1, column: 4, line: 2 });
  const inline = sequenceOf('{ch:G} {ch:D/F#}').events[1];
  expect(inline).toMatchObject({ name: 'D/F#', blockIndex: 0, lineIndex: 0, column: 2, line: 0 });
});

it('knows the notes of the chords', () => {
  const [am7, gOverB, bFlat] = sequenceOf('{ch:Am7} {ch:G/B} {ch:Bb}').events;
  expect(am7).toMatchObject({ root: 9, bass: null, pitchClasses: pitchClassSet([9, 0, 4, 7]) });
  expect(gOverB).toMatchObject({ root: 7, bass: 11, pitchClasses: pitchClassSet([7, 11, 2]) });
  expect(bFlat.root).toBe(10);
});

it('starts sections at the first chord after a header', () => {
  const sequence = sequenceOf(
    '[Verse 1]\n[tab]{ch:C}one {ch:G}two[/tab]\n[Chorus]\n[tab]{ch:F}three {ch:C}four[/tab]\n' +
      '[Verse 2]\n[tab]{ch:C}five {ch:G}six[/tab]\n[Chorus]\n[tab]{ch:F}seven {ch:C}eight[/tab]',
  );
  expect(sequence.sectionStarts).toEqual([0, 2, 4, 6]);
  expect(distinctChords(sequence).map((e) => e.name)).toEqual(['C', 'G', 'F']);
  // text between [tab] blocks is one block, so headers and chord lines share it
  expect(sequenceOf('[Intro]\n{ch:C} {ch:G}\n\n[Outro]\n{ch:F} {ch:C}').sectionStarts).toEqual([0, 2]);
});

it('finds the chord being played at a place in the tab', () => {
  const sequence = sequenceOf('[tab]one {ch:C}two {ch:G}three[/tab]\n[Outro]\n[tab]four {ch:F}five[/tab]\nthe end');
  const [c, g, f] = sequence.events;
  expect(eventAt(sequence, c.blockIndex, 0, c.column + 2)).toBe(c);
  expect(eventAt(sequence, g.blockIndex, 0, g.column)).toBe(g);
  // before the line's first chord, or on a line without any: the next one
  expect(eventAt(sequence, c.blockIndex, 0, 0)).toBe(c);
  expect(eventAt(sequence, f.blockIndex - 1, 0, 3)).toBe(f);
  // after the last chord
  expect(eventAt(sequence, f.blockIndex + 1, 0, 0)).toBeNull();
});

it('finds the next chord with another name', () => {
  const sequence = sequenceOf('{ch:G} {ch:G} {ch:C}');
  expect(nextDifferentChord(sequence, 0)).toBe(2);
  expect(nextDifferentChord(sequence, 2)).toBeNull();
});
