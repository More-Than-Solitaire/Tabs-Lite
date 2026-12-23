import { describe, expect, it } from 'vitest';
import { isBigChange } from '../src/model/fixSize';

// The app's FixSizeTest has the same cases
describe('isBigChange', () => {
  const line = '[tab]{ch:G}Amazing grace how {ch:C}sweet the {ch:G}sound[/tab]';
  const tab = [1, 2, 3, 4].map((verse) => `[Verse ${verse}]\n${Array(4).fill(line).join('\n')}`).join('\n\n');
  const big = (edited: string, description = '', original = tab) => isBigChange(original, edited, description);

  it('is false for typos and a few chords', () => {
    expect(big(tab)).toBe(false);
    expect(big(tab.replace('Amazing', 'Amazin').replace('{ch:C}', '{ch:Cadd9}'))).toBe(false);
  });

  it('ignores spacing and where chords sit', () => {
    expect(big(tab.replaceAll('{ch:C}sweet the ', 'sweet  {ch:C}the ').replaceAll('{ch:G}Amazing', 'Ama{ch:G}zing'))).toBe(false);
  });

  it('is true for removing, adding or rewriting a lot', () => {
    expect(big(tab.slice(0, tab.indexOf('[Verse 3]')))).toBe(true);
    expect(big(`${tab}\n\n${tab}`)).toBe(true);
    expect(big(tab.replaceAll('Amazing grace how', 'Some other words'))).toBe(true);
  });

  it('is true for a different key', () => {
    expect(big(tab.replaceAll('{ch:G}', '{ch:A}').replaceAll('{ch:C}', '{ch:D}'))).toBe(true);
  });

  it('is false for moving notes into the description', () => {
    const notes = Array.from({ length: 8 }, (_, i) => `Play this part ${i} slowly, and let every string ring out`).join('\n');
    expect(big(tab, notes, `${notes}\n\n${tab}`)).toBe(false);
    // just removing them is
    expect(big(tab, '', `${notes}\n\n${tab}`)).toBe(true);
  });

  it('lets a short tab still be fixed', () => {
    expect(big('[tab]{ch:D}Amazing {ch:A}grace[/tab]', '', '[tab]{ch:G}Amazing {ch:C}grace[/tab]')).toBe(false);
  });

  it('is true for rewritten tablature', () => {
    const original = Array(6).fill('[tab]e|--0--1--|--3-----|\nB|--1--1--|--0-----|[/tab]').join('\n\n');
    expect(big(original.replace('--3--', '--5--'), '', original)).toBe(false);
    expect(big(original.replaceAll('--3--', '--5--').replaceAll('--0--1--', '--2--2--'), '', original)).toBe(true);
  });
});
