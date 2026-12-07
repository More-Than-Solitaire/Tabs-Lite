import type { Song } from '../../data/songs';

const songUrl = (song: Song) => `/song/${encodeURIComponent(song.id)}`;

/** Songs linking to their version lists, or to `href` (e.g. when picking a song to write a tab for). */
export function SongList({ songs, href = songUrl }: { songs: Song[]; href?: (song: Song) => string }) {
  return (
    <ul class="song-list">
      {songs.map((song) => (
        <li key={song.id}>
          <a href={href(song)}>
            <span class="song-name">{song.songName}</span>
            <span class="song-artist">{song.artistName}</span>
          </a>
          {song.versions > 0 && <span class="song-meta">{song.versions === 1 ? '1 version' : `${song.versions} versions`}</span>}
        </li>
      ))}
    </ul>
  );
}
