import { useEffect, useRef, useState } from 'preact/hooks';
import { reportError } from '../sentry';
import { artistUrl, fetchSong, fetchSongVersions, type Song } from '../data/songs';
import type { Tab } from '../data/tabs';
import { shortRating } from '../model/rating';
import { mostVoted, selectedType, typeCounts, versionsOfType } from '../model/versions';
import { navigate, useEntryState } from '../router';
import { AddVersionDialog } from './components/AddVersionDialog';
import { LoadProblem } from './components/LoadProblem';
import { NotFound } from './components/NotFound';
import { SongPagePlaceholder } from './components/Placeholders';
import { useCenteredInRow } from './components/useCenteredInRow';
import { useTitle } from './components/useTitle';
import { createTabUrl, tabUrl } from './routes';
import { capitalize, versionDetails } from './text';

type State = { kind: 'loading' } | { kind: 'notFound' } | { kind: 'error' } | { kind: 'loaded'; song: Song | null; versions: Tab[] };

/** A song's versions of one type (`type`, from `?type=`; chords by default), with pills to switch type. */
export function SongPage({ songId, type }: { songId: string; type: string | null }) {
  const [state, setState] = useEntryState<State>('song', { kind: 'loading' });
  /** Goes up to load the song again after it failed */
  const [attempt, setAttempt] = useState(0);
  const [addingVersion, setAddingVersion] = useState(false);

  useEffect(() => {
    if (state.kind === 'loaded') return; // came back to it
    let cancelled = false;
    setState({ kind: 'loading' });
    Promise.all([fetchSong(songId).catch(() => null), fetchSongVersions(songId)]).then(
      ([song, versions]) => {
        if (cancelled) return;
        setState(versions.length === 0 && !song ? { kind: 'notFound' } : { kind: 'loaded', song, versions });
      },
      (e) => {
        reportError(e, 'song.versions', { song_id: songId });
        if (!cancelled) setState({ kind: 'error' });
      },
    );
    return () => {
      cancelled = true;
    };
  }, [songId, attempt]);

  const songName = state.kind === 'loaded' ? (state.song?.songName ?? state.versions[0]?.songName ?? '') : '';
  const artistName = state.kind === 'loaded' ? (state.song?.artistName ?? state.versions[0]?.artistName ?? '') : '';
  const artistId = state.kind === 'loaded' ? state.song?.artistId || state.versions[0]?.artistId : undefined;

  useTitle(songName ? `${songName} by ${artistName}` : null);

  // a type picked from a link may be on a pill that's scrolled out of view
  const selectedPill = useRef<HTMLButtonElement>(null);
  useCenteredInRow(selectedPill, [state.kind, type]);

  switch (state.kind) {
    case 'loading':
      return <SongPagePlaceholder />;
    case 'notFound':
      return <NotFound title="This song couldn't be found" />;
    case 'error':
      return <LoadProblem onRetry={() => setAttempt((n) => n + 1)}>Couldn't load this song. Check your connection and try again.</LoadProblem>;
  }

  const types = typeCounts(state.versions);
  const shownType = selectedType(type, types);
  const versions = versionsOfType(state.versions, shownType);
  /** What a new version can start from: the most popular one of the type shown */
  const popular = mostVoted(versions);
  const selectType = (t: string) => {
    const url = new URL(location.href);
    url.searchParams.set('type', t);
    // replace, so Back leaves the song instead of stepping through types
    navigate(url.pathname + url.search, true);
  };
  return (
    <article>
      <header class="tab-header">
        <h1>{songName}</h1>
        {artistName && (
          <p class="artist">
            <a href={artistUrl(artistId, artistName)}>{artistName}</a>
          </p>
        )}
      </header>
      {state.song && (
        <div class="tab-actions">
          {popular ? (
            <button type="button" aria-haspopup="dialog" onClick={() => setAddingVersion(true)}>
              + Add a version
            </button>
          ) : (
            <a class="button" href={createTabUrl(songId)}>
              + Add a version
            </a>
          )}
        </div>
      )}
      {addingVersion && popular && <AddVersionDialog songId={songId} popular={popular} onClose={() => setAddingVersion(false)} />}
      <div class="type-pills" role="radiogroup" aria-label="Type">
        {types.map(({ type: t, count }) => (
          <button
            key={t}
            ref={t === shownType ? selectedPill : undefined}
            type="button"
            role="radio"
            aria-checked={t === shownType}
            onClick={() => selectType(t)}
          >
            {t}
            <span class="count">{count}</span>
          </button>
        ))}
      </div>
      {versions.length === 0 ? (
        <p class="status">
          No {shownType.toLowerCase()} for this song yet{types.length > 1 ? '. Pick another type above.' : '.'}
        </p>
      ) : (
        <ul class="version-list">
          {versions.map((tab) => (
            <li key={tab.id}>
              <a href={tabUrl(tab.id)}>
                <span class="version-text">
                  <span class="version-title">
                    Version {tab.version || 1}
                    {tab.part && ` · ${capitalize(tab.part)}`}
                  </span>
                  <small>{versionDetails(tab)}</small>
                </span>
                <span class="version-rating">{shortRating(tab.rating, tab.votes)}</span>
              </a>
            </li>
          ))}
        </ul>
      )}
    </article>
  );
}

