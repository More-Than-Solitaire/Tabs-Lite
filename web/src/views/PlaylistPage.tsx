import { askToConfirm } from './components/ConfirmDialog';
import { NewResponseIcon } from './components/ReviewResponses';
import { useEffect, useMemo, useRef, useState } from 'preact/hooks';
import { fullTypeOf } from '../model/versions';
import { useAccount } from '../account/account';
import { countMetric, reportError } from '../sentry';
import { fetchTabs, type Tab } from '../data/tabs';
import { matchesSong } from '../model/savedSearch';
import { filterSongs, NO_FILTER, type SongFilter } from '../model/songFilter';
import { isPrivate } from '../model/sharing';
import { deletePlaylist, displayOrder, FAVORITES_ID, getPlaylist, insertEntries, insertEntry, moveEntry, removeEntries, removeEntry, updatePlaylist, type PlaylistEntry } from '../model/playlists';
import type { SongTag } from '../model/tags';
import { navigate, useEntryState } from '../router';
import { updateLibrary, useLibrary } from '../store/library';
import { useTags, useTagsByTab } from '../store/tags';
import { usePreferences, type SortBy } from '../store/settings';
import { occurrenceKeys } from '../model/reorder';
import { ActionRow } from './components/ActionRow';
import { FavoritesFilter, MoreSongs } from './components/FavoritesFilter';
import { FeedbackButton, openFeedback } from './components/Feedback';
import { Icon } from './components/Icon';
import { FILTER_FROM, ListFilter } from './components/ListFilter';
import { LibraryBanner, useLocalOnlyGuard } from './components/LocalOnly';
import { Modal } from './components/Modal';
import { PlaylistDialog } from './components/PlaylistDialog';
import { SongTags } from './components/TagChips';
import { TextPlaceholder } from './components/Placeholders';
import { showSnackbar } from './components/Snackbar';
import { useAppLayout, usePhone } from './components/usePhone';
import { useTitle } from './components/useTitle';
import { playlistTabUrl } from './routes';
import { inThisPlace, songCount } from './text';
import { ShareButton } from './components/ShareButton';
import { SelectionMark, useSongSelection, type SongSelection } from './components/SongSelection';
import { useRowSwipe } from './components/useRowSwipe';
import { useDragReorder } from './components/useDragReorder';

/** Favorites (`/favorites`) or one playlist (`/playlist/:id`). */
export function PlaylistPage({ playlistId }: { playlistId: string }) {
  const library = useLibrary();
  const tags = useTags();
  const tagsByTab = useTagsByTab();
  const playlist = getPlaylist(library, playlistId);
  const isFavorites = playlistId === FAVORITES_ID;
  const [tabs, setTabs] = useEntryState<Map<string, Tab> | null>('tabs', null);
  const [error, setError] = useState(false);
  /** Whether tabs that aren't saved on this device are still being downloaded */
  const [loading, setLoading] = useState(true);
  /** The dialog that's open: the phone's menu, the playlist's name and description, or asking before deleting it */
  const [dialog, setDialog] = useState<'menu' | 'edit' | null>(null);
  const closeDialog = () => setDialog(null);
  /** Deletes the playlist once the user confirms it */
  const confirmDelete = async () => {
    closeDialog();
    const sure = await askToConfirm({
      title: `Delete “${playlist?.title || 'Untitled playlist'}”?`,
      text: `This deletes the playlist${isPlus ? ' from all your devices' : ''}. If you've shared it, other people can't open it any more. This can't be undone.`,
      action: 'Delete playlist',
      cancel: 'Keep it',
      danger: true,
    });
    if (!sure) return;
    updateLibrary((lib) => deletePlaylist(lib, playlistId));
    navigate('/playlists', true);
  };
  const phone = usePhone();
  const appLike = useAppLayout() !== null;
  /** What's typed to find a song in the list */
  const [filter, setFilter] = useEntryState('filter', '');
  /** What Favorites is filtered by while its filter is open, null while it's closed */
  const [songFilter, setSongFilter] = useEntryState<SongFilter | null>('songFilter', null);
  /** Whether an app's list shows each row's Remove button, for whoever can't or doesn't know to swipe */
  const [editing, setEditing] = useState(false);
  const [{ favoritesSort: sortBy }, updatePreferences] = usePreferences();
  const localOnly = useLocalOnlyGuard();
  const { isPlus } = useAccount();

  const ids = useMemo(() => playlist?.entries.map((e) => e.tabId) ?? [], [playlist]);
  const idKey = ids.join(',');
  const listRef = useRef<HTMLOListElement>(null);
  const reorder = useDragReorder(listRef, ids.length, (from, to) =>
    updateLibrary((lib) => updatePlaylist(lib, playlistId, (p) => moveEntry(p, from, to))),
  );

  const keys = occurrenceKeys(ids);
  const rows = playlist
    ? displayOrder(playlist, sortBy, tabs).map((index) => {
        const entry = playlist.entries[index];
        return { entry, index, key: keys[index], tab: tabs?.get(entry.tabId) };
      })
    : [];
  const filterable = !isFavorites && rows.length >= FILTER_FROM;
  // what isn't known by name yet can't be found
  const found = useMemo(
    () => (songFilter && playlist ? filterSongs(rows, songFilter, { playlists: library.playlists, tags }, (row) => row.tab) : null),
    [songFilter, library, tags, sortBy, tabs],
  );
  const filtering = found ? !!songFilter?.text.trim() || !!songFilter?.picked.length : filterable && filter.trim() !== '';
  const shown = !filtering ? rows : (found?.items ?? rows.filter(({ tab }) => tab && matchesSong(filter, tab)));
  const { selection, bar } = useSongSelection(
    shown.map(({ entry, key, tab }) => ({ key, tabId: entry.tabId, transpose: entry.transpose, isPrivate: !!tab && isPrivate(tab), removable: true })),
    {
      onRemove: (picked) => {
        const removed = rows.filter((row) => picked.includes(row.key)).map(({ index, entry }) => ({ index, entry }));
        updateLibrary((lib) => updatePlaylist(lib, playlistId, (p) => removeEntries(p, removed.map((r) => r.index))));
        showSnackbar(`Removed ${songCount(removed.length)}`, {
          label: 'Undo',
          run: () => updateLibrary((lib) => updatePlaylist(lib, playlistId, (p) => insertEntries(p, removed))),
        });
      },
    },
  );

  // a swipe would remove one song while others are picked
  const swipes = appLike && ids.length > 0 && !selection.selecting;
  // through a ref, since it's set up before the rows are known
  const removeRow = useRef((_: number) => {});
  useRowSwipe(listRef, swipes, (index) => removeRow.current(index));

  useTitle(isFavorites ? 'Favorites' : playlist?.title || 'Playlist');

  useEffect(() => {
    let cancelled = false;
    const show = (result: Map<string, Tab>) => void (!cancelled && setTabs(result));
    setError(false);
    setLoading(true);
    fetchTabs(ids, show)
      .then(show, (e) => {
        reportError(e, 'playlist.load');
        if (!cancelled) setError(true);
      })
      .finally(() => !cancelled && setLoading(false));
    return () => {
      cancelled = true;
    };
  }, [idKey]);

  if (!playlist) {
    return (
      <section>
        <p class="status">This playlist isn't {inThisPlace()}.</p>
        <a href="/playlists">All playlists</a>
      </section>
    );
  }

  const edit = (change: Parameters<typeof updatePlaylist>[2]) => updateLibrary((lib) => updatePlaylist(lib, playlistId, change));
  const entryUrl = (row: (typeof rows)[number]) => playlistTabUrl(row.entry.tabId, { playlistId, index: row.index });

  /** Takes a tab out at once, and offers to put it back where it was */
  const remove = (row: (typeof rows)[number]) => {
    edit((p) => removeEntry(p, row.index));
    showSnackbar(`Removed ${row.tab ? `“${row.tab.songName}”` : 'the tab'}`, { label: 'Undo', run: () => edit((p) => insertEntry(p, row.index, row.entry)) });
    // the button that had focus is gone, so it goes to the next one
    requestAnimationFrame(() => {
      if (document.activeElement !== document.body) return;
      const buttons = listRef.current?.querySelectorAll<HTMLElement>('.row-actions button');
      buttons?.[Math.min(shown.indexOf(row), buttons.length - 1)]?.focus({ preventScroll: true });
    });
  };

  removeRow.current = (index) => shown[index] && localOnly.guard(() => remove(shown[index]));

  return (
    <section>
      {bar}
      <div class="page-title">
        <h1>{isFavorites ? 'Favorites' : playlist.title || 'Untitled playlist'}</h1>
        <div class="actions">
          {rows.length > 0 && (
            <a class="button primary" href={entryUrl(rows[0])}>
              ▶ Play
            </a>
          )}
          {appLike && rows.length > 0 && (
            <button type="button" onClick={() => setEditing(!editing)}>
              {editing ? 'Done' : 'Edit'}
            </button>
          )}
          {isFavorites && rows.length > 1 && !songFilter && (
            <button
              type="button"
              onClick={() => {
                countMetric('song_filter.opened', { page: 'favorites' });
                setSongFilter(NO_FILTER);
              }}
            >
              Filter
            </button>
          )}
          {isFavorites ? (
            rows.length > 1 && (
              <label class="inline">
                <span class={phone ? 'visually-hidden' : undefined}>Sort </span>
                <select
                  value={sortBy}
                  onChange={(e) => updatePreferences({ favoritesSort: e.currentTarget.value as SortBy })}
                >
                  <option value="dateAdded">Date added</option>
                  <option value="songName">Song name</option>
                  <option value="artistName">Artist</option>
                </select>
              </label>
            )
          ) : phone ? (
            // beside the heading (see the stylesheet)
            <div class="title-actions">
              <ShareButton playlistId={playlistId} title={playlist.title} compact="icon" />
              <button type="button" class="icon-button" aria-label="More" aria-haspopup="dialog" onClick={() => setDialog('menu')}>
                <Icon name="more" />
              </button>
            </div>
          ) : (
            <>
              <ShareButton playlistId={playlistId} title={playlist.title} />
              <button type="button" onClick={() => localOnly.guard(() => setDialog('edit'))}>
                {/* the installed app on a tablet also has an Edit button for the songs */}
                {appLike ? 'Edit details' : 'Edit'}
              </button>
              <button type="button" onClick={() => void confirmDelete()}>
                Delete
              </button>
              <FeedbackButton />
            </>
          )}
        </div>
      </div>
      <LibraryBanner />
      {playlist.description && <p class="description">{playlist.description}</p>}
      {error && <p class="status error">Couldn't load some tab details. Check your connection.</p>}
      {rows.length === 0 && (
        <p class="status">
          {isFavorites ? `No favorites yet. Tap ${phone ? 'the heart' : '☆'} on a tab to add it here.` : 'This playlist is empty. To add a song, open its tab and add it to the playlist there.'}
        </p>
      )}
      {/* only Pro accounts have search, on their home page */}
      {rows.length === 0 && !isFavorites && (isPlus || library.favorites.entries.length > 0) && (
        <div class="actions">
          {isPlus && (
            <a class="button primary" href="/">
              Search for a song
            </a>
          )}
          {library.favorites.entries.length > 0 && (
            <a class="button" href="/favorites">
              Your favorites
            </a>
          )}
        </div>
      )}

      {filterable && <ListFilter label="Find in this playlist" value={filter} onChange={setFilter} />}
      {filterable && filtering && shown.length === 0 && <p class="status">No songs here match “{filter.trim()}”.</p>}
      {songFilter && found && (
        <>
          <FavoritesFilter filter={songFilter} onChange={setSongFilter} onClose={() => setSongFilter(null)} result={found} total={rows.length} playlists={library.playlists} tags={tags} />
          {filtering && shown.length === 0 && <p class="status">No favorites match</p>}
        </>
      )}

      <ol ref={listRef} class={`song-list entry-list${swipes ? ' swipes' : ''}${selection.enabled ? ' selectable' : ''}${reorder.drag ? ' reordering' : ''}`}>
        {shown.map((row) => (
          <EntryRow
            key={row.key}
            songKey={row.key}
            entry={row.entry}
            selection={selection}
            tab={row.tab}
            tags={tagsByTab.get(row.tab?.id ?? row.entry.tabId)}
            loading={loading}
            href={entryUrl(row)}
            removal={!appLike || editing ? 'button' : 'swipe'}
            onRemove={() => localOnly.guard(() => remove(row))}
            dragging={reorder.drag?.from === row.index}
            style={reorder.itemStyle(row.index)}
            // rows that are sorted or filtered aren't in the order the reordering works in
            handle={isFavorites || filtering || rows.length < 2 ? undefined : reorder.handleProps(row.index)}
          />
        ))}
      </ol>
      {songFilter && <MoreSongs filter={songFilter} playlists={library.playlists} tags={tags} favorites={library.favorites} />}
      <p class="visually-hidden" aria-live="polite">
        {reorder.announcement}
      </p>

      {dialog === 'menu' && (
        <Modal title="Playlist" hideTitle onClose={closeDialog}>
          <div class="action-list">
            <ActionRow
              icon="edit"
              onClick={() => {
                closeDialog();
                localOnly.guard(() => setDialog('edit'));
              }}
            >
              Edit name and description
            </ActionRow>
            <ActionRow icon="delete" danger onClick={() => void confirmDelete()}>
              Delete playlist
            </ActionRow>
            <ActionRow
              icon="feedback"
              onClick={() => {
                closeDialog();
                openFeedback();
              }}
            >
              Send feedback
            </ActionRow>
          </div>
        </Modal>
      )}
      {dialog === 'edit' && (
        <PlaylistDialog
          heading="Edit playlist"
          initial={{ title: playlist.title, description: playlist.description }}
          onClose={closeDialog}
          onSave={(title, description) => edit((p) => ({ ...p, title: title.trim(), description: description.trim(), dateModified: Date.now() }))}
        />
      )}
      {localOnly.dialog}
    </section>
  );
}

function EntryRow({
  songKey,
  entry,
  selection,
  tab,
  tags,
  loading,
  href,
  removal,
  onRemove,
  dragging,
  style,
  handle,
}: {
  /** The row's key in `selection` */
  songKey: string;
  entry: PlaylistEntry;
  selection: SongSelection;
  tab?: Tab;
  /** The user's tags on the song */
  tags?: readonly SongTag[];
  loading: boolean;
  href: string;
  /** Whether the row has a Remove button, or only shows one when it's swiped (`useRowSwipe`) */
  removal: 'button' | 'swipe';
  onRemove: () => void;
  dragging: boolean;
  style?: { transform: string };
  /** Props for the drag handle; without them the row can't be moved (Favorites are sorted instead). */
  handle?: ReturnType<ReturnType<typeof useDragReorder>['handleProps']>;
}) {
  const transpose = entry.transpose ? ` · ${entry.transpose > 0 ? '+' : ''}${entry.transpose}` : '';
  const name = tab?.songName ?? (loading ? 'song' : entry.tabId);
  return (
    <li class={dragging ? 'dragging' : selection.isSelected(songKey) ? 'selected' : undefined} style={style} {...selection.rowProps(songKey)}>
      {selection.selecting && <SelectionMark selected={selection.isSelected(songKey)} />}
      {handle && !selection.selecting && (
        <button type="button" class="icon-button drag-handle" aria-label={`Reorder ${name}`} title="Drag to reorder, or use the arrow keys" {...handle}>
          <svg viewBox="160 280 640 400" width="20" height="20" aria-hidden="true">
            <path fill="currentColor" d="M160 600v-80h640v80H160Zm0-160v-80h640v80H160Z" />
          </svg>
        </button>
      )}
      <a href={href} {...selection.linkProps(songKey)}>
        <span class="song-name">{loading && !tab ? <TextPlaceholder width={14} label="Loading…" /> : name}</span>
        {loading && !tab && <TextPlaceholder width={9} />}
        {tab && <span class="song-artist">{tab.artistName}</span>}
        {tab && (
          <span class="song-meta">
            {fullTypeOf(tab)}
            {tab.version > 1 ? ` · ver ${tab.version}` : ''}
            {transpose}
          </span>
        )}
        <SongTags tags={tags} />
      </a>
      <NewResponseIcon tabId={tab?.id ?? entry.tabId} />
      {selection.selecting ? null : removal === 'button' ? (
        <span class="row-actions">
          <button type="button" class="icon-button" aria-label={`Remove ${name}`} onClick={onRemove}>
            ✕
          </button>
        </span>
      ) : (
        // only there to be swiped to: Edit is the way for keyboards and screen readers
        <button type="button" class="swipe-remove" tabIndex={-1} aria-hidden="true">
          Remove
        </button>
      )}
    </li>
  );
}
