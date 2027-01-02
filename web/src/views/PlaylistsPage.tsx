import { useRef, useState } from 'preact/hooks';
import { ActionRow } from './components/ActionRow';
import { ShareButton } from './components/ShareButton';
import { whenPlusKnown } from '../account/account';
import { createPlaylist, filterPlaylists, hasSongs, importPlaylistFile, parsePlaylistFile, sortPlaylists, type Playlist, type PlaylistFile } from '../model/playlists';
import { describeSearch, importSearches, searchName, type SavedSearch } from '../model/searchDefinition';
import { navigate, useEntryState } from '../router';
import { getLibrary, updateLibrary, useLibrary } from '../store/library';
import { getSavedSearches, updateSavedSearches, useSavedSearches } from '../store/savedSearches';
import { getTags, updateTags, useTags } from '../store/tags';
import { importTags } from '../model/tags';
import { usePreferences, type PlaylistsSortBy } from '../store/settings';
import { restoreSettingsFrom } from '../store/settingsBackup';
import { ExportBackupDialog, ImportBackupDialog } from './components/BackupDialogs';
import { FILTER_FROM, ListFilter } from './components/ListFilter';
import { FOLDER_IMPORT_DETAIL, FOLDER_IMPORT_LABEL, importFolder } from './components/FolderImport';
import { LibraryBanner, useLocalOnlyGuard } from './components/LocalOnly';
import { OpenLink } from './components/OpenLink';
import { PlaylistDialog } from './components/PlaylistDialog';
import { usePhone } from './components/usePhone';
import { useTitle } from './components/useTitle';
import { Icon } from './components/Icon';
import { playlistUrl, savedSearchUrl } from './routes';
import { songCount } from './text';

/** `count` things, such as "1 tag" */
const counted = (count: number, one: string, many = `${one}s`) => `${count} ${count === 1 ? one : many}`;

export function PlaylistsPage() {
  const library = useLibrary();
  const [creating, setCreating] = useState(false);
  const [message, setMessage] = useState<{ text: string; error?: boolean } | null>(null);
  const [exporting, setExporting] = useState(false);
  /** The backup waiting for the user to say whether to restore its settings */
  const [pendingImport, setPendingImport] = useState<PlaylistFile | null>(null);
  const fileInput = useRef<HTMLInputElement>(null);
  const localOnly = useLocalOnlyGuard();

  const phone = usePhone();
  const [{ playlistsSort }, updatePreferences] = usePreferences();
  /** What's typed to find a playlist */
  const [filter, setFilter] = useEntryState('filter', '');
  const searches = useSavedSearches();
  const tags = useTags();
  const items: ListItem[] = [
    ...library.playlists,
    ...searches.map((search) => ({ ...search, title: searchName(search), description: describeSearch(search, tags), search })),
  ];
  const filterable = items.length >= FILTER_FROM;
  const shown = sortPlaylists(filterable ? filterPlaylists(items, filter) : items, playlistsSort);

  useTitle('Playlists');

  const importFile = async (file: File) => {
    try {
      const parsed = parsePlaylistFile(await file.text());
      if (parsed.settings) setPendingImport(parsed);
      else await importParsed(parsed, false);
    } catch (e) {
      setMessage({ text: e instanceof Error ? e.message : String(e), error: true });
    }
  };

  /** Imports a backup, with its settings if `restoreSettings`, and says what was imported */
  const importParsed = async (parsed: PlaylistFile, restoreSettings: boolean) => {
    try {
      if (!restoreSettings && !hasSongs(parsed)) throw new Error('No playlists or favorites were found in this backup.');
      // which settings can be restored depends on Pro and the account
      const restoreWith = async (settings: Record<string, unknown>) => {
        const { isPlus, user } = await whenPlusKnown();
        return restoreSettingsFrom(settings, { isPlus, isSignedIn: user !== null });
      };
      const settingsNeedPro = restoreSettings && !!parsed.settings && (await restoreWith(parsed.settings));
      const settingsText = !restoreSettings ? '' : settingsNeedPro ? 'Settings restored, except the ones that need Tabs Lite Pro.' : 'Settings restored.';
      if (!hasSongs(parsed)) return setMessage({ text: settingsText });
      const before = getLibrary();
      const after = updateLibrary((lib) => importPlaylistFile(lib, parsed));
      updateTags((tags) => importTags(tags, parsed.tags));
      const tags = parsed.tags.length;
      const playlists = after.playlists.length - before.playlists.length;
      const favorites = after.favorites.entries.length - before.favorites.entries.length;
      const searchCount = getSavedSearches().length;
      // after the tags, which it finds by name
      const newSearches = updateSavedSearches((saved) => importSearches(saved, parsed.savedSearches, getTags())).length - searchCount;
      const parts = [counted(playlists, 'playlist'), counted(favorites, 'new favorite'), ...(tags ? [counted(tags, 'tag')] : []), ...(newSearches ? [counted(newSearches, 'saved search', 'saved searches')] : [])];
      setMessage({ text: `Imported ${parts.slice(0, -1).join(', ')} and ${parts[parts.length - 1]}. ${settingsText}`.trim() });
    } catch (e) {
      setMessage({ text: e instanceof Error ? e.message : String(e), error: true });
    }
  };

  const newPlaylist = () => localOnly.guard(() => setCreating(true));
  const importExport = (
    <>
      <button type="button" onClick={() => localOnly.guard(() => fileInput.current?.click())}>
        Import
      </button>
      <button type="button" onClick={() => setExporting(true)}>
        Export
      </button>
      <input
        ref={fileInput}
        type="file"
        accept="application/json,.json"
        hidden
        onChange={(e) => {
          const file = e.currentTarget.files?.[0];
          if (file) importFile(file);
          e.currentTarget.value = '';
        }}
      />
    </>
  );
  const importHint = (
    <p class="hint">Export and import use the same file as the Android app's Import/Export, so you can move favorites, playlists, tags, saved searches and settings between your phone and the web.</p>
  );

  return (
    <section>
      <div class="page-title">
        <h1>Playlists</h1>
        {(!phone || items.length > 1) && (
          <div class="actions">
            {!phone && (
              <>
                <button type="button" class="primary" onClick={newPlaylist}>
                  New playlist
                </button>
                <button type="button" onClick={importFolder}>
                  {FOLDER_IMPORT_LABEL}
                </button>
                {importExport}
              </>
            )}
            {items.length > 1 && (
              <label class="inline">
                Sort{' '}
                <select value={playlistsSort} onChange={(e) => updatePreferences({ playlistsSort: e.currentTarget.value as PlaylistsSortBy })}>
                  <option value="name">Name</option>
                  <option value="dateCreated">Date added</option>
                  <option value="dateModified">Last changed</option>
                </select>
              </label>
            )}
          </div>
        )}
      </div>
      <LibraryBanner />
      {!phone && importHint}
      {message && <p class={message.error ? 'status error' : 'status'}>{message.text}</p>}
      {phone && (
        <div class="action-list">
          <ActionRow icon="add" onClick={newPlaylist}>
            <strong>New playlist</strong>
          </ActionRow>
          <ActionRow icon="playlistAdd" detail={FOLDER_IMPORT_DETAIL} onClick={importFolder}>
            <strong>{FOLDER_IMPORT_LABEL}</strong>
          </ActionRow>
        </div>
      )}
      <OpenLink />

      {filterable && <ListFilter label="Find a playlist" value={filter} onChange={setFilter} />}
      {filterable && shown.length === 0 && <p class="status">No playlists match “{filter.trim()}”.</p>}
      <ul class="song-list playlists">
        {shown.map((p) => ('search' in p ? <SavedSearchRow key={p.id} item={p} phone={phone !== null} /> : <PlaylistRow key={p.id} playlist={p} phone={phone !== null} />))}
      </ul>
      {library.playlists.length === 0 && !filter.trim() && <p class="status">No playlists yet. Create one, or add a tab to a playlist from the tab page.</p>}

      {phone && (
        <div class="import-export">
          <div class="actions">{importExport}</div>
          {importHint}
        </div>
      )}

      {creating && (
        <PlaylistDialog
          heading="New playlist"
          onClose={() => setCreating(false)}
          onSave={(title, description) => {
            const [withPlaylist, playlist] = createPlaylist(getLibrary(), title, description);
            updateLibrary(() => withPlaylist);
            navigate(playlistUrl(playlist.id));
          }}
        />
      )}
      {exporting && <ExportBackupDialog onClose={() => setExporting(false)} />}
      {pendingImport && (
        <ImportBackupDialog
          onImport={(restoreSettings) => void importParsed(pendingImport, restoreSettings)}
          onClose={() => setPendingImport(null)}
        />
      )}
      {localOnly.dialog}
    </section>
  );
}

/** A saved search as the list sorts and finds it, or a playlist */
type ListItem = Playlist | SearchItem;
type SearchItem = Pick<Playlist, 'id' | 'title' | 'description' | 'dateCreated' | 'dateModified'> & { search: SavedSearch };

function SavedSearchRow({ item, phone }: { item: SearchItem; phone: boolean }) {
  return (
    <li>
      <a href={savedSearchUrl(item.id)}>
        <span class="song-name">{item.title}</span>
        <span class={phone ? 'song-meta' : 'song-artist'}>{item.description}</span>
      </a>
      <span class="saved-search-mark" role="img" aria-label="Saved search" title="Saved search">
        <Icon name="search" />
      </span>
    </li>
  );
}

function PlaylistRow({ playlist, phone }: { playlist: Playlist; phone: boolean }) {
  const count = playlist.entries.length;
  const size = songCount(count);
  return (
    <li>
      <a href={playlistUrl(playlist.id)}>
        <span class="song-name">{playlist.title || 'Untitled playlist'}</span>
        {phone ? (
          <span class="song-meta">{[size, playlist.description].filter(Boolean).join(' · ')}</span>
        ) : (
          playlist.description && <span class="song-artist">{playlist.description}</span>
        )}
      </a>
      {!phone && <span class="song-meta">{size}</span>}
      <ShareButton playlistId={playlist.id} title={playlist.title} compact={phone ? 'icon' : true} />
    </li>
  );
}
