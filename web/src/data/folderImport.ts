import { getAccount } from '../account/account';
import { isExpected } from '../model/errors';
import { folderImporter } from '../model/folderImport';
import { appendEntry, createPlaylist, updatePlaylist } from '../model/playlists';
import { SEARCH_KINDS } from '../model/songSearch';
import { countMetric, reportError, type Outcome } from '../sentry';
import { getLibrary, updateLibrary } from '../store/library';
import { createArtist, createSong, createTab, fetchArtistId, newTabId } from './create';
import { fetchSearchPage } from './search';
import { fetchSongsNamed } from './songs';

/** The most imported tabs a metric counts, as in the app */
const MAX_REPORTED_COUNT = 50;

/** The import of a folder of tab files into this account and browser */
export const folderImport = folderImporter({
  uid: () => getAccount().user?.uid ?? null,
  findSongs: async (query) => (await fetchSearchPage(query, 1, SEARCH_KINDS)).songs.map((s) => ({ songId: s.id, songName: s.songName, artistName: s.artistName })),
  findSongsNamed: fetchSongsNamed,
  findArtistId: fetchArtistId,
  createArtist,
  // no genre, since the file doesn't say, which the server allows
  createSong: (name, artistId, artistName) => createSong(name, artistId, artistName, ''),
  createTab: async (songId, fields, form) => (await createTab(newTabId(), songId, fields, true, form)).id,
  playlistTitles: () => getLibrary().playlists.map((p) => p.title),
  createPlaylist: (title) => {
    const [library, playlist] = createPlaylist(getLibrary(), title);
    updateLibrary(() => library);
    return playlist.id;
  },
  addToPlaylist: (playlistId, tabId) => void updateLibrary((lib) => updatePlaylist(lib, playlistId, (p) => appendEntry(p, tabId, 0))),
  isOffline: (error) => isExpected(error, navigator.onLine),
  report: (error) => reportError(error, 'folder.import_file'),
  onFinished: ({ isCancelled, isOffline, importedCount }) => {
    const outcome: Outcome = isCancelled ? 'cancelled' : isOffline ? 'offline' : importedCount ? 'success' : 'error';
    countMetric('folder.import', { outcome, tab_count: Math.min(importedCount, MAX_REPORTED_COUNT) });
  },
});
