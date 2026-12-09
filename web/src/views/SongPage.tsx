import { useEffect, useState } from 'preact/hooks';
import { reportError } from '../sentry';
import { artistUrl, fetchSong, fetchSongVersions, type Song } from '../data/songs';
import type { Tab } from '../data/tabs';
import { ratingSummary } from '../model/rating';
import { isTakenDown, selectedType, typeCounts, versionsOfType } from '../model/versions';
import { navigate } from '../router';
import { createTabUrl } from './CreateTabPage';
import { SearchBox } from './components/SearchBox';

type State = { kind: 'loading' } | { kind: 'notFound' } | { kind: 'error' } | { kind: 'loaded'; song: Song | null; versions: Tab[] };

/** A song's versions of one type (`type`, from `?type=`; chords by default), with pills to switch type. */
export function SongPage({ songId, type }: { songId: string; type: string | null }) {
  const [state, setState] = useState<State>({ kind: 'loading' });

  useEffect(() => {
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
  }, [songId]);

  const songName = state.kind === 'loaded' ? (state.song?.songName ?? state.versions[0]?.songName ?? '') : '';
  const artistName = state.kind === 'loaded' ? (state.song?.artistName ?? state.versions[0]?.artistName ?? '') : '';
  const artistId = state.kind === 'loaded' ? state.song?.artistId || state.versions[0]?.artistId : undefined;

  useEffect(() => {
    if (songName) document.title = `${songName} by ${artistName} · Tabs Lite`;
  }, [songName, artistName]);

  // a type picked from a link may be on a pill that's scrolled out of view
  useEffect(() => {
    document.querySelector('.type-pills [aria-checked="true"]')?.scrollIntoView({ block: 'nearest', inline: 'nearest' });
  }, [state.kind, type]);

  switch (state.kind) {
    case 'loading':
      return <p class="status">Loading…</p>;
    case 'notFound':
      return (
        <section>
          <p class="status">This song wasn't found.</p>
          <SearchBox />
        </section>
      );
    case 'error':
      return <p class="status error">Couldn't load this song. Check your connection and try again.</p>;
  }

  const types = typeCounts(state.versions);
  const shownType = selectedType(type, types);
  const versions = versionsOfType(state.versions, shownType);
  const selectType = (t: string) => {
    const url = new URL(location.href);
    url.searchParams.set('type', t);
    // replace, so Back leaves the song instead of stepping through types
    navigate(url.pathname + url.search, true);
  };
  return (
    <article class="song-page">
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
          <a class="button" href={createTabUrl(songId)}>
            + Add a version
          </a>
        </div>
      )}
      <div class="type-pills" role="radiogroup" aria-label="Type">
        {types.map(({ type: t, count }) => (
          <button key={t} type="button" role="radio" aria-checked={t === shownType} onClick={() => selectType(t)}>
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
          {versions.map((tab) =>
            isTakenDown(tab) ? (
              // still a link: a copy saved on this device can be opened
              <li key={tab.id} class="taken-down">
                <a href={`/tab/${encodeURIComponent(tab.id)}`}>
                  <s>
                    {tab.part ? `${capitalize(tab.part)} · ` : ''}Version {tab.version || 1}
                  </s>
                </a>
                <span class="song-meta" title="Taken down at the copyright holder's request">
                  Removed
                </span>
              </li>
            ) : (
              <li key={tab.id}>
                <a href={`/tab/${encodeURIComponent(tab.id)}`}>
                  {tab.part ? `${capitalize(tab.part)} · ` : ''}Version {tab.version || 1}
                </a>
                <span class="song-meta">
                  {ratingSummary(tab.rating, tab.votes)}
                  {tab.difficulty && ` · ${tab.difficulty}`}
                </span>
              </li>
            ),
          )}
        </ul>
      )}
    </article>
  );
}

function capitalize(text: string): string {
  return text.charAt(0).toUpperCase() + text.slice(1);
}
