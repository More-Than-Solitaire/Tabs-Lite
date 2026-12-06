import type { Song } from '../../data/songs';

export function SongList({ songs }: { songs: Song[] }) {
  return (
    <ul class="song-list">
      {songs.map((song) => (
        <li key={song.id}>
          <a href={`/song/${encodeURIComponent(song.id)}`}>
            <span class="song-name">{song.songName}</span>
            <span class="song-artist">{song.artistName}</span>
          </a>
          {song.versions > 0 && <span class="song-meta">{song.versions === 1 ? '1 version' : `${song.versions} versions`}</span>}
        </li>
      ))}
    </ul>
  );
}
