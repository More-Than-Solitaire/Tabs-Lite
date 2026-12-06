import { useEffect, useState } from 'preact/hooks';
import { artistUrl, fetchSong, fetchSongVersions, type Song } from '../data/songs';
import type { Tab } from '../data/tabs';
import { createTabUrl } from './CreateTabPage';
import { SearchBox } from './components/SearchBox';

type State = { kind: 'loading' } | { kind: 'notFound' } | { kind: 'error' } | { kind: 'loaded'; song: Song | null; versions: Tab[] };

/** Display order for tab types; anything else goes after these. */
const TYPE_ORDER = ['Chords', 'Tabs', 'Ukulele', 'Bass', 'Drums', 'Drum', 'Video'];

export function SongPage({ songId }: { songId: string }) {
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
        console.error(e);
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

  const groups = groupByType(state.versions);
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
      {groups.length === 0 && <p class="status">No versions are available for this song yet.</p>}
      {groups.map(([type, tabs]) => (
        <section key={type} class="version-group">
          <h2>{type}</h2>
          <ul class="version-list">
            {tabs.map((tab) => (
              <li key={tab.id}>
                <a href={`/tab/${encodeURIComponent(tab.id)}`}>
                  {tab.part ? `${capitalize(tab.part)} · ` : ''}Version {tab.version || 1}
                </a>
                <span class="song-meta">
                  {tab.votes > 0 ? `${stars(tab.rating)} ${tab.rating.toFixed(1)} · ${tab.votes} ${tab.votes === 1 ? 'vote' : 'votes'}` : 'No ratings'}
                  {tab.difficulty && ` · ${tab.difficulty}`}
                </span>
              </li>
            ))}
          </ul>
        </section>
      ))}
    </article>
  );
}

export function groupByType(tabs: Tab[]): [string, Tab[]][] {
  const groups = new Map<string, Tab[]>();
  for (const tab of tabs) {
    const type = tab.type || 'Other';
    groups.set(type, [...(groups.get(type) ?? []), tab]);
  }
  const rank = (type: string) => {
    const i = TYPE_ORDER.indexOf(type);
    return i === -1 ? TYPE_ORDER.length : i;
  };
  return [...groups.entries()].sort(([a], [b]) => rank(a) - rank(b) || a.localeCompare(b));
}

function capitalize(text: string): string {
  return text.charAt(0).toUpperCase() + text.slice(1);
}

function stars(rating: number): string {
  const full = Math.round(Math.max(0, Math.min(5, rating)));
  return '★'.repeat(full) + '☆'.repeat(5 - full);
}
