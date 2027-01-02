import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { forgetSong, isForgottenIn, KEPT_FOR_MS, MAX_TABS, parsePlayHistory, playTimer, recordOpened, recordPlayed, SAME_VISIT_MS, songPlays } from '../src/model/playHistory';

/** A version of the song `songId`, which is also its name */
const tab = (id: string, songId = `song-${id}`) => ({ id, songId, songName: songId, artistName: 'Oasis', type: 'Chords', instrument: '' });

describe('the play history', () => {
  it('has each tab once, the last opened first, and remembers that it was played', () => {
    let history = recordOpened([], tab('a'), false, 1);
    history = recordPlayed(history, 'a', 2);
    history = recordOpened(history, tab('b'), false, 3);
    history = recordOpened(history, tab('a'), false, 4);
    expect(history.map((p) => [p.tabId, p.openedAt, p.playedAt])).toEqual([
      ['a', 4, 2],
      ['b', 3, null],
    ]);
  });

  it('goes back a year', () => {
    const history = recordOpened(recordOpened([], tab('old'), false, 0), tab('kept'), false, 1);
    expect(recordOpened(history, tab('new'), false, KEPT_FOR_MS + 1).map((p) => p.tabId)).toEqual(['new', 'kept']);
  });

  it('stays small enough to store', () => {
    let history = recordOpened([], tab('first'), false, 0);
    for (let i = 0; i < MAX_TABS; i++) history = recordOpened(history, tab(String(i)), false, i);
    expect(history).toHaveLength(MAX_TABS);
    expect(history.some((p) => p.tabId === 'first')).toBe(false);
  });

  it("doesn't keep the name of a private tab, which mustn't outlive its copy", () => {
    expect(recordOpened([], tab('a'), true, 1)[0].song).toBeNull();
  });

  it("isn't added to by a tab that was cleared while it's open", () => {
    expect(recordPlayed([], 'a', 1)).toEqual([]);
  });

  it('forgets every version of a song, but no others whose song is unknown', () => {
    const history = [tab('a', 's'), tab('b', 's'), tab('c', '0'), tab('d', '0')].reduce((h, t) => recordOpened(h, t, false, 1), [] as ReturnType<typeof recordOpened>);
    expect(forgetSong(history, 'a', 's').map((p) => p.tabId)).toEqual(['d', 'c']);
    expect(forgetSong(history, 'c', '0').map((p) => p.tabId)).toEqual(['d', 'b', 'a']);
  });

  it('reads what was stored, and leaves out what it can\'t read', () => {
    const history = recordPlayed(recordOpened([], tab('a'), false, 1), 'a', 2);
    expect(parsePlayHistory(JSON.parse(JSON.stringify(history)))).toEqual(history);
    expect(parsePlayHistory([{ tabId: 'a' }, null, 3])).toEqual([]);
    expect(parsePlayHistory(undefined)).toEqual([]);
  });
});

describe('when and how often songs were played', () => {
  /** `history` with `id` opened at `at` and played a minute later */
  const play = (history: ReturnType<typeof recordOpened>, id: string, at: number, songId?: string) => recordPlayed(recordOpened(history, tab(id, songId), false, at), id, at + 60_000);

  it('counts each time, but going back to a song within half an hour is the same time', () => {
    let history = play([], 'a', 0);
    history = play(history, 'a', SAME_VISIT_MS);
    expect(songPlays(history, 0).of('a')).toEqual({ lastAt: SAME_VISIT_MS + 60_000, count: 1 });
    history = play(history, 'a', 10 * SAME_VISIT_MS);
    expect(songPlays(history, 0).of('a')).toEqual({ lastAt: 10 * SAME_VISIT_MS + 60_000, count: 2 });
  });

  it('adds up every version of a song, unless the song is unknown', () => {
    const history = [play([], 'a', 0, 's'), play([], 'b', 5, 's'), play([], 'c', 0, '0'), play([], 'd', 9, '0')].flat();
    const plays = songPlays(history, 0);
    expect(plays.of('unplayed', 's')).toEqual({ lastAt: 60_005, count: 2 });
    expect(plays.of('c', '0')?.count).toBe(1);
    expect(plays.of('unplayed', '0')).toBeNull();
  });

  it('goes back a year, and leaves out tabs that were only opened', () => {
    const history = recordOpened(play(play([], 'a', 0), 'a', KEPT_FOR_MS), tab('b'), false, KEPT_FOR_MS);
    const plays = songPlays(history, KEPT_FOR_MS + 120_000);
    expect(plays.of('a')?.count).toBe(1);
    expect(plays.of('b')).toBeNull();
  });

  it('has one play of a song played before they were counted', () => {
    const history = parsePlayHistory([{ tabId: 'a', song: null, openedAt: 5, playedAt: 7 }]);
    expect(songPlays(history, 0).of('a')).toEqual({ lastAt: 7, count: 1 });
  });

  it('knows when a song was forgotten', () => {
    const before = play(play([], 'a', 0), 'b', 1);
    expect(isForgottenIn(songPlays(before, 0), songPlays(play(before, 'c', 2), 0))).toBe(false);
    expect(isForgottenIn(songPlays(before, 0), songPlays(forgetSong(before, 'a', undefined), 0))).toBe(true);
  });
});

describe('when a tab counts as played', () => {
  const played = vi.fn();
  beforeEach(() => {
    vi.useFakeTimers();
    played.mockClear();
  });
  afterEach(() => void vi.useRealTimers());

  it('is after a minute on screen, not before', () => {
    playTimer(played).shown(true);
    vi.advanceTimersByTime(59_000);
    expect(played).not.toHaveBeenCalled();
    vi.advanceTimersByTime(1_000);
    expect(played).toHaveBeenCalledTimes(1);
  });

  it("doesn't count time in the background", () => {
    const timer = playTimer(played);
    timer.shown(true);
    vi.advanceTimersByTime(40_000);
    timer.shown(false);
    vi.advanceTimersByTime(600_000);
    timer.shown(true);
    vi.advanceTimersByTime(19_000);
    expect(played).not.toHaveBeenCalled();
    vi.advanceTimersByTime(1_000);
    expect(played).toHaveBeenCalledTimes(1);
  });

  it('is at once when autoscroll starts, and only once', () => {
    const timer = playTimer(played);
    timer.shown(true);
    timer.playing();
    timer.playing();
    vi.advanceTimersByTime(120_000);
    expect(played).toHaveBeenCalledTimes(1);
  });

  it('is never after the page was left', () => {
    const timer = playTimer(played);
    timer.shown(true);
    timer.stop();
    vi.advanceTimersByTime(120_000);
    expect(played).not.toHaveBeenCalled();
  });
});
