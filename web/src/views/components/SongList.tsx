import type { Song } from '../../data/songs';
import type { Tab } from '../../model/tab';
import type { SongTag } from '../../model/tags';
import { fullTypeOf } from '../../model/versions';
import { songUrl, tabUrl } from '../routes';
import { TextPlaceholder } from './Placeholders';
import { SelectionMark, type SongSelection } from './SongSelection';
import { SongTags } from './TagChips';

/** Songs linking to their version lists. */
export function SongList({ songs }: { songs: Song[] }) {
  return (
    <ul class="song-list browse-songs">
      {songs.map((song) => (
        <li key={song.id}>
          <a href={songUrl(song.id)}>
            <span class="song-name">{song.songName}</span>
            <span class="song-artist">{song.artistName}</span>
          </a>
          {song.versions > 0 && <span class="song-meta">{song.versions === 1 ? '1 version' : `${song.versions} versions`}</span>}
        </li>
      ))}
    </ul>
  );
}

/**
 * A row that opens the tab `tabId`, for a list with the `entry-list` class. Until `tab` is known, it says it's `loading` or
 * only its ID. With `selection`, it can be picked, by the key `songKey`.
 */
export function SavedTabRow({
  tabId,
  tab,
  loading = false,
  songKey = tabId,
  selection,
  tags,
}: {
  tabId: string;
  tab?: Tab;
  loading?: boolean;
  songKey?: string;
  selection?: SongSelection;
  /** The user's tags on it */
  tags?: readonly SongTag[];
}) {
  return (
    <li class={selection?.isSelected(songKey) ? 'selected' : undefined} {...selection?.rowProps(songKey)}>
      {selection?.selecting && <SelectionMark selected={selection.isSelected(songKey)} />}
      <a href={tabUrl(tabId)} {...selection?.linkProps(songKey)}>
        <span class="song-name">{tab?.songName ?? (loading ? <TextPlaceholder width={14} label="Loading…" /> : tabId)}</span>
        {tab && <span class="song-artist">{tab.artistName}</span>}
        {tab && <span class="song-meta">{fullTypeOf(tab)}</span>}
        <SongTags tags={tags} />
      </a>
    </li>
  );
}
