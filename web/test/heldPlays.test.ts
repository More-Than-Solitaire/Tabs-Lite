import { afterEach, beforeEach, expect, it, vi } from 'vitest';
import { recordOpened, recordPlayed, songPlays, type PlayedTab } from '../src/model/playHistory';
import { playsToSortBy, sortByLatestPlays } from '../src/store/playHistory';

const play = (history: PlayedTab[], id: string) =>
  recordPlayed(recordOpened(history, { id, songId: id, songName: id, artistName: '', type: '', instrument: '' }, false, Date.now()), id, Date.now());

beforeEach(() => void vi.useFakeTimers({ now: 1e12 }));
afterEach(() => {
  sortByLatestPlays();
  vi.useRealTimers();
});

// the same cases as the app's SortByPlaysTest
it('keeps a song that is played where it is until the list is sorted again', () => {
  const first = songPlays(play([], 'a'));
  expect(playsToSortBy(first)).toBe(first);
  const later = songPlays(play(play([], 'a'), 'b'));
  expect(playsToSortBy(later)).toBe(first);
  expect(sortByLatestPlays(false)).toBe(false);
  expect(playsToSortBy(later)).toBe(first);
  sortByLatestPlays();
  expect(playsToSortBy(later)).toBe(later);
});

it('sorts again on coming back hours later', () => {
  playsToSortBy(songPlays(play([], 'a')));
  vi.advanceTimersByTime(5 * 3_600_000);
  expect(sortByLatestPlays(false)).toBe(true);
});

it('sorts again once the history is cleared', () => {
  playsToSortBy(songPlays(play([], 'a')));
  const cleared = songPlays([]);
  expect(playsToSortBy(cleared)).toBe(cleared);
});
