import { describe, expect, it } from 'vitest';
import {
  CastScrollFollower,
  contentPositionAt,
  decodeCommand,
  type CastCommand,
  decodeTvMessage,
  EMPTY_TV_STATE,
  encodeTvMessage,
  encodeCommand,
  fitsInMessage,
  tvAutoscrollSpeed,
  yForContentPosition,
} from './cast';

describe('cast messages', () => {
  it('writes commands as the app does, with the full Kotlin type names', () => {
    expect(JSON.parse(encodeCommand({ type: 'Transpose', steps: 4 }))).toEqual({
      v: 1,
      message: { type: 'com.gbros.tabslite.data.cast.CastCommand.Transpose', steps: 4 },
    });
    expect(JSON.parse(encodeCommand({ type: 'Stop' }))).toEqual({ v: 1, message: { type: 'com.gbros.tabslite.data.cast.CastCommand.Stop' } });
  });

  it('leaves out fields that are not set, so the TV keeps its defaults', () => {
    const open = JSON.parse(encodeCommand({ type: 'OpenTab', tabId: '7', transpose: 2, instrument: undefined }));
    expect(open.message).toEqual({ type: 'com.gbros.tabslite.data.cast.CastCommand.OpenTab', tabId: '7', transpose: 2 });
  });

  it("reads the TV's state, with defaults for what it doesn't say", () => {
    const text = JSON.stringify({
      v: 1,
      message: { type: 'com.gbros.tabslite.data.cast.CastTvMessage.State', tabId: '7', title: 'Song', autoscroll: true, position: 3.5, future: 1 },
    });
    expect(decodeTvMessage(text)).toEqual({
      type: 'State',
      state: {
        tabId: '7',
        title: 'Song',
        transpose: 0,
        simplify: false,
        autoscroll: true,
        progress: 0,
        fontSizeSp: 0,
        autoscrollSpeed: null,
        useFlats: null,
        chords: null,
        simplifyLevel: null,
        position: 3.5,
      },
    });
  });

  it('says how chords are simplified, and which ones it shows', () => {
    const state = { ...EMPTY_TV_STATE, tabId: '7', simplify: true, simplifyLevel: 2, chords: ['G', 'D'] };
    expect(decodeTvMessage(encodeTvMessage({ type: 'State', state }))).toEqual({ type: 'State', state });
  });

  it('reads the requests for content and the receiver page saying the TV has no app', () => {
    expect(decodeTvMessage('{"v":1,"message":{"type":"com.gbros.tabslite.data.cast.CastTvMessage.NeedsContent","tabId":"9"}}')).toEqual({
      type: 'NeedsContent',
      tabId: '9',
    });
    expect(decodeTvMessage('{"v":1,"message":{"type":"NotInstalled"}}')).toEqual({ type: 'NotInstalled' });
  });

  it('ignores messages from a newer app, and text that is not ours', () => {
    expect(decodeTvMessage('{"v":2,"message":{"type":"com.gbros.tabslite.data.cast.CastTvMessage.State"}}')).toEqual({ type: 'unknown' });
    expect(decodeTvMessage('{"v":1,"message":{"type":"Hologram"}}')).toEqual({ type: 'unknown' });
    expect(decodeTvMessage('not json')).toBeNull();
    expect(decodeTvMessage('[1]')).toBeNull();
  });

  it('counts message size in bytes', () => {
    expect(fitsInMessage('a'.repeat(65_536))).toBe(true);
    expect(fitsInMessage('é'.repeat(40_000))).toBe(false);
  });

  it("maps the website's autoscroll speed onto the TV's slider", () => {
    expect(tvAutoscrollSpeed(1, 1, 10)).toBe(0);
    expect(tvAutoscrollSpeed(10, 1, 10)).toBe(1);
    expect(tvAutoscrollSpeed(5.5, 1, 10)).toBeCloseTo(0.5);
  });
});

describe('content positions', () => {
  // header from 0 to 100, blocks at 100–150, 150–250 and 250–300
  const blocks = [
    { top: 100, bottom: 150 },
    { top: 150, bottom: 250 },
    { top: 250, bottom: 300 },
  ];

  it('counts blocks and how far through one, and the header from -1 to 0', () => {
    expect(contentPositionAt(0, 0, blocks)).toBe(-1);
    expect(contentPositionAt(50, 0, blocks)).toBe(-0.5);
    expect(contentPositionAt(100, 0, blocks)).toBe(0);
    expect(contentPositionAt(200, 0, blocks)).toBe(1.5);
    expect(contentPositionAt(1000, 0, blocks)).toBe(3);
    expect(contentPositionAt(10, 0, [])).toBeNull();
  });

  it('finds the place of a position again', () => {
    for (const y of [0, 30, 100, 120, 200, 299]) {
      expect(yForContentPosition(contentPositionAt(y, 0, blocks)!, 0, blocks)).toBeCloseTo(y);
    }
    expect(yForContentPosition(10, 0, blocks)).toBe(300);
  });
});

describe('following the TV', () => {
  it('goes where the TV is, guessing ahead while it autoscrolls', () => {
    const follower = new CastScrollFollower();
    expect(follower.target(0)).toBeNull();
    follower.onTvPosition(1, 0, true);
    follower.onTvPosition(2, 1000, true);
    expect(follower.target(1000)).toBe(2);
    expect(follower.target(1200)).toBeCloseTo(2.2);
    // not more than 400 ms ahead: past that the TV has probably stopped
    expect(follower.target(5000)).toBeCloseTo(2.4);
  });

  it("stays still between the TV's states while it doesn't autoscroll", () => {
    const follower = new CastScrollFollower();
    follower.onTvPosition(1, 0, false);
    follower.onTvPosition(2, 1000, false);
    expect(follower.target(1300)).toBe(2);
  });

  it("leads while the user scrolls, ignoring the TV's older states until it catches up", () => {
    const follower = new CastScrollFollower();
    follower.onTvPosition(1, 0, false);
    follower.onUserScrolled(5, 100);
    expect(follower.leading).toBe(true);
    expect(follower.target(200)).toBeNull();
    follower.onTvPosition(1.2, 300, false); // sent before the TV got the seek
    expect(follower.target(300)).toBeNull();
    follower.onTvPosition(5.1, 400, false);
    expect(follower.leading).toBe(false);
    expect(follower.target(400)).toBe(5.1);
  });

  it("follows the TV again once the user hasn't scrolled for a while", () => {
    const follower = new CastScrollFollower();
    follower.onUserScrolled(5, 0);
    follower.onTvPosition(1, 2000, false);
    expect(follower.target(2000)).toBe(1);
  });
});

describe('the TV side of the messages', () => {
  it('reads the commands the website and the app send', () => {
    const commands: CastCommand[] = [
      { type: 'OpenTab', tabId: '7', transpose: 2, simplify: true, simplifyLevel: 1, useFlats: false, session: 's' },
      { type: 'Transpose', steps: 3 },
      { type: 'Simplify', enabled: true, level: 2, customization: '{}' },
      { type: 'UseFlats', enabled: true },
      { type: 'Autoscroll', running: true, speed: 0.5 },
      { type: 'SeekTo', percent: 0.5, position: 4.25 },
      { type: 'ScrollBy', pages: -1 },
      { type: 'Zoom', fontSizeSp: 20 },
      { type: 'PinChords', chords: ['C'] },
      { type: 'Stop' },
      { type: 'ContentFallback', tabId: '7', markup: '[ch]C[/ch]', songName: 'S', artistName: 'A', tabType: 'Chords', tabInstrument: '', capo: 2 },
    ];
    for (const command of commands) expect(decodeCommand(encodeCommand(command))).toEqual(command);
  });

  it("reads the app's Kotlin defaults, and ignores fields it doesn't know", () => {
    const text = '{"v":1,"message":{"type":"com.gbros.tabslite.data.cast.CastCommand.OpenTab","tabId":"7","transpose":0,"instrument":null,"mode":"x"}}';
    expect(decodeCommand(text)).toEqual({ type: 'OpenTab', tabId: '7', transpose: 0 });
  });

  it('treats a command missing a field it needs as not ours, as the app does', () => {
    expect(decodeCommand('{"v":1,"message":{"type":"com.gbros.tabslite.data.cast.CastCommand.Transpose"}}')).toBeNull();
    expect(decodeCommand('{"v":1,"message":{"type":"com.gbros.tabslite.data.cast.CastCommand.OpenTab"}}')).toBeNull();
  });

  it('ignores commands from a newer app, and text that is not ours', () => {
    expect(decodeCommand('{"v":2,"message":{"type":"com.gbros.tabslite.data.cast.CastCommand.Stop"}}')).toEqual({ type: 'unknown' });
    expect(decodeCommand('{"v":1,"message":{"type":"com.gbros.tabslite.data.cast.CastCommand.Levitate"}}')).toEqual({ type: 'unknown' });
    expect(decodeCommand('not json')).toBeNull();
  });

  it('writes the TV messages as the Android TV app does, with every field', () => {
    expect(JSON.parse(encodeTvMessage({ type: 'NeedsContent', tabId: '9' }))).toEqual({
      v: 1,
      message: { type: 'com.gbros.tabslite.data.cast.CastTvMessage.NeedsContent', tabId: '9' },
    });
    const state = { ...EMPTY_TV_STATE, tabId: '7', title: 'Song', progress: 0.5, position: 3.25 };
    expect(JSON.parse(encodeTvMessage({ type: 'State', state })).message).toEqual({ type: 'com.gbros.tabslite.data.cast.CastTvMessage.State', ...state });
    expect(decodeTvMessage(encodeTvMessage({ type: 'State', state }))).toEqual({ type: 'State', state });
  });
});
