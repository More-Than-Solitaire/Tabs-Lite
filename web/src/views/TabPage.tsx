import { useEffect, useMemo, useRef, useState } from 'preact/hooks';
import { artistUrl } from '../data/songs';
import { fetchTab, type Tab } from '../data/tabs';
import { normalizeTranspose, transposeContent } from '../model/chord';
import { isTablatureLine, pageTurnerAction } from '../model/pageTurner';
import { FAVORITES_ID, getPlaylist, isFavorite, setEntryTranspose, toggleFavorite, updatePlaylist } from '../model/playlists';
import { useAccount } from '../account/account';
import { updateLibrary, useLibrary } from '../store/library';
import { AddToPlaylistDialog } from './components/AddToPlaylistDialog';
import {
  parseTabContent,
  toLyricUnits,
  type ContentBlock,
  type InlinePart,
  type LyricUnit,
  type TabLine,
} from '../model/tabContent';
import {
  loadPreferences,
  loadTabSettings,
  savePreferences,
  saveTabSettings,
  type Preferences,
  type TabSettings,
} from '../store/settings';
import { ChordDialog } from './components/ChordDialog';

type State = { kind: 'loading' } | { kind: 'notFound' } | { kind: 'error'; message: string } | { kind: 'loaded'; tab: Tab };

/** Where the tab was opened from, when it's part of a playlist (?playlist=<id>&i=<index>). */
export interface PlaylistContext {
  playlistId: string;
  index: number;
}

export function TabPage({ tabId, context }: { tabId: string; context?: PlaylistContext }) {
  const [state, setState] = useState<State>({ kind: 'loading' });

  useEffect(() => {
    let cancelled = false;
    setState({ kind: 'loading' });
    fetchTab(tabId)
      .then((tab) => !cancelled && setState(tab ? { kind: 'loaded', tab } : { kind: 'notFound' }))
      .catch((e: unknown) => !cancelled && setState({ kind: 'error', message: String(e) }));
    return () => {
      cancelled = true;
    };
  }, [tabId]);

  useEffect(() => {
    if (state.kind === 'loaded') document.title = `${state.tab.songName} by ${state.tab.artistName} · Tabs Lite`;
  }, [state]);

  switch (state.kind) {
    case 'loading':
      return <p class="status">Loading…</p>;
    case 'notFound':
      return <p class="status">This tab couldn't be found.</p>;
    case 'error':
      return <p class="status error">Couldn't load this tab: {state.message}</p>;
    case 'loaded':
      return <TabView tab={state.tab} context={context} />;
  }
}

const MIN_FONT = 10;
const MAX_FONT = 28;
const MIN_SPEED = 1;
const MAX_SPEED = 10;

/** Autoscroll speed slider value → pixels per second (gentle at the low end). */
const pixelsPerSecond = (speed: number) => 4 * 1.4 ** speed;

function TabView({ tab, context }: { tab: Tab; context?: PlaylistContext }) {
  const [settings, setSettings] = useState<TabSettings>(() => loadTabSettings(tab.id));
  const [prefs, setPrefs] = useState<Preferences>(loadPreferences);
  const [openChord, setOpenChord] = useState<string | null>(null);
  const [scrolling, setScrolling] = useState(false);
  const [addingToPlaylist, setAddingToPlaylist] = useState(false);
  const [shareMessage, setShareMessage] = useState('');
  const library = useLibrary();
  const favorite = isFavorite(library, tab.id);

  // Opened from a playlist: the entry's transpose applies, like the app's playlist entries.
  const playlist = context ? getPlaylist(library, context.playlistId) : undefined;
  const entry = playlist?.entries[context!.index]?.tabId === tab.id ? playlist.entries[context!.index] : undefined;
  const transpose = entry ? entry.transpose : settings.transpose;
  const setTranspose = (change: (current: number) => number) => {
    if (entry && context) {
      updateLibrary((lib) =>
        updatePlaylist(lib, context.playlistId, (p) => setEntryTranspose(p, context.index, normalizeTranspose(change(p.entries[context.index]?.transpose ?? 0)))),
      );
    } else {
      updateSettings((s) => ({ transpose: normalizeTranspose(change(s.transpose)) }));
    }
  };

  // Functional updates so quick repeated clicks build on each other instead of on a stale render.
  const updateSettings = (change: (current: TabSettings) => Partial<TabSettings>) =>
    setSettings((current) => {
      const next = { ...current, ...change(current) };
      saveTabSettings(tab.id, next);
      return next;
    });
  const updatePrefs = (change: (current: Preferences) => Partial<Preferences>) =>
    setPrefs((current) => {
      const next = { ...current, ...change(current) };
      savePreferences(next);
      return next;
    });

  const parsed = useMemo(
    () => parseTabContent(transposeContent(tab.content, transpose, prefs.useFlats)),
    [tab.content, transpose, prefs.useFlats],
  );

  useAutoscroll(scrolling, pixelsPerSecond(settings.scrollSpeed), () => setScrolling(false));
  // Page turner and foot pedal support is a Plus feature, like in the app.
  const { isPlus } = useAccount();
  usePageTurner(isPlus ? prefs.pageTurnerMode : 'off', settings.fontSize, () => setScrolling((s) => !s));

  const share = async () => {
    const url = `${location.origin}/tab/${encodeURIComponent(tab.id)}`;
    const title = `${tab.songName} by ${tab.artistName}`;
    try {
      if (navigator.share) {
        await navigator.share({ title, url });
        return;
      }
      await navigator.clipboard.writeText(url);
      setShareMessage('Link copied');
    } catch (e) {
      if ((e as DOMException)?.name !== 'AbortError') setShareMessage(url);
    }
    setTimeout(() => setShareMessage(''), 4000);
  };

  const details = [
    tab.type,
    tab.capo > 0 ? `Capo ${tab.capo}` : 'No capo',
    tab.tuning && `Tuning: ${tab.tuning}`,
    tab.tonality && `Key: ${tab.tonality}`,
    tab.contributor && `By ${tab.contributor}`,
  ].filter(Boolean);

  const transposeLabel = transpose > 0 ? `+${transpose}` : String(transpose);

  return (
    <article>
      <header class="tab-header">
        <h1>
          {tab.songName}
          {tab.version > 1 && <span class="version"> (ver {tab.version})</span>}
        </h1>
        <p class="artist">
          <a href={artistUrl(tab.artistId, tab.artistName)}>{tab.artistName}</a>
          {tab.songId && (
            <>
              {' · '}
              <a href={`/song/${encodeURIComponent(tab.songId)}`}>Other versions</a>
            </>
          )}
        </p>
        <p class="details">{details.join(' · ')}</p>
        {tab.versionDescription && <p class="description">{tab.versionDescription}</p>}
      </header>

      <div class="tab-actions">
        <button
          type="button"
          aria-pressed={favorite}
          onClick={() => updateLibrary((lib) => toggleFavorite(lib, tab.id, transpose))}
        >
          {favorite ? '★ Favorite' : '☆ Favorite'}
        </button>
        <button type="button" onClick={() => setAddingToPlaylist(true)}>
          + Playlist
        </button>
        <button type="button" onClick={share}>
          Share
        </button>
        {shareMessage && <span class="status">{shareMessage}</span>}
      </div>

      <div class="toolbar" role="toolbar" aria-label="Tab controls">
        <div class="group" role="group" aria-label="Transpose">
          <button
            type="button"
            aria-label="Transpose down"
            onClick={() => setTranspose((t) => t - 1)}
          >
            −
          </button>
          <button
            type="button"
            class="value"
            title="Reset transpose"
            disabled={transpose === 0}
            onClick={() => setTranspose(() => 0)}
          >
            <span class="wide-only">Transpose </span>
            {transposeLabel}
          </button>
          <button
            type="button"
            aria-label="Transpose up"
            onClick={() => setTranspose((t) => t + 1)}
          >
            +
          </button>
        </div>
        <button
          type="button"
          aria-pressed={prefs.useFlats}
          title="Use flats instead of sharps"
          onClick={() => updatePrefs((p) => ({ useFlats: !p.useFlats }))}
        >
          {prefs.useFlats ? '♭' : '♯'}
        </button>
        <div class="group" role="group" aria-label="Text size">
          <button
            type="button"
            aria-label="Smaller text"
            disabled={settings.fontSize <= MIN_FONT}
            onClick={() => updateSettings((s) => ({ fontSize: Math.max(MIN_FONT, s.fontSize - 1) }))}
          >
            A−
          </button>
          <button
            type="button"
            aria-label="Larger text"
            disabled={settings.fontSize >= MAX_FONT}
            onClick={() => updateSettings((s) => ({ fontSize: Math.min(MAX_FONT, s.fontSize + 1) }))}
          >
            A+
          </button>
        </div>
        <div class="group" role="group" aria-label="Autoscroll">
          <button type="button" aria-pressed={scrolling} onClick={() => setScrolling(!scrolling)}>
            {scrolling ? '❚❚ Pause' : '▶ Scroll'}
          </button>
          <input
            type="range"
            min={MIN_SPEED}
            max={MAX_SPEED}
            value={settings.scrollSpeed}
            aria-label="Autoscroll speed"
            onInput={(e) => {
              const scrollSpeed = Number(e.currentTarget.value);
              updateSettings(() => ({ scrollSpeed }));
            }}
          />
        </div>
        <button type="button" class="print" onClick={() => window.print()}>
          Print
        </button>
      </div>

      {parsed.chords.length > 0 && (
        <div class={prefs.pinChords ? 'chords-bar pinned' : 'chords-bar'} aria-label="Chords in this tab">
          {parsed.chords.map((chord) => (
            <button key={chord} type="button" class="chord" onClick={() => setOpenChord(chord)}>
              {chord}
            </button>
          ))}
        </div>
      )}

      <div class="tab-content" style={{ fontSize: `${settings.fontSize}px` }}>
        {parsed.blocks.map((block, i) => (
          <Block key={i} block={block} onChord={setOpenChord} />
        ))}
      </div>

      {playlist && context && entry && <PlaylistNavigation playlistId={context.playlistId} index={context.index} />}

      {addingToPlaylist && <AddToPlaylistDialog tabId={tab.id} transpose={transpose} onClose={() => setAddingToPlaylist(false)} />}

      {openChord && (
        <ChordDialog
          chord={openChord}
          instrument={prefs.instrument}
          useFlats={prefs.useFlats}
          onInstrumentChange={(instrument) => updatePrefs(() => ({ instrument }))}
          onClose={() => setOpenChord(null)}
        />
      )}
    </article>
  );
}

/** Previous/next links through the playlist the tab was opened from. */
function PlaylistNavigation({ playlistId, index }: { playlistId: string; index: number }) {
  const library = useLibrary();
  const playlist = getPlaylist(library, playlistId);
  if (!playlist) return null;
  const href = (i: number) => `/tab/${encodeURIComponent(playlist.entries[i].tabId)}?playlist=${encodeURIComponent(playlistId)}&i=${i}`;
  const name = playlistId === FAVORITES_ID ? 'Favorites' : playlist.title || 'Playlist';
  return (
    <nav class="playlist-nav" aria-label="Playlist">
      {index > 0 ? (
        <a class="button" href={href(index - 1)} rel="prev">
          ‹ Previous
        </a>
      ) : (
        <span />
      )}
      <a href={`/playlist/${encodeURIComponent(playlistId)}`}>
        {name} · {index + 1} of {playlist.entries.length}
      </a>
      {index < playlist.entries.length - 1 ? (
        <a class="button" href={href(index + 1)} rel="next">
          Next ›
        </a>
      ) : (
        <span />
      )}
    </nav>
  );
}

/** Keyboard and Bluetooth page-turner control, following the page turner setting. */
function usePageTurner(mode: Preferences['pageTurnerMode'], fontSize: number, toggleAutoscroll: () => void) {
  const toggleRef = useRef(toggleAutoscroll);
  toggleRef.current = toggleAutoscroll;
  useEffect(() => {
    const onKey = (event: KeyboardEvent) => {
      if (event.defaultPrevented || event.ctrlKey || event.metaKey || event.altKey) return;
      const target = event.target as HTMLElement | null;
      if (target?.closest('input, textarea, select, button, a, dialog, [contenteditable]')) return;
      const action = pageTurnerAction(event.key, event.repeat, mode, window.innerHeight, fontSize * 2.8);
      if (!action) return;
      event.preventDefault();
      if (action.kind === 'toggleAutoscroll') toggleRef.current();
      else if (action.by) window.scrollBy({ top: action.by, behavior: 'smooth' });
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, [mode, fontSize]);
}

/** Scrolls the window while `active`, keeping the screen awake where the browser allows it. */
function useAutoscroll(active: boolean, speed: number, onEnd: () => void) {
  const speedRef = useRef(speed);
  speedRef.current = speed;
  const onEndRef = useRef(onEnd);
  onEndRef.current = onEnd;

  useEffect(() => {
    if (!active) return;
    let frame = 0;
    let last = performance.now();
    let carry = 0; // sub-pixel distance not scrolled yet
    let wakeLock: WakeLockSentinel | undefined;
    navigator.wakeLock
      ?.request('screen')
      .then((lock) => (wakeLock = lock))
      .catch(() => {});

    const step = (now: number) => {
      carry += ((now - last) / 1000) * speedRef.current;
      last = now;
      const px = Math.floor(carry);
      if (px > 0) {
        carry -= px;
        window.scrollBy(0, px);
      }
      const atBottom = window.innerHeight + window.scrollY >= document.documentElement.scrollHeight - 1;
      if (atBottom) onEndRef.current();
      else frame = requestAnimationFrame(step);
    };
    frame = requestAnimationFrame(step);

    return () => {
      cancelAnimationFrame(frame);
      wakeLock?.release().catch(() => {});
    };
  }, [active]);
}

function Block({ block, onChord }: { block: ContentBlock; onChord: (chord: string) => void }) {
  if (block.tab) {
    return (
      <div class="block tab-block">
        {block.lines.map((line, i) => (
          <LyricLine key={i} line={line} onChord={onChord} />
        ))}
      </div>
    );
  }
  return (
    <div class="block inline-block">
      {block.lines.map((parts, i) => (
        <div key={i} class={parts.some((p) => p.kind === 'text' && isTablatureLine(p.text)) ? 'line tablature' : 'line'}>
          {parts.length ? parts.map((part, j) => <Part key={j} part={part} onChord={onChord} />) : ' '}
        </div>
      ))}
    </div>
  );
}

function LyricLine({ line, onChord }: { line: TabLine; onChord: (chord: string) => void }) {
  const units = useMemo(() => toLyricUnits(line), [line]);
  return (
    <div class={`line lyric-line${line.chords.length ? ' has-chords' : ''}${isTablatureLine(line.text) ? ' tablature' : ''}`}>
      {units.length ? units.map((unit, i) => <Unit key={i} unit={unit} onChord={onChord} />) : ' '}
    </div>
  );
}

function Unit({ unit, onChord }: { unit: LyricUnit; onChord: (chord: string) => void }) {
  if ('text' in unit) return <>{unit.text}</>;
  return (
    <span class="word">
      {unit.pieces.map((piece, i) =>
        piece.chord ? (
          <span key={i} class="anchor" style={piece.pad ? { paddingRight: `${piece.pad}ch` } : undefined}>
            <ChordButton chord={piece.chord} onChord={onChord} />
            {piece.text}
          </span>
        ) : (
          <span key={i}>{piece.text}</span>
        ),
      )}
    </span>
  );
}

function Part({ part, onChord }: { part: InlinePart; onChord: (chord: string) => void }) {
  switch (part.kind) {
    case 'text':
      return <>{part.text}</>;
    case 'link':
      return (
        <a href={part.href} target="_blank" rel="noopener noreferrer">
          {part.text}
        </a>
      );
    case 'chord':
      return <ChordButton chord={part.chord} onChord={onChord} inline />;
  }
}

function ChordButton({ chord, onChord, inline }: { chord: string; onChord: (chord: string) => void; inline?: boolean }) {
  return (
    <button type="button" class={inline ? 'chord inline-chord' : 'chord'} onClick={() => onChord(chord)}>
      {chord}
    </button>
  );
}
