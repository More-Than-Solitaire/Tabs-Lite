import { useMemo, useState } from 'preact/hooks';
import { FAVORITES_ID, playOrder, type Playlist } from '../../model/playlists';
import { availableSort, favoritesSorts, type SortBy } from '../../model/sortBy';
import { usePreferences } from '../../store/settings';
import { useSongPlays } from './useSongPlays';
import { useTabsById, type KnownTabs } from './useTabsById';

/** What's known of the favorites when their names couldn't be loaded */
const NO_TABS: KnownTabs = new Map();

/** The order `playlist` is played in (`playOrder`), or null until what Favorites are sorted by is loaded. */
export function usePlaylistOrder(playlist: Playlist | undefined, favoritesSort: SortBy): number[] | null {
  const [{ keepPlayHistory }] = usePreferences();
  const sortBy = playlist?.id === FAVORITES_ID ? availableSort(favoritesSort, favoritesSorts(keepPlayHistory)) : 'playlistOrder';
  const plays = useSongPlays(sortBy)?.sorted ?? null;
  const needsTabs = sortBy !== 'dateAdded' && sortBy !== 'playlistOrder';
  const loaded = useTabsById(playlist && needsTabs ? playlist.entries.map((e) => e.tabId) : [], 'tab.playlist_order', useState<KnownTabs>(null));
  // without the names the playlist can still be played, in some order
  const tabs = loaded.tabs ?? (loaded.failed ? NO_TABS : null);
  return useMemo(() => (playlist && (!needsTabs || tabs) ? playOrder(playlist, sortBy, tabs, plays) : null), [playlist, sortBy, needsTabs, tabs, plays]);
}

/** Where the tab is in the playlist it was opened from. The links are null past either end. */
export interface PlaylistPlace {
  previous: string | null;
  next: string | null;
  name: string;
  /** The playlist's own page */
  url: string;
  /** The song's number in it, from 1 */
  number: number;
  count: number;
}

/** Previous/next links through the playlist the tab was opened from. They replace the page, so Back returns to the playlist. */
export function PlaylistNavigation({ place: { previous, next, name, url, number, count } }: { place: PlaylistPlace }) {
  return (
    <nav class="playlist-nav" aria-label="Playlist">
      {previous ? (
        <a class="button" href={previous} rel="prev" data-replace>
          ‹ Previous
        </a>
      ) : (
        <span />
      )}
      <a href={url}>
        {name} · {number} of {count}
      </a>
      {next ? (
        <a class="button" href={next} rel="next" data-replace>
          Next ›
        </a>
      ) : (
        <span />
      )}
    </nav>
  );
}
