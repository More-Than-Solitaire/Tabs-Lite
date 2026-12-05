import { useEffect, useMemo, useState } from 'preact/hooks';
import { fetchTab, type Tab } from '../data/tabs';
import { layoutChordRow, parseTabContent, type ContentBlock, type InlinePart, type TabLine } from '../model/tabContent';

type State = { kind: 'loading' } | { kind: 'notFound' } | { kind: 'error'; message: string } | { kind: 'loaded'; tab: Tab };

export function TabPage({ tabId }: { tabId: string }) {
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
      return <TabView tab={state.tab} />;
  }
}

function TabView({ tab }: { tab: Tab }) {
  const parsed = useMemo(() => parseTabContent(tab.content), [tab.content]);
  const details = [
    tab.type,
    tab.capo > 0 ? `Capo ${tab.capo}` : 'No capo',
    tab.tuning && `Tuning: ${tab.tuning}`,
    tab.tonality && `Key: ${tab.tonality}`,
    tab.contributor && `By ${tab.contributor}`,
  ].filter(Boolean);

  return (
    <article>
      <header class="tab-header">
        <h1>
          {tab.songName}
          {tab.version > 1 && <span class="version"> (ver {tab.version})</span>}
        </h1>
        <p class="artist">{tab.artistName}</p>
        <p class="details">{details.join(' · ')}</p>
        {tab.versionDescription && <p class="description">{tab.versionDescription}</p>}
      </header>
      <div class="tab-content">
        {parsed.blocks.map((block, i) => (
          <Block key={i} block={block} />
        ))}
      </div>
    </article>
  );
}

function Block({ block }: { block: ContentBlock }) {
  if (block.tab) {
    return (
      <div class="block tab-block">
        {block.lines.map((line, i) => (
          <LyricLine key={i} line={line} />
        ))}
      </div>
    );
  }
  return (
    <div class="block inline-block">
      {block.lines.map((parts, i) => (
        <div key={i} class="line">
          {parts.length ? parts.map((part, j) => <Part key={j} part={part} />) : ' '}
        </div>
      ))}
    </div>
  );
}

function LyricLine({ line }: { line: TabLine }) {
  return (
    <div class="lyric-line">
      {line.chords.length > 0 && (
        <div class="chord-row">
          {layoutChordRow(line.chords).map(({ gap, chord }, i) => (
            <span key={i}>
              {' '.repeat(gap)}
              <span class="chord">{chord}</span>
            </span>
          ))}
        </div>
      )}
      <div class="line">{line.text || ' '}</div>
    </div>
  );
}

function Part({ part }: { part: InlinePart }) {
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
      return <span class="chord inline-chord">{part.chord}</span>;
  }
}
