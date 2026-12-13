import { toPlaylistFile } from '../../model/playlists';
import { getLibrary } from '../../store/library';

/** Downloads every playlist, including Favorites, in the app's file format. */
export function exportLibrary() {
  const file = toPlaylistFile(getLibrary());
  const blob = new Blob([JSON.stringify(file, null, 2)], { type: 'application/json' });
  const url = URL.createObjectURL(blob);
  const link = document.createElement('a');
  link.href = url;
  link.download = `tabslite-playlists-${new Date().toISOString().slice(0, 10)}.json`;
  link.click();
  setTimeout(() => URL.revokeObjectURL(url), 1000);
}
