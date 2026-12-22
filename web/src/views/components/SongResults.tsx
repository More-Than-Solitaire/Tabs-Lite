import { artistUrl } from '../../data/songs';
import { useEntryState } from '../../router';
import { ratingSummary } from '../../model/rating';
import { versionKind, type SearchSong, type SearchVersion } from '../../model/songSearch';
import { capitalize } from '../text';
import { tabUrl } from '../routes';

/** How many versions a song shows before "more versions" */
const VERSIONS_SHOWN = 3;

/**
 * Songs from search or Popular, each with its versions (best first) linking to their tab pages.
 * `versionsShown` caps the versions shown before a button reveals the rest.
 */
export function SongResults({ songs, versionsShown = VERSIONS_SHOWN }: { songs: SearchSong[]; versionsShown?: number }) {
  return (
    <ol class="song-results">
      {songs.map((song) => (
        <SongResult key={song.id} song={song} versionsShown={versionsShown} />
      ))}
    </ol>
  );
}

function SongResult({ song, versionsShown }: { song: SearchSong; versionsShown: number }) {
  const [expanded, setExpanded] = useEntryState(`expanded:${song.id}`, false);
  const shown = expanded ? song.versions : song.versions.slice(0, versionsShown);
  const hidden = song.versions.length - shown.length;
  const best = song.versions[0];
  return (
    <li class="song-result">
      <h3>
        {/* bdi: a right-to-left name (Hebrew, Arabic) mustn't reorder the text around it */}
        {best ? (
          <a href={tabUrl(best.id)}>
            <bdi>{song.songName}</bdi>
          </a>
        ) : (
          <bdi>{song.songName}</bdi>
        )}
        {song.artistName && (
          <a class="song-artist" href={artistUrl(song.artistId, song.artistName)}>
            <bdi>{song.artistName}</bdi>
          </a>
        )}
      </h3>
      {shown.length > 0 && (
        <ul class="version-list">
          {shown.map((v) => (
            <VersionRow key={v.id} version={v} />
          ))}
        </ul>
      )}
      {hidden > 0 && (
        <button type="button" class="link-button more-versions" onClick={() => setExpanded(true)}>
          {hidden === 1 ? '1 more version' : `${hidden} more versions`}
        </button>
      )}
    </li>
  );
}

function VersionRow({ version: v }: { version: SearchVersion }) {
  const details = [ratingSummary(v.rating, v.votes), v.difficulty && capitalize(v.difficulty), v.tonality && `Key ${v.tonality}`].filter(Boolean);
  return (
    <li>
      <a href={tabUrl(v.id)}>
        {versionKind(v)}
        {v.part ? ` · ${capitalize(v.part)}` : ''} · Version {v.version || 1}
      </a>
      <span class="song-meta">{details.join(' · ')}</span>
    </li>
  );
}
