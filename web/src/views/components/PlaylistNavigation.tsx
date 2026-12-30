import { useMemo, useState } from 'preact/hooks';
import { displayOrder, FAVORITES_ID, type Playlist } from '../../model/playlists';
import type { SortBy } from '../../store/settings';
import { useTabsById, type KnownTabs } from './useTabsById';

/** What's known of the favorites when their names couldn't be loaded */
const NO_TABS: KnownTabs = new Map();

/** The order `playlist` is played in (`displayOrder`), or null until the names Favorites are sorted by are loaded. */
export function usePlaylistOrder(playlist: Playlist | undefined, sortBy: SortBy): number[] | null {
  const byName = playlist?.id === FAVORITES_ID && sortBy !== 'dateAdded';
  const loaded = useTabsById(byName ? playlist.entries.map((e) => e.tabId) : [], 'tab.playlist_order', useState<KnownTabs>(null));
  // without the names the playlist can still be played, in some order
  const tabs = loaded.tabs ?? (loaded.failed ? NO_TABS : null);
  return useMemo(() => (playlist && (!byName || tabs) ? displayOrder(playlist, sortBy, tabs) : null), [playlist, sortBy, byName, tabs]);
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
