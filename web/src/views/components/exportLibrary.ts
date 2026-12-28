import { toPlaylistFile } from '../../model/playlists';
import { toFileSearches } from '../../model/searchDefinition';
import { toFileTags } from '../../model/tags';
import { isIosApp } from '../../store/install';
import { getLibrary } from '../../store/library';
import { getSavedSearches } from '../../store/savedSearches';
import { getTags } from '../../store/tags';

/** Saves every playlist, including Favorites, the tags and the saved searches in the app's file format: a download, or the share sheet in the installed iOS app. */
export async function exportLibrary(): Promise<void> {
  const savedSearches = toFileSearches(getSavedSearches(), getTags());
  const text = JSON.stringify({ ...toPlaylistFile(getLibrary(), toFileTags(getTags())), ...(savedSearches.length > 0 && { savedSearches }) }, null, 2);
  const name = `tabslite-playlists-${new Date().toISOString().slice(0, 10)}.json`;
  const file = new File([text], name, { type: 'application/json' });
  // downloads are reported to do nothing in installed iOS apps
  if (isIosApp() && navigator.canShare?.({ files: [file] })) {
    try {
      await navigator.share({ files: [file] });
      return;
    } catch (e) {
      if ((e as { name?: string }).name === 'AbortError') return; // they closed the share sheet
    }
  }
  download(file);
}

function download(file: File) {
  const url = URL.createObjectURL(file);
  const link = document.createElement('a');
  link.href = url;
  link.download = file.name;
  link.click();
  setTimeout(() => URL.revokeObjectURL(url), 1000);
}
