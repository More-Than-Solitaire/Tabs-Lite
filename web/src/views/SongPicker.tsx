import { useEffect, useRef, useState } from 'preact/hooks';
import { reportError } from '../sentry';
import { fetchArtistId } from '../data/create';
import { searchSongs, type Song } from '../data/songs';
import { SONG_GENRES } from '../model/newTab';
import {
  addNewSongLabel,
  ARTIST_LOOKUP_DELAY_MS,
  canPickNewSong,
  isPicked,
  isSearchable,
  newSongPick,
  SONG_SEARCH_DELAY_MS,
  type ArtistMatch,
  type PickedSong,
} from '../model/songPicker';

type SearchState = { kind: 'idle' } | { kind: 'loading' } | { kind: 'loaded'; songs: Song[] } | { kind: 'error' };

/**
 * Picking the song a new tab is for (the app's song picker sheet): songs found as the user types,
 * and a new song they can describe instead, which is only added once the tab is submitted.
 */
export function SongPicker({
  picked,
  query,
  onQueryChange,
  startNewSong = false,
  newSongName,
  newSongArtist = '',
  onFound,
  onPick,
  onCancel,
}: {
  picked: PickedSong;
  /** What's searched for; kept by the editor, so it's still there when the picker opens again */
  query: string;
  onQueryChange: (query: string) => void;
  /** Open with the new song's fields showing, its name taken from `query` */
  startNewSong?: boolean;
  /** What the new song's fields start with (an imported file's title and artist), instead of `query` and nothing */
  newSongName?: string;
  newSongArtist?: string;
  /** The songs a search found */
  onFound?: (songs: Song[]) => void;
  onPick: (song: PickedSong) => void;
  /** Close without changing the song; only offered once one is picked */
  onCancel?: () => void;
}) {
  const [search, setSearch] = useState<SearchState>({ kind: 'idle' });
  const pickedNew = picked.kind === 'new' ? picked.song : null;
  const [adding, setAdding] = useState(startNewSong || !!pickedNew);
  const [songName, setSongName] = useState(pickedNew?.songName ?? newSongName ?? query.trim());
  const [artistName, setArtistName] = useState(pickedNew?.artistName ?? newSongArtist);
  const [genre, setGenre] = useState(pickedNew?.genre ?? '');
  const [artist, setArtist] = useState<{ match: ArtistMatch; id: string | null }>({ match: 'unknown', id: null });
  /** The first search and lookup run at once: they're for what the picker opened with, not typing */
  const searchedBefore = useRef(false);
  const lookedUpBefore = useRef(false);

  useEffect(() => {
    const wait = searchedBefore.current;
    searchedBefore.current = true;
    if (!isSearchable(query)) {
      setSearch({ kind: 'idle' });
      return;
    }
    setSearch({ kind: 'loading' });
    let cancelled = false;
    const timer = setTimeout(
      () =>
        searchSongs(query.trim()).then(
          (songs) => {
            if (cancelled) return;
            setSearch({ kind: 'loaded', songs });
            onFound?.(songs);
          },
          (e) => {
            reportError(e, 'create_tab.song_search');
            if (!cancelled) setSearch({ kind: 'error' });
          },
        ),
      wait ? SONG_SEARCH_DELAY_MS : 0,
    );
    return () => {
      cancelled = true;
      clearTimeout(timer);
    };
  }, [query]);

  const artistQuery = artistName.trim();
  useEffect(() => {
    const wait = lookedUpBefore.current;
    lookedUpBefore.current = true;
    if (!artistQuery) {
      setArtist({ match: 'unknown', id: null });
      return;
    }
    setArtist({ match: 'checking', id: null });
    let cancelled = false;
    const timer = setTimeout(
      () =>
        fetchArtistId(artistQuery).then(
          (id) => !cancelled && setArtist(id ? { match: 'existing', id } : { match: 'new', id: null }),
          // it's looked up again when the tab is submitted
          () => !cancelled && setArtist({ match: 'unknown', id: null }),
        ),
      wait ? ARTIST_LOOKUP_DELAY_MS : 0,
    );
    return () => {
      cancelled = true;
      clearTimeout(timer);
    };
  }, [artistQuery]);

  const startAdding = () => {
    setAdding(true);
    // start the new song from what was searched for
    if (!songName.trim()) setSongName(query.trim());
  };

  return (
    <div class="song-picker stack">
      <p class="hint">Search for the song this is a tab of, or add it if it isn’t on Tabs Lite yet.</p>
      <input
        type="search"
        class="song-search"
        value={query}
        placeholder="Search songs"
        aria-label="Search songs"
        autoComplete="off"
        autoCorrect="off"
        autoFocus={!startNewSong}
        onInput={(e) => onQueryChange(e.currentTarget.value)}
      />
      {search.kind === 'loading' && <p class="status">Searching…</p>}
      {search.kind === 'error' && <p class="status error">Search failed. Check your connection and try again.</p>}
      {search.kind === 'loaded' && search.songs.length === 0 && <p class="status">No songs found. Add it as a new song.</p>}

      {/* above the results, so it's in reach however many songs were found */}
      {adding ? (
        <form
          class="new-song stack"
          onSubmit={(e) => {
            e.preventDefault();
            if (canPickNewSong(songName, artistName, genre)) onPick(newSongPick(songName, artistName, genre, artist.match, artist.id));
          }}
        >
          <h3>New song</h3>
          <label>
            Song name
            <input type="text" value={songName} maxLength={300} autoCorrect="off" autoFocus={startNewSong} onInput={(e) => setSongName(e.currentTarget.value)} />
          </label>
          <label>
            Artist name
            <input type="text" value={artistName} maxLength={300} autoCorrect="off" onInput={(e) => setArtistName(e.currentTarget.value)} />
            {artist.match === 'checking' && <span class="status">Looking up the artist…</span>}
            {artist.match === 'existing' && <span class="status">Artist found on Tabs Lite</span>}
            {artist.match === 'new' && <span class="status">New artist: added along with your tab</span>}
          </label>
          <label>
            Genre
            <select value={genre} onChange={(e) => setGenre(e.currentTarget.value)}>
              <option value="" disabled>
                Not set
              </option>
              {SONG_GENRES.map((g) => (
                <option key={g.value} value={g.value}>
                  {g.label}
                </option>
              ))}
            </select>
          </label>
          <div class="actions">
            <button type="submit" class="primary" disabled={!canPickNewSong(songName, artistName, genre)}>
              Use this song
            </button>
          </div>
        </form>
      ) : (
        <button type="button" class="add-song" onClick={startAdding}>
          + {addNewSongLabel(query)}
        </button>
      )}

      {search.kind === 'loaded' && search.songs.length > 0 && (
        <ul class="song-list picker-results">
          {search.songs.map((song) => (
            <li key={song.id}>
              <button
                type="button"
                aria-pressed={isPicked(picked, song.id)}
                onClick={() => onPick({ kind: 'existing', songId: song.id, songName: song.songName, artistName: song.artistName })}
              >
                <span class="song-name">{song.songName}</span>
                <span class="song-artist">{song.artistName}</span>
                {isPicked(picked, song.id) && <span class="picked-mark">✓ Picked</span>}
              </button>
            </li>
          ))}
        </ul>
      )}

      {onCancel && (
        <div class="actions">
          <button type="button" onClick={onCancel}>
            Cancel
          </button>
        </div>
      )}
    </div>
  );
}
