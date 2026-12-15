import { describe, expect, it } from 'vitest';
import { createPlaylist, emptyLibrary, FAVORITES_ID, toggleFavorite, updatePlaylist, appendEntry } from '../src/model/playlists';
import { duePeriods, libraryStats, ratingChange, tabSource, utcDay, votesBucket } from '../src/model/usage';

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

describe('libraryStats', () => {
  it('counts playlists, their tabs and descriptions, and Favorites separately', () => {
    let library = toggleFavorite(emptyLibrary(), 'tab-1', 0);
    let gig;
    [library, gig] = createPlaylist(library, 'Gig', 'Friday at the pub');
    library = updatePlaylist(library, gig.id, (p) => appendEntry(appendEntry(p, 'tab-1', 0), 'tab-2', 0));
    [library] = createPlaylist(library, 'Practice', '  ');

    const stats = libraryStats(library);

    expect(stats.totals).toEqual({ playlists: 2, playlists_with_description: 1, playlist_tabs: 2, favorites: 1 });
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
