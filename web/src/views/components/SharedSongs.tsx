import type { ComponentChildren } from 'preact';
import { useEffect, useMemo, useRef, useState } from 'preact/hooks';
import { getAccount } from '../../account/account';
import { joinTabsThroughPlaylist, nameInPlaylist } from '../../account/sharing';
import { fetchSavedTabs, fetchTabs, normalizeTabId } from '../../data/tabs';
import { OfflineError } from '../../model/errors';
import type { SharedPlaylist } from '../../model/sharedPlaylist';
import { needsDetails, NO_DETAILS, SongDetailsLoader, tabOfEntry, type SongDetails, type SongSource } from '../../model/sharedSongs';
import { tabsToJoin } from '../../model/sharing';
import { filterSongs, isTabDetail, type FilteredSongs, type FilterGroup, type SongFilter } from '../../model/songFilter';
import { availableSort, playlistSorts, sortedIndexes, type SortBy } from '../../model/sortBy';
import { useEntryState } from '../../router';
import { reportError } from '../../sentry';
import { useLibrary } from '../../store/library';
import { sortByLatestPlays } from '../../store/playHistory';
import { usePreferences } from '../../store/settings';
import { useTags } from '../../store/tags';
import { sharedTabUrl } from '../routes';
import { playsLabel } from '../text';
import { LoadProblem } from './LoadProblem';
import { FilterButton, SongListFilter } from './SongListFilter';
import { SortSelect } from './SortSelect';
import { useFreshPlays, useSongPlays } from './useSongPlays';

/** Tabs of member playlists that turned an account down (`uid/playlist/tab`), so reopening one doesn't try again. */
const triedJoining = new Set<string>();

/** Downloads the tabs of a playlist shared with a link. One the server doesn't return isn't known to be locked: it may be deleted. */
async function downloadTabs(ids: string[]) {
  const tabs = await fetchTabs(ids);
  if (!navigator.onLine && ids.some((id) => !tabs.has(id))) throw new OfflineError();
  return { tabs };
}

/** Downloads the tabs of a playlist shared with this account, joining the owner's private tabs in it through the playlist the first time. */
async function downloadJoinedTabs(playlistId: string, ids: string[]) {
  const triedKey = (id: string) => `${getAccount().user?.uid}/${playlistId}/${id}`;
  const tabs = await fetchTabs(ids);
  const tried = new Set(ids.filter((id) => triedJoining.has(triedKey(id))));
  const toJoin = tabsToJoin(ids, new Set(tabs.keys()), tried);
  if (toJoin.length) {
    // these may only be missing because they aren't saved on this device
    if (!navigator.onLine) throw new OfflineError();
    const name = await nameInPlaylist(playlistId).catch(() => '');
    const joined = await joinTabsThroughPlaylist(playlistId, toJoin, name);
    // only once the server has answered for all of them, so a dropped connection doesn't lock them
    toJoin.forEach((id) => triedJoining.add(triedKey(id)));
    joined.forEach((tab, id) => tabs.set(id, tab));
  }
  return { tabs, locked: new Set(ids.filter((id) => !tabs.has(id))) };
}

/** Where the songs of `playlist` come from. A failure is reported. */
function sourceOf(playlist: SharedPlaylist, member: boolean): SongSource {
  return {
    saved: fetchSavedTabs,
    download: async (ids) => {
      try {
        return await (member ? downloadJoinedTabs(playlist.id, ids) : downloadTabs(ids));
      } catch (e) {
        reportError(e, member ? 'playlist.join_tabs' : 'playlist.details');
        throw e;
      }
    },
  };
}

/**
 * The songs of a playlist someone shared, sorted and filtered, under `children` and the buttons for that. For a `member` their tabs are
 * downloaded at once, to join the private ones, and ones this account still can't read are shown locked.
 */
export function SharedSongs({ playlist, member, children }: { playlist: SharedPlaylist; member: boolean; children?: ComponentChildren }) {
  const { playlists } = useLibrary();
  const tags = useTags();
  const [{ keepPlayHistory }] = usePreferences();
  const [chosenSort, setSort] = useEntryState<SortBy>('sort', 'playlistOrder');
  /** What the list is filtered by while its filter is open, null while it's closed */
  const [filter, setFilter] = useEntryState<SongFilter | null>('songFilter', null);
  const sorts = playlistSorts(keepPlayHistory);
  const sortBy = availableSort(chosenSort, sorts);
  useFreshPlays();
  const plays = useSongPlays(sortBy);

  const [details, setDetails] = useState<SongDetails>(NO_DETAILS);
  const loader = useRef<SongDetailsLoader | null>(null);
  useEffect(() => {
    const ids = [...new Set(playlist.entries.map((e) => normalizeTabId(e.tabId)))];
    const made = new SongDetailsLoader(ids, sourceOf(playlist, member), setDetails);
    loader.current = made;
    if (member) void made.download();
    return () => made.stop();
  }, [playlist, member]);

  const songs = useMemo(
    () => playlist.entries.map((entry, index) => ({ entry, index, tab: tabOfEntry(entry, normalizeTabId(entry.tabId), details.tabs) })),
    [playlist, details.tabs],
  );
  const needed = (by: SortBy, f: SongFilter | null) => needsDetails(songs.map((song) => song.tab), by, f, details.locked);
  const isNeeded = needed(sortBy, filter);
  useEffect(() => {
    // after a failure only when asked, so typing doesn't try on each letter
    if (isNeeded && details.status === 'notDownloaded') void loader.current?.download();
  }, [isNeeded, details.status]);

  const sort = (chosen: SortBy) => {
    sortByLatestPlays();
    setSort(chosen);
    if (needed(chosen, filter)) void loader.current?.download();
  };
  const closeFilter = () => {
    setFilter(null);
    // nothing needs what couldn't be downloaded any more
    if (!member && !needed(sortBy, null)) loader.current?.forgetFailure();
  };

  const rows = useMemo(
    () => sortedIndexes(songs.map(({ entry, tab }) => ({ ...entry, tab })), sortBy, (e) => e.tab, plays?.sorted).map((index) => songs[index]),
    [songs, sortBy, plays?.sorted],
  );
  const found = useMemo(() => (filter ? filterSongs(rows, filter, { playlists, tags }, (song) => song.tab) : null), [rows, filter, playlists, tags]);
  const downloading = details.status === 'downloading';
  const shown = found?.items ?? rows;

  return (
    <>
      <div class="actions">
        {children}
        {rows.length > 1 && !filter && <FilterButton page="shared_playlist" open={setFilter} />}
        {rows.length > 1 && <SortSelect value={sortBy} options={sorts} onChange={sort} />}
      </div>
      {filter && found && (
        <SongListFilter
          page="shared_playlist"
          filter={filter}
          onChange={setFilter}
          onClose={closeFilter}
          // with only some tabs downloaded, the others would leave out songs that match
          result={details.status === 'downloaded' ? found : withoutTabDetails(found)}
          total={rows.length}
          playlists={playlists}
          tags={tags}
          onMoreFilters={details.status === 'downloaded' ? undefined : () => void loader.current?.download()}
        />
      )}
      {downloading && (!member || filter || isNeeded) && (
        <p class="status" role="status">
          Loading songs…
        </p>
      )}
      {details.status === 'failed' && (
        <LoadProblem onRetry={() => void loader.current?.download()}>
          {member ? "Couldn't open every tab in this playlist. Check your connection and try again." : "Couldn't download these songs to sort and filter them. Check your connection and try again."}
        </LoadProblem>
      )}
      {filter && shown.length === 0 && !downloading && <p class="status">No songs match</p>}
      <ol class="song-list">
        {shown.map(({ entry, index, tab }) => {
          const locked = details.locked.has(tab.id);
          const played = playsLabel(sortBy, plays?.latest.of(tab.id, tab.songId), entry.dateAdded);
          const name = (
            <>
              <span class="song-name">{tab.songName || (locked ? 'Private tab' : entry.tabId)}</span>
              <span class="song-artist">{tab.artistName}</span>
            </>
          );
          return (
            <li key={`${entry.tabId}-${index}`}>
              {locked ? (
                <span class="locked-entry" title="This tab is private, and hasn't been shared with you">
                  {name}
                  <span class="song-meta">🔒 Not shared with you</span>
                </span>
              ) : (
                <a href={sharedTabUrl(entry.tabId, entry.transpose)}>
                  {name}
                  {played && <span class="song-plays">{played}</span>}
                </a>
              )}
              <Transpose transpose={entry.transpose} />
            </li>
          );
        })}
      </ol>
    </>
  );
}

/** `found` with only the groups to pick from that don't need the songs' tabs */
function withoutTabDetails<T>(found: FilteredSongs<T>): FilteredSongs<T> {
  const options = Object.fromEntries(Object.entries(found.options).filter(([group]) => !isTabDetail(group as FilterGroup)));
  return { ...found, options };
}

function Transpose({ transpose }: { transpose: number }) {
  return transpose !== 0 ? <span class="song-meta">{transpose > 0 ? `+${transpose}` : transpose} semitones</span> : null;
}
