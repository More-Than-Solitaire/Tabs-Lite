import { useRef } from 'preact/hooks';
import { useAccount } from '../../account/account';
import { importedSongMatch, pickedSongNames, type PickedSong } from '../../model/songPicker';
import type { TabFileSong } from '../../model/tabFile';
import { songUrl } from '../routes';
import { SongPicker } from '../SongPicker';

/** The song an imported file names, for the song picker; `revision` goes up with each import */
export interface ImportedSong {
  song: TabFileSong;
  revision: number;
}

/** A song's name, linking to the song for the accounts that have song pages (Pro). */
function SongLink({ name, songId }: { name: string; songId: string | undefined }) {
  const { isPlus } = useAccount();
  return isPlus && songId ? <a href={songUrl(songId)}>{name}</a> : <>{name}</>;
}

/** Picking the song a new tab is for, in its dialog (the app's `SongPickerSheet`) */
export function SongDialogContent({
  loadFailure,
  picked,
  query,
  onQueryChange,
  newSong,
  imported,
  onPick,
  onCancel,
}: {
  /** Why the song the page was opened for isn't picked, if it was opened for one */
  loadFailure: 'notFound' | 'error' | null;
  picked: PickedSong;
  query: string;
  onQueryChange: (query: string) => void;
  /** Open on the new song's fields, named after `query` */
  newSong: boolean;
  /** The song an imported file names: the picker searches for it, and picks it if it's the one song found */
  imported: ImportedSong | null;
  onPick: (song: PickedSong) => void;
  onCancel: () => void;
}) {
  /** The imported file's song, until the first search for it has found songs */
  const lookingFor = useRef<TabFileSong | null>(imported?.song ?? null);
  const song = pickedSongNames(picked);
  return (
    <div class="song-field">
      {loadFailure === 'notFound' && !song && <p class="status">That song wasn’t found. Pick the song this is a tab of.</p>}
      {loadFailure === 'error' && !song && <p class="status error">Couldn’t load the song. Pick it again, or check your connection.</p>}
      {song && (
        <p class="picked-song">
          <span>
            <strong>
              <SongLink name={song.songName} songId={picked.kind === 'existing' ? picked.songId : undefined} />
            </strong>{' '}
            by {song.artistName}
            {picked.kind === 'new' && <span class="chip">New song</span>}
          </span>
        </p>
      )}
      <SongPicker
        // a new picker for each imported file, so its new song's fields start from the file's
        key={imported?.revision ?? 0}
        picked={picked}
        query={query}
        onQueryChange={onQueryChange}
        startNewSong={newSong}
        newSongName={imported?.song.title}
        newSongArtist={imported?.song.artist ?? ''}
        onFound={(songs) => {
          const fileSong = lookingFor.current;
          lookingFor.current = null;
          const match = fileSong && picked.kind === 'none' ? importedSongMatch(fileSong, songs) : null;
          if (match) onPick({ kind: 'existing', songId: match.id, songName: match.songName, artistName: match.artistName });
        }}
        onPick={onPick}
        onCancel={onCancel}
      />
    </div>
  );
}
