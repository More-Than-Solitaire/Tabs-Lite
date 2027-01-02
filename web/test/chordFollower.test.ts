// Port of the app's `ChordFollowerTest.kt`, without its tests of the usage metrics' counts.
import { beforeEach, describe, expect, it } from 'vitest';
import { ChordFollower, type ChordFollowerOptions } from '../src/model/chordFollower';
import type { ChordSequence } from '../src/model/chordSequence';
import { DEFAULT_CALIBRATION } from '../src/model/chordTemplate';
import { OCTAVE_BANDS, ChromaExtractor, WINDOW_SIZE, type ChromaFrame } from '../src/model/chroma';
import { seededRandom, sequenceOf, SHAPES, SyntheticGuitar, unitLength, type Random } from './syntheticGuitar';

/** Milliseconds between frames */
const FRAME_MS = 43;
/** A verse of eight chords */
const SONG = '[Verse]\n{ch:C} {ch:G} {ch:Am} {ch:F} {ch:C} {ch:G} {ch:F} {ch:C}';
const SONG_CHORDS = ['C', 'G', 'Am', 'F', 'C', 'G', 'F', 'C'];
/** A song's verse twice */
const TWO_VERSES = '[Verse]\n{ch:C} {ch:G} {ch:Am} {ch:F}\n[Verse]\n{ch:C} {ch:G} {ch:Am} {ch:F}';
/** Nine lines: a verse, six lines of D and A, and a last line of chords that sound nothing like the rest */
const LONG_SONG = `{ch:C} {ch:G} {ch:Am} {ch:F}\n\n${Array(6).fill('{ch:D} {ch:A}').join('\n\n')}\n\n{ch:Bb} {ch:Eb}`;

/** The noise in the frames, the same every run */
let random: Random;
beforeEach(() => void (random = seededRandom(7)));

const frame = (chroma: Float64Array, rest: Partial<ChromaFrame> = {}): ChromaFrame => ({ chroma: unitLength(chroma), rms: 0.1, flux: 0, flatness: 0.05, lowestHz: 0, highestHz: 0, octaveEnergy: new Float64Array(OCTAVE_BANDS), ...rest });
const randomChroma = (max: number) => Float64Array.from({ length: 12 }, () => random(0, max));
const silence: ChromaFrame = { chroma: new Float64Array(12), rms: 0, flux: 0, flatness: 1, lowestHz: 0, highestHz: 0, octaveEnergy: new Float64Array(OCTAVE_BANDS) };
const noise = () => frame(randomChroma(1), { flatness: 0.6 });

/** Roughly what the microphone hears for `chord` moved up `offset` half steps: its notes, a bit of the fifth above each, and noise */
function heard(chord: string, offset = 0, rest: Partial<ChromaFrame> = {}): ChromaFrame {
  const { pitchClasses } = sequenceOf(`{ch:${chord}}`).events[0];
  const chroma = randomChroma(0.25);
  for (let p = 0; p < 12; p++) {
    if (!(pitchClasses & (1 << p))) continue;
    chroma[(p + offset) % 12] += 1;
    chroma[(p + offset + 7) % 12] += 0.15;
  }
  return frame(chroma, rest);
}

/** Someone playing to a follower */
class Player {
  readonly follower: ChordFollower;
  /** The time of the next frame, in ms */
  private nowMs = 0;

  constructor(song: string | ChordSequence, options?: ChordFollowerOptions) {
    this.follower = new ChordFollower(typeof song === 'string' ? sequenceOf(song) : song, options);
  }

  get at(): number {
    return this.follower.state.eventIndex;
  }

  /** Feeds frames for `seconds`, returning the position halfway through */
  hear(seconds: number, next: () => ChromaFrame): number {
    const start = this.nowMs;
    let atMiddle = this.at;
    while (this.nowMs < start + Math.trunc(seconds * 1000)) {
      this.hearOne(next());
      if (this.nowMs - FRAME_MS <= start + Math.trunc(seconds * 500)) atMiddle = this.at;
    }
    return atMiddle;
  }

  hearOne(next: ChromaFrame): void {
    this.follower.process(next, this.nowMs);
    this.nowMs += FRAME_MS;
  }

  /** Plays `chord` moved up `offset` half steps for `seconds`, returning the position halfway through */
  play(chord: string, seconds: number, offset = 0): number {
    return this.hear(seconds, () => heard(chord, offset));
  }

  /** Plays each of `chords` for `seconds`, returning the position halfway through each */
  playAll(chords: string[], seconds: number, offset = 0): number[] {
    return chords.map((chord) => this.play(chord, seconds, offset));
  }

  /** Picks each of `notes` (pitch classes) in turn for a quarter of a second, with the previous one still ringing; returns every position */
  pick(notes: number[], seconds: number): number[] {
    const start = this.nowMs;
    const positions: number[] = [];
    while (this.nowMs < start + seconds * 1000) {
      const note = Math.trunc((this.nowMs - start) / 250);
      const chroma = randomChroma(0.15);
      const current = notes[note % notes.length];
      chroma[current] += 1;
      chroma[notes[(note + notes.length - 1) % notes.length]] += 0.5;
      chroma[(current + 7) % 12] += 0.15;
      this.hearOne(frame(chroma, { flatness: 0.1 }));
      positions.push(this.at);
    }
    return positions;
  }
}

/** The numbers from `first` to `last` */
const range = (first: number, last: number) => Array.from({ length: last - first + 1 }, (_, i) => first + i);

describe('the position', () => {
  it('follows chords played in order', () => {
    const player = new Player(SONG);
    const positions = player.playAll(SONG_CHORDS, 2);
    // the first chords are spent working out the key; after that it's on the chord being played
    expect(positions.slice(2)).toEqual(range(2, 7));
    expect(player.follower.state).toMatchObject({ eventIndex: 7, status: 'Following', keyOffset: 0 });
  });

  it('follows when the tempo changes', () => {
    const player = new Player(SONG);
    const positions = SONG_CHORDS.map((chord, i) => player.play(chord, i < 4 ? 2.5 : 1));
    expect(positions.slice(2)).toEqual(range(2, 7));
  });

  it('moves through repeated chords at the learned tempo', () => {
    const player = new Player('{ch:C} {ch:G} {ch:Am} {ch:F} {ch:Dm} {ch:Dm} {ch:G} {ch:G} {ch:C} {ch:C}');
    const positions = player.playAll(['C', 'G', 'Am', 'F', 'Dm', 'Dm', 'G', 'G', 'C', 'C'], 1.5);
    expect(player.follower.secondsPerChord).toBeGreaterThan(1.3);
    expect(player.follower.secondsPerChord).toBeLessThan(1.9);
    expect(positions.slice(3)).toEqual(range(3, 9));
  });

  it('follows a skipped chord', () => {
    const player = new Player(SONG);
    player.playAll(['C', 'G', 'Am', 'F'], 2);
    // skip the C at index 4
    player.play('G', 2);
    expect(player.at).toBe(5);
    expect(player.play('F', 2)).toBe(6);
  });

  it('jumps back to repeat a section', () => {
    const player = new Player('[Verse]\n{ch:C} {ch:G} {ch:Am} {ch:F}\n[Chorus]\n{ch:Dm} {ch:G} {ch:E7} {ch:Am}\n[Outro]\n{ch:C}');
    player.playAll(['C', 'G', 'Am', 'F', 'Dm', 'G', 'E7', 'Am'], 2);
    expect(player.at).toBe(7);
    // chorus again
    player.play('Dm', 2);
    expect(player.at).toBe(4);
    expect(player.playAll(['G', 'E7'], 2)).toEqual([5, 6]);
  });

  it('holds through silence and noise', () => {
    const player = new Player(SONG);
    player.playAll(['C', 'G', 'Am'], 2);
    expect(player.at).toBe(2);
    player.hear(5, () => silence);
    expect(player.at).toBe(2);
    player.hear(5, noise);
    expect(player.at).toBe(2);
    expect(player.play('F', 2)).toBe(3);
  });

  it('carries on from the same chord after a pause', () => {
    const player = new Player(SONG, { knownKeyOffset: 0 });
    player.playAll(['C', 'G', 'Am', 'F'], 2);
    // the F's last moments sound like the G further on, and so does the first touch of the strings after the player
    // stops to work out the next chord; the silence between mustn't count as hearing a G throughout
    player.play('G', 0.1);
    player.hear(6, () => silence);
    player.play('G', 0.1);
    expect(player.at).toBe(3);
    player.hear(3, () => silence);
    expect(player.playAll(['C', 'G'], 2)).toEqual([4, 5]);
  });

  it("counts a chord's simpler form as the chord", () => {
    const line = '{ch:D} {ch:A} {ch:Bm} {ch:G}\n{ch:D} {ch:A6} {ch:G} {ch:A}';
    const player = new Player(`[Verse]\n${line}\n${line}`, { knownKeyOffset: 0 });
    // an A where the tab has an A6: the A two chords on matches it better, but isn't next
    const positions = player.playAll(['D', 'A', 'Bm', 'G', 'D', 'A', 'G', 'A', 'D'], 2);
    expect(positions.slice(1)).toEqual(range(1, 8));
    expect(player.follower.state.status).toBe('Following');
  });

  it('goes back to a chord it skipped when that is played next', () => {
    const player = new Player('[Verse]\n{ch:C} {ch:G} {ch:Am} {ch:F} {ch:C} {ch:Dm} {ch:F} {ch:C}', { knownKeyOffset: 0 });
    player.play('C', 2);
    // something like the Am makes it skip the G, which is what the player goes on to
    player.play('Am', 0.8);
    expect(player.at).toBe(2);
    player.play('G', 0.9);
    expect(player.at).toBe(1);
    expect(player.play('Am', 2)).toBe(2);
  });

  it('follows picked chords', () => {
    // picking C's E and G alone sounds like Em, the next chord
    const player = new Player('{ch:Am} {ch:C} {ch:Em} {ch:G}', { knownKeyOffset: 0 });
    player.pick([9, 0, 4], 3);
    expect(player.at).toBe(0);
    const onC = player.pick([0, 4, 7], 4);
    expect(onC.at(-1)).toBe(1);
    expect(onC).not.toContain(2);
    expect(player.pick([4, 7, 11], 4).at(-1)).toBe(2);
  });

  it('does not jump many lines ahead to a chord that matches', () => {
    const player = new Player(LONG_SONG, { knownKeyOffset: 0 });
    player.playAll(['C', 'G', 'Am', 'F'], 2);
    expect(player.at).toBe(3);
    player.play('Bb', 10);
    expect(player.at).toBeLessThan(sequenceOf(LONG_SONG).events.findIndex((e) => e.name === 'Bb'));
  });

  it('stays within the screen, but always reaches the next chords', () => {
    const player = new Player(LONG_SONG, { knownKeyOffset: 0 });
    player.follower.lastVisibleEventIndex = 0;
    // only the first chord is on screen, but the next ones can still be reached
    expect(player.playAll(['G', 'Am'], 2)).toEqual([1, 2]);
    player.follower.lastVisibleEventIndex = 3;
    // the first A (5) is off the screen and more than two chords ahead
    player.play('A', 6);
    expect(player.at).toBeLessThanOrEqual(4);
  });

  it('starts where it is told', () => {
    expect(new Player(SONG, { startIndex: 4 }).playAll(['C', 'G', 'F', 'C'], 2).at(-1)).toBe(7);
  });

  it('follows strummed audio', () => {
    const rate = 48_000;
    const chords = ['G', 'D', 'Em', 'C', 'G', 'D', 'C', 'C', 'G'];
    const strumSamples = rate / 2;
    const audio = new Float32Array(chords.length * 4 * strumSamples + rate);
    const guitar = new SyntheticGuitar(rate);
    chords.forEach((chord, i) => {
      for (let strum = 0; strum < 4; strum++) guitar.strum(audio, (i * 4 + strum) * strumSamples, SHAPES[chord], strumSamples);
    });
    const extractor = new ChromaExtractor(rate);
    const follower = new ChordFollower(sequenceOf(chords.map((chord) => `{ch:${chord}}`).join(' ')));
    const atMiddle: number[] = [];
    for (let start = 0; start + WINDOW_SIZE <= audio.length; start += 2048) {
      const endMs = Math.trunc(((start + WINDOW_SIZE) * 1000) / rate);
      follower.process(extractor.process(audio, start), endMs);
      // the position at the middle of each chord's two seconds
      if (atMiddle.length < chords.length && endMs >= atMiddle.length * 2000 + 1000) atMiddle.push(follower.state.eventIndex);
    }
    expect(atMiddle.slice(2)).toEqual(range(2, 8));
    expect(follower.state).toMatchObject({ eventIndex: 8, keyOffset: 0, status: 'Following' });
  });

  it('goes back on script after wandering', () => {
    const player = new Player(SONG);
    player.playAll(['C', 'G', 'Am', 'F'], 2);
    // noodle on a chord that isn't next for a while
    player.play('Am', 0.5);
    expect(player.at).toBe(3);
    player.play('C', 2);
    expect(player.at).toBe(4);
    expect(player.play('G', 2)).toBe(5);
  });

  it('stays on the first chord when the song ends on it too', () => {
    // a long intro on C, in a song that ends on C: the last chord sounds just as right as the first
    const player = new Player(SONG);
    player.play('C', 90);
    expect(player.at).toBe(0);
    expect(player.play('G', 2)).toBe(1);
  });

  it('stays on the first chord while it is strummed', () => {
    const player = new Player(SONG);
    let frames = 0;
    player.hear(90, () => heard('C', 0, { flux: frames++ % 12 === 0 ? 1 : 0 }));
    expect(player.at).toBe(0);
  });

  it('stays on the last chord', () => {
    const player = new Player(SONG);
    player.playAll(SONG_CHORDS, 2);
    player.play('C', 90);
    expect(player.at).toBe(7);
  });

  it('stays on a chord while its bass says it is not the slash chord after it', () => {
    // the player holds a D; the tab's next chord, D/F#, has the same notes, and only its F# bass tells it apart
    const player = new Player('{ch:C} {ch:G} {ch:Am} {ch:D} {ch:D/F#} {ch:G} {ch:C}', { knownKeyOffset: 0 });
    player.playAll(['C', 'G', 'Am'], 1);
    for (let i = 0; i < 16; i++) {
      player.hear(0.25, () => heard('D', 0, { lowestHz: 146.8 }));
      expect(player.at).toBe(3);
    }
    player.hear(1, () => heard('D', 0, { lowestHz: 92.5 }));
    expect(player.at).toBe(4);
    expect(player.play('G', 1)).toBe(5);
  });

  it('moves from a chord to its slash chord with the tempo when no bass is heard', () => {
    const player = new Player('{ch:C} {ch:G} {ch:Am} {ch:F} {ch:D} {ch:D/F#} {ch:G}', { knownKeyOffset: 0 });
    player.playAll(['C', 'G', 'Am', 'F'], 1.5);
    expect(player.playAll(['D', 'D', 'G'], 1.5)).toEqual([4, 5, 6]);
  });

  it('learns the shortest chord length from chords held for twice', () => {
    const player = new Player(SONG, { knownKeyOffset: 0 });
    SONG_CHORDS.forEach((chord, i) => player.play(chord, [1, 2, 1, 2, 1, 2, 1, 1][i]));
    expect(player.follower.unitSeconds).toBeGreaterThan(0.8);
    expect(player.follower.unitSeconds).toBeLessThan(1.25);
  });

  it('moves through repeated chords at the shortest length, not the average', () => {
    // the G and F are held for two bars, so the average chord is longer than the bar each repeated Dm lasts
    const player = new Player('{ch:C} {ch:G} {ch:Am} {ch:F} {ch:Dm} {ch:Dm} {ch:Dm} {ch:Em}', { knownKeyOffset: 0 });
    player.play('C', 1.5);
    player.play('G', 3);
    player.play('Am', 1.5);
    player.play('F', 3);
    player.play('Dm', 4.5);
    expect(player.at).toBe(6);
    expect(player.play('Em', 1.5)).toBe(7);
    expect(player.follower.unitSeconds).toBeGreaterThan(1.2);
    expect(player.follower.unitSeconds).toBeLessThan(1.9);
    expect(player.follower.secondsPerChord).toBeGreaterThan(player.follower.unitSeconds!);
  });
});

describe('the key', () => {
  it('finds the capo', () => {
    const player = new Player(SONG, { capo: 2 });
    const positions = player.playAll(SONG_CHORDS, 2, 2);
    expect(player.follower.state.keyOffset).toBe(2);
    expect(positions.slice(2)).toEqual(range(2, 7));
  });

  it("follows chords played without the tab's capo", () => {
    // most players play the chords as written, without the capo the tab asks for
    const player = new Player(SONG, { capo: 2 });
    const positions = player.playAll(SONG_CHORDS, 2);
    expect(player.follower.state.keyOffset).toBe(0);
    expect(positions.slice(1)).toEqual(range(1, 7));
  });

  it("takes no capo over the tab's when the chords fit both", () => {
    // with the capo on 7 the tab's F C G D sound as C G D A, which is also the tab's C G D A played without it
    const player = new Player('{ch:F} {ch:C} {ch:G} {ch:D} {ch:A} {ch:E}', { capo: 7 });
    // following starts from the chord on the reading line
    player.follower.seek(1, 'Scrolled');
    // the chords fit both keys equally, so after 10 s of sound the likelier is chosen
    player.playAll(['C', 'G', 'D', 'A'], 3);
    expect(player.follower.state).toMatchObject({ keyOffset: 0, eventIndex: 4 });
  });

  it('finds a key offset the tab does not mention, following from the second chord', () => {
    const player = new Player(SONG);
    const positions = player.playAll(SONG_CHORDS, 2, 3);
    expect(player.follower.state.keyOffset).toBe(3);
    expect(positions.slice(1)).toEqual(range(1, 7));
  });

  it('follows from the first chord change while still working out the key', () => {
    const player = new Player(SONG);
    player.play('C', 1);
    expect(player.follower.state.status).toBe('Listening');
    // the position comes from every key until one is chosen
    expect(player.play('G', 2)).toBe(1);
  });

  it('is found again when the capo moves', () => {
    const player = new Player(TWO_VERSES);
    player.playAll(['C', 'G', 'Am', 'F'], 3);
    expect(player.follower.state.keyOffset).toBe(0);
    // the capo goes on the second fret for the second verse
    const positions = player.playAll(['C', 'G', 'Am', 'F'], 3, 2);
    expect(player.follower.state.keyOffset).toBe(2);
    expect(positions.at(-1)).toBe(7);
  });

  it('is worked out again after an exact tap', () => {
    // calibrating found no capo, but the player has put one on the fifth fret
    const player = new Player(SONG, { knownKeyOffset: 0 });
    player.follower.seek(2, 'Exact');
    player.play('Am', 4, 5);
    expect(player.follower.state.keyOffset).toBe(5);
    expect(player.play('F', 2, 5)).toBe(3);
  });

  it('is kept after a rough scroll', () => {
    const player = new Player(LONG_SONG);
    player.playAll(['C', 'G'], 3);
    expect(player.follower.state.keyOffset).toBe(0);
    // scrolled so the line's first chord is on the reading line, though they're two chords on
    player.follower.seek(0, 'Scrolled');
    player.playAll(['Am', 'F', 'D', 'A'], 3);
    expect(player.follower.state).toMatchObject({ keyOffset: 0, eventIndex: 5 });
  });

  it('is not searched for afresh after a scroll', () => {
    const player = new Player(SONG, { capo: 3 });
    player.play('C', 2);
    player.follower.seek(0, 'Scrolled');
    player.play('C', 1);
    expect(player.follower.state.keyOffset).toBe(0);
  });

  it('is kept, and the place too, through a riff the tab does not have', () => {
    const player = new Player(SONG);
    player.playAll(['C', 'G'], 3);
    expect(player.follower.state.keyOffset).toBe(0);
    // a riff on D, which isn't in the song but is in it with a capo on 2 (C) or 7 (G)
    player.play('D', 5);
    expect(player.follower.state.keyOffset).toBe(0);
    expect(player.at).toBeLessThanOrEqual(2);
    expect(player.playAll(['Am', 'F'], 3)).toEqual([2, 3]);
    expect(player.follower.state.keyOffset).toBe(0);
  });

  it('is followed at once if known', () => {
    const player = new Player(SONG, { knownKeyOffset: 2 });
    expect(player.follower.state).toMatchObject({ status: 'Following', keyOffset: 2 });
    player.play('C', 2, 2);
    expect(player.play('G', 2, 2)).toBe(1);
  });
});

describe('the player saying where they are', () => {
  it('moves the position', () => {
    const player = new Player(SONG);
    player.playAll(['C', 'G', 'Am'], 2);
    player.follower.seek(5);
    expect(player.at).toBe(5);
    expect(player.playAll(['F', 'C'], 2)).toEqual([6, 7]);
  });

  it('finds the chord beside one tapped near', () => {
    const player = new Player(SONG, { knownKeyOffset: 0 });
    // tapped the C, but the player is on the G after it
    player.follower.seek(4, 'Near');
    expect(player.playAll(['G', 'F'], 2)).toEqual([5, 6]);
  });

  it('finds the chord beside one tapped near, also with a pause right after', () => {
    const player = new Player(SONG, { knownKeyOffset: 0 });
    player.play('C', 2);
    player.follower.seek(3, 'Near');
    player.hear(3, () => silence);
    player.play('Am', 2);
    expect(player.at).toBe(2);
  });

  it('follows from where the player scrolled', () => {
    const player = new Player(LONG_SONG, { knownKeyOffset: 0 });
    player.playAll(['C', 'G'], 2);
    // the player scrolls down to the D and A lines with the G still in view, and plays from there
    player.follower.seek(8, 'Scrolled');
    expect(player.at).toBe(8);
    player.play('D', 2);
    expect(player.at).toBeGreaterThanOrEqual(6);
    expect(player.play('A', 2)).toBeGreaterThanOrEqual(7);
    expect([7, 8, 9]).toContain(player.at);
  });

  it('never goes before the chord the player set', () => {
    const player = new Player(LONG_SONG, { knownKeyOffset: 0 });
    player.follower.seek(6);
    player.playAll(['C', 'G', 'Am', 'F'], 3);
    expect(player.at).toBeGreaterThanOrEqual(6);
  });

  it('waits for the tapped chord while the last one rings', () => {
    const player = new Player('{ch:C} {ch:G} {ch:C} {ch:G} {ch:F} {ch:C}', { knownKeyOffset: 0 });
    player.playAll(['C', 'G'], 2);
    // the player taps the C they're about to play while the G rings on, and a G comes right after the C
    player.follower.seek(2);
    player.play('G', 1.5);
    expect(player.at).toBe(2);
    player.play('C', 2);
    expect(player.at).toBe(2);
    expect(player.play('G', 2)).toBe(3);
  });

  it('stops waiting for the tapped chord when something else is played', () => {
    const player = new Player(SONG, { knownKeyOffset: 0 });
    player.playAll(['C', 'G', 'Am'], 2);
    // tapped a chord ahead, then played the one after it
    player.follower.seek(4);
    expect(player.play('G', 2)).toBe(5);
  });
});

describe('what was heard', () => {
  it('is struggled with when nothing sounds like the song, after a while', () => {
    const player = new Player(SONG);
    player.hear(15, noise);
    expect(player.follower.state.struggling).toBe(false);
    player.hear(15, noise);
    expect(player.follower.state.struggling).toBe(true);
  });

  it('is not struggled with while following, or through silence', () => {
    const player = new Player(SONG);
    player.playAll(SONG_CHORDS, 4);
    expect(player.follower.state.struggling).toBe(false);
    const silent = new Player(SONG);
    silent.hear(60, () => silence);
    expect(silent.follower.state.struggling).toBe(false);
  });

  it('can be noisier with a calibration', () => {
    const noisy = () => heard('C', 0, { flatness: 0.55 });
    const strict = new Player(SONG);
    strict.hear(10, noisy);
    expect(strict.follower.state.status).toBe('Listening');
    const loose = new Player(SONG, { calibration: { ...DEFAULT_CALIBRATION, maxFlatness: 0.6 } });
    loose.hear(10, noisy);
    expect(loose.follower.state.status).toBe('Following');
  });

  it('includes strums whose attack is dropped as noise', () => {
    const player = new Player(SONG, { knownKeyOffset: 0 });
    // a strum every half second: its attack a broadband frame too flat to match, then the chord ringing
    for (let i = 0; i < 8; i++) {
      player.hearOne({ ...noise(), flux: 1 });
      player.hear(0.45, () => heard('C', 0, { flux: 0.01 }));
    }
    expect(player.follower.recentOnsetCount).toBeGreaterThanOrEqual(7);
  });

  it('is accounted for frame by frame', () => {
    const { follower } = new Player(SONG);
    const uses = [silence, noise(), heard('C')].map((next, i) => {
      follower.process(next, i * FRAME_MS);
      return follower.lastFrameUse;
    });
    expect(uses).toEqual(['Silent', 'Noise', 'Used']);
  });
});
