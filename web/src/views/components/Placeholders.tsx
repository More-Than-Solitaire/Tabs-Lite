import type { ComponentChildren } from 'preact';
import { useEffect, useState } from 'preact/hooks';

/** How long loading takes before it's announced, in ms, so what loads at once isn't talked over */
const ANNOUNCE_AFTER_MS = 400;

/** What a page shows while it loads: `children` (placeholders), and `label` for screen readers once it takes a moment. */
export function Loading({ label = 'Loading…', children }: { label?: string; children?: ComponentChildren }) {
  // screen readers only announce text that changes in a live region they already know
  const [announced, setAnnounced] = useState('');
  useEffect(() => {
    const timer = setTimeout(() => setAnnounced(label), ANNOUNCE_AFTER_MS);
    return () => clearTimeout(timer);
  }, [label]);
  return (
    <div class="loading">
      <p class="visually-hidden" role="status">
        {announced}
      </p>
      {children}
    </div>
  );
}

/** A bar as tall as the text around it and about `width` characters wide. `label` is what it stands for, if it should be read out. */
export function TextPlaceholder({ width, label }: { width: number; label?: string }) {
  return (
    <>
      <span class="placeholder" style={{ width: `${width}ch` }} aria-hidden="true">
        &nbsp;
      </span>
      {label && <span class="visually-hidden">{label}</span>}
    </>
  );
}

/** Lengths of names, in characters, repeated down a list so its rows don't all look the same */
const NAME_WIDTHS = [14, 20, 11, 17, 9, 15];
const ARTIST_WIDTHS = [10, 7, 13, 9, 12];

/** `list[i]`, starting over past its end. */
const cycle = (list: readonly number[], i: number): number => list[i % list.length];

/** The numbers from 0 up to `count`, to draw that many rows. */
const range = (count: number): number[] => Array.from({ length: count }, (_, i) => i);

/** Stands for a `SongList` or, without `artists`, a list of names. */
export function SongListPlaceholder({ rows = 20, artists = true }: { rows?: number; artists?: boolean }) {
  return (
    <ul class={artists ? 'song-list browse-songs' : 'song-list'} aria-hidden="true">
      {range(rows).map((i) => (
        <li key={i}>
          <span class="song-name">
            <TextPlaceholder width={cycle(NAME_WIDTHS, i)} />
          </span>
          {artists && <TextPlaceholder width={cycle(ARTIST_WIDTHS, i)} />}
        </li>
      ))}
    </ul>
  );
}

/** Stands for `SongResults`. */
export function SongResultsPlaceholder({ rows = 12 }: { rows?: number }) {
  return (
    <ol class="song-results" aria-hidden="true">
      {range(rows).map((i) => (
        <li key={i} class="song-result">
          <div class="result-row">
            <div class="result-text">
              <h3>
                <TextPlaceholder width={cycle(NAME_WIDTHS, i)} />
              </h3>
              <p class="song-meta">
                <TextPlaceholder width={cycle(ARTIST_WIDTHS, i) + 8} />
              </p>
            </div>
            <span class="result-rating">
              <TextPlaceholder width={4} />
            </span>
            <span class="more-versions" />
          </div>
        </li>
      ))}
    </ol>
  );
}

function VersionListPlaceholder({ rows }: { rows: number }) {
  return (
    <ul class="version-list" aria-hidden="true">
      {range(rows).map((i) => (
        <li key={i}>
          <TextPlaceholder width={16} />
          <TextPlaceholder width={12} />
        </li>
      ))}
    </ul>
  );
}

/** Stands for a row of buttons with about this many characters in each. */
function ButtonsPlaceholder({ class: className, widths }: { class: string; widths: number[] }) {
  return (
    <div class={className} aria-hidden="true">
      {widths.map((width, i) => (
        <span key={i} class="button placeholder-button">
          <TextPlaceholder width={width} />
        </span>
      ))}
    </div>
  );
}

const KIND_WIDTHS = [6, 4, 7, 4, 5];

/** Stands for the search page before it's known whether the account has it. */
export function SearchPagePlaceholder() {
  return (
    <Loading>
      <div class="placeholder placeholder-field" aria-hidden="true" />
      <ButtonsPlaceholder class="type-pills" widths={KIND_WIDTHS} />
      <SongResultsPlaceholder />
    </Loading>
  );
}

/** Stands for a page with a heading over a list of songs, or of names without `artists`. */
export function ListPagePlaceholder({ artists }: { artists?: boolean }) {
  return (
    <Loading>
      <h1 aria-hidden="true">
        <TextPlaceholder width={12} />
      </h1>
      <SongListPlaceholder artists={artists} />
    </Loading>
  );
}

/** Stands for the Pro home page: its search, its links and the popular songs. */
export function HomePlaceholder() {
  return (
    <Loading>
      <div class="placeholder placeholder-hero" aria-hidden="true" />
      <SongResultsPlaceholder />
    </Loading>
  );
}

/** Stands for a song's page: its name, the kinds of tab and its versions. */
export function SongPagePlaceholder() {
  return (
    <Loading>
      <header class="tab-header" aria-hidden="true">
        <h1>
          <TextPlaceholder width={12} />
        </h1>
        <p class="artist">
          <TextPlaceholder width={10} />
        </p>
      </header>
      <ButtonsPlaceholder class="tab-actions" widths={[13]} />
      <ButtonsPlaceholder class="type-pills" widths={KIND_WIDTHS.slice(0, 3)} />
      <VersionListPlaceholder rows={6} />
    </Loading>
  );
}

/** Lengths of a verse's lines, in characters; 0 is the gap after it */
const TAB_LINE_WIDTHS = [8, 0, 24, 31, 22, 33, 0, 28, 30, 25, 32, 0, 8, 26, 31, 23, 29];

/** Stands for a tab's lines of lyrics and chords. */
function TabLinesPlaceholder() {
  return (
    <div class="tab-placeholder" aria-hidden="true">
      {TAB_LINE_WIDTHS.map((width, i) => (
        <div key={i}>{width > 0 && <TextPlaceholder width={width} />}</div>
      ))}
    </div>
  );
}

/**
 * Stands for a tab's page. `names` are the song and artist, shown right away when they're already known; on a `phone`
 * they're in its top bar instead.
 */
export function TabPagePlaceholder({ names, phone }: { names: { songName: string; artistName: string } | null; phone: boolean }) {
  if (phone) {
    return (
      <Loading>
        <div class="tab-meta" aria-hidden="true">
          <TextPlaceholder width={24} />
        </div>
        <TabLinesPlaceholder />
      </Loading>
    );
  }
  return (
    <Loading>
      <header class="tab-header" aria-hidden={names ? undefined : 'true'}>
        <h1>{names ? names.songName : <TextPlaceholder width={12} />}</h1>
        <p class="artist">{names ? names.artistName : <TextPlaceholder width={10} />}</p>
        <p class="details">
          <TextPlaceholder width={24} />
        </p>
      </header>
      <ButtonsPlaceholder class="tab-actions" widths={[7, 6, 4]} />
      <div class="chord-strip placeholder-chords" aria-hidden="true">
        <div class="chord-strip-list">
          {range(4).map((i) => (
            <span key={i} class="chord-strip-item">
              <TextPlaceholder width={4} />
              <span class="placeholder chord-strip-missing" />
            </span>
          ))}
        </div>
      </div>
      <div class="toolbar" aria-hidden="true">
        <ButtonsPlaceholder class="group" widths={[2, 2, 2]} />
        <ButtonsPlaceholder class="group" widths={[6]} />
      </div>
      <TabLinesPlaceholder />
    </Loading>
  );
}
