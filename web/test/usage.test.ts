import { describe, expect, it } from 'vitest';
import { createPlaylist, emptyLibrary, FAVORITES_ID, toggleFavorite, updatePlaylist, appendEntry } from '../src/model/playlists';
import { duePeriods, isRobot, libraryStats, osName, ratingChange, tabSource, utcDay, votesBucket } from '../src/model/usage';

describe('duePeriods', () => {
  it('reports the day and the month the first time', () => {
    expect(duePeriods(null, '2026-12-10')).toEqual(['day', 'month']);
  });

  it('reports nothing again the same day', () => {
    expect(duePeriods('2026-12-10', '2026-12-10')).toEqual([]);
  });

  it('reports only the day later in the month', () => {
    expect(duePeriods('2026-12-10', '2026-12-11')).toEqual(['day']);
  });

  it('reports the month again in a new month, even the same day of the month', () => {
    expect(duePeriods('2026-11-10', '2026-12-10')).toEqual(['day', 'month']);
    expect(duePeriods('2025-12-10', '2026-12-10')).toEqual(['day', 'month']);
  });

  it('uses UTC days', () => {
    expect(utcDay(new Date(Date.UTC(2026, 11, 31, 23, 30)))).toBe('2026-12-31');
  });
});

describe('osName', () => {
  const browser = (platform: string) => `Mozilla/5.0 (${platform}) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/148.0.0.0 Safari/537.36`;

  it('names the operating system', () => {
    expect(osName(browser('Windows NT 10.0; Win64; x64'), 0)).toBe('Windows');
    expect(osName(browser('Macintosh; Intel Mac OS X 10_15_7'), 0)).toBe('macOS');
    expect(osName(browser('X11; Linux x86_64'), 0)).toBe('Linux');
    expect(osName(browser('X11; CrOS x86_64 14541.0.0'), 0)).toBe('ChromeOS');
    expect(osName(browser('Linux; Android 10; K'), 5)).toBe('Android');
    expect(osName(browser('iPhone; CPU iPhone OS 18_7 like Mac OS X'), 5)).toBe('iOS');
    expect(osName('something else', 0)).toBe('Other');
  });

  it('knows an iPad that says it is a Mac by its touch screen', () => {
    expect(osName(browser('Macintosh; Intel Mac OS X 10_15_7'), 5)).toBe('iOS');
  });

  it("doesn't take a TV for a Linux computer", () => {
    expect(osName(browser('SMART-TV; LINUX; Tizen 7.0'), 0)).toBe('TV');
    expect(osName(browser('Web0S; Linux/SmartTV'), 0)).toBe('TV');
  });
});

describe('isRobot', () => {
  it('knows scripted browsers and crawlers', () => {
    expect(isRobot('Mozilla/5.0 (Windows NT 10.0; Win64; x64) Chrome/148.0.0.0 Safari/537.36', true)).toBe(true);
    expect(isRobot('Mozilla/5.0 (X11; Linux x86_64) HeadlessChrome/148.0.0.0 Safari/537.36', false)).toBe(true);
    expect(isRobot('Mozilla/5.0 (compatible; Googlebot/2.1; +http://www.google.com/bot.html)', false)).toBe(true);
    expect(isRobot('Mozilla/5.0 (Windows NT 10.0; Win64; x64) Chrome/148.0.0.0 Safari/537.36', false)).toBe(false);
    expect(isRobot('Mozilla/5.0 (Linux; Android 9; CUBOT X19) Chrome/148.0.0.0 Mobile Safari/537.36', false)).toBe(false);
  });
});

describe('libraryStats', () => {
  it('counts playlists, their tabs and descriptions, and Favorites separately', () => {
    let library = toggleFavorite(emptyLibrary(), 'tab-1', 0);
    let gig;
    [library, gig] = createPlaylist(library, 'Gig', 'Friday at the pub');
    library = updatePlaylist(library, gig.id, (p) => appendEntry(appendEntry(p, 'tab-1', 0), 'tab-2', 0));
    [library] = createPlaylist(library, 'Practice', '  ');

    const tagged = (id: string, ...tabIds: string[]) => ({ id, name: id, color: '#E5484D', dateCreated: 0, entries: tabIds.map((tabId) => ({ tabId, dateAdded: 0 })) });
    const stats = libraryStats(library, [tagged('Easy', 'tab-1', 'tab-3'), tagged('Slow', 'tab-1')]);

    expect(stats.totals).toEqual({ playlists: 2, playlists_with_description: 1, playlist_tabs: 2, favorites: 1, tags: 2, tagged_tabs: 2 });
    expect(stats.playlists).toEqual([
      { kind: 'favorites', tabs: 1, hasDescription: false },
      { kind: 'playlist', tabs: 2, hasDescription: true },
      { kind: 'playlist', tabs: 0, hasDescription: false },
    ]);
  });
});

describe('tabSource', () => {
  it('is the playlist a tab was opened in', () => {
    expect(tabSource('/search', FAVORITES_ID, FAVORITES_ID)).toBe('favorites');
    expect(tabSource(null, 'abc', FAVORITES_ID)).toBe('playlist');
  });

  it('is the page before it otherwise', () => {
    expect(tabSource('/search', null, FAVORITES_ID)).toBe('search');
    expect(tabSource('/song/:id', null, FAVORITES_ID)).toBe('search');
    expect(tabSource('/songs', null, FAVORITES_ID)).toBe('browse');
    expect(tabSource('/tab/:id', null, FAVORITES_ID)).toBe('version');
    expect(tabSource('/responses', null, FAVORITES_ID)).toBe('review_response');
    expect(tabSource(null, null, FAVORITES_ID)).toBe('link');
  });

  it('is created after the create page, where new tabs are made', () => {
    expect(tabSource('/create', null, FAVORITES_ID)).toBe('created');
    expect(tabSource('/create/tab', null, FAVORITES_ID)).toBe('created');
  });
});

describe('ratings', () => {
  it('buckets vote counts like the app', () => {
    expect([0, 3, 42, 500, 5000].map(votesBucket)).toEqual(['0', '1-9', '10-99', '100-999', '1000+']);
  });

  it('says whether a rating is new or changed', () => {
    expect(ratingChange(4, null)).toBe('new');
    expect(ratingChange(4, 4)).toBe('same');
    expect(ratingChange(5, 4)).toBe('changed');
  });
});
