import type { ComponentChildren } from 'preact';
import { artistUrl } from '../../data/songs';
import { useEntryState } from '../../router';
import { ratingSummary } from '../../model/rating';
import type { SearchSong, SearchVersion } from '../../model/songSearch';
import { fullTypeOf } from '../../model/versions';
import { capitalize } from '../text';
import { tabUrl } from '../routes';
import { Icon } from './Icon';
import { SelectionMark, type SongSelection } from './SongSelection';

/**
 * Songs from search or Popular: each opens its best version, and has a button that lists its others. `showArtist` is off
 * for a list of one artist's songs. With `selection`, songs can be picked, by the key `resultKey` gives them.
 */
export function SongResults({ songs, showArtist = true, selection }: { songs: SearchSong[]; showArtist?: boolean; selection?: SongSelection }) {
  return (
    <ol class={selection?.enabled ? 'song-results selectable' : 'song-results'}>
      {songs.map((song) => (
        <SongResult key={song.id} song={song} showArtist={showArtist} selection={song.versions.length > 0 ? selection : undefined} />
      ))}
    </ol>
  );
}

/** The key a song from search or Popular is picked by */
export const resultKey = (song: SearchSong): string => `result:${song.id}`;

function SongResult({ song, showArtist, selection }: { song: SearchSong; showArtist: boolean; selection?: SongSelection }) {
  const key = resultKey(song);
  const [expanded, setExpanded] = useEntryState(`expanded:${song.id}`, false);
  const [best, ...others] = song.versions;
  const othersLabel = `${others.length === 1 ? '1 more version' : `${others.length} more versions`} of ${song.songName}`;
  return (
    <li class="song-result">
      <div class={selection?.isSelected(key) ? 'result-row selected' : 'result-row'} {...selection?.rowProps(key)}>
        {selection?.selecting && <SelectionMark selected={selection.isSelected(key)} />}
        <div class="result-text">
          <h3>
            {/* bdi: a right-to-left name (Hebrew, Arabic) mustn't reorder the text around it */}
            {best ? (
              <a class="result-link" href={tabUrl(best.id)} {...selection?.linkProps(key)}>
                <bdi>{song.songName}</bdi>
              </a>
            ) : (
              <bdi>{song.songName}</bdi>
            )}
          </h3>
          <Details>
            {showArtist && song.artistName && (
              <a class="song-artist" href={artistUrl(song.artistId, song.artistName)}>
                <bdi>{song.artistName}</bdi>
              </a>
            )}
            {best && kindAndPart(best)}
            {best?.tonality && `Key ${best.tonality}`}
          </Details>
        </div>
        {best && <RatingColumn version={best} />}
        {others.length > 0 ? (
          <button type="button" class="more-versions" aria-expanded={expanded} aria-label={othersLabel} title={othersLabel} onClick={() => setExpanded(!expanded)}>
            +{others.length}
            <Icon name="down" />
          </button>
        ) : (
          // keeps the ratings in line with the rows that have the button
          <span class="more-versions" />
        )}
      </div>
      {expanded && (
        <ul class="other-versions">
          {others.map((v) => (
            <li key={v.id} class="result-row">
              <div class="result-text">
                <a class="result-link" href={tabUrl(v.id)}>
                  {kindAndPart(v)} · Version {v.version || 1}
                </a>
                <Details>
                  {v.difficulty && capitalize(v.difficulty)}
                  {v.tonality && `Key ${v.tonality}`}
                </Details>
              </div>
              <RatingColumn version={v} />
              <span class="more-versions" />
            </li>
          ))}
        </ul>
      )}
    </li>
  );
}

/** What a version is, e.g. "Chords" or "Tabs · Solo". */
const kindAndPart = (v: SearchVersion): string => fullTypeOf(v) + (v.part ? ` · ${capitalize(v.part)}` : '');

/** The row's second line, with dots between the parts there are; nothing without any. */
function Details({ children }: { children: ComponentChildren[] }) {
  const parts = children.filter(Boolean);
  if (parts.length === 0) return null;
  return (
    <p class="song-meta">
      {parts.map((part, i) => (
        <>
          {i > 0 && ' · '}
          {part}
        </>
      ))}
    </p>
  );
}

/** The rating at the right of a row, over the number of votes; empty without votes. */
function RatingColumn({ version: { rating, votes } }: { version: SearchVersion }) {
  return (
    <span class="result-rating">
      {votes > 0 && (
        <>
          <span aria-hidden="true">★ {rating.toFixed(1)}</span>
          <small aria-hidden="true">{votes.toLocaleString('en-US')}</small>
        </>
      )}
      <span class="visually-hidden">{ratingSummary(rating, votes).replace(/^[★☆]+/, 'Rated')}</span>
    </span>
  );
}
