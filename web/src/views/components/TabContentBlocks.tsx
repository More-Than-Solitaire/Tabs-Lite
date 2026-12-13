import type { ComponentChildren } from 'preact';
import { useMemo } from 'preact/hooks';
import { displayChord, type ChordNotation } from '../../model/chord';
import { isTablatureLine } from '../../model/pageTurner';
import { TAB_LINE_HEIGHT } from '../../model/tabLayout';
import { toLyricUnits, type ContentBlock, type InlinePart, type LyricUnit, type TabLine } from '../../model/tabContent';

type ChordProps = {
  onChord: (chord: string) => void;
  /** How chord names are drawn. Clicks always pass the English name. */
  notation: ChordNotation;
};

/** Renders parsed tab content (used by the tab page and the create-tab preview). */
export function TabContentBlocks({
  blocks,
  onChord,
  notation = 'english',
  fontSize,
  class: className,
}: {
  blocks: ContentBlock[];
  onChord: (chord: string) => void;
  notation?: ChordNotation;
  /** In px; the page's text size if left out */
  fontSize?: number;
  class?: string;
}) {
  return (
    <div
      class={className ? `tab-content ${className}` : 'tab-content'}
      style={{ fontSize: fontSize === undefined ? undefined : `${fontSize}px`, '--tab-line-height': TAB_LINE_HEIGHT }}
    >
      {blocks.map((block, i) => (
        <Block key={i} block={block} onChord={onChord} notation={notation} />
      ))}
    </div>
  );
}

function Block({ block, onChord, notation }: { block: ContentBlock } & ChordProps) {
  const space = block.spaceBefore ? ' space-before' : '';
  if (block.tab) {
    return (
      <div class={`block tab-block${space}`}>
        {block.lines.map((line, i) => (
          <LyricLine key={i} line={line} onChord={onChord} notation={notation} />
        ))}
      </div>
    );
  }
  return (
    <div class={`block inline-block${space}`}>
      {block.lines.map((parts, i) => (
        <div key={i} class={parts.some((p) => p.kind === 'text' && isTablatureLine(p.text)) ? 'line tablature' : 'line'}>
          {parts.length ? parts.map((part, j) => <Part key={j} part={part} onChord={onChord} notation={notation} />) : ' '}
        </div>
      ))}
    </div>
  );
}

function LyricLine({ line, onChord, notation }: { line: TabLine } & ChordProps) {
  const units = useMemo(() => toLyricUnits(line), [line]);
  return (
    <div class={`line lyric-line${line.chords.length ? ' has-chords' : ''}${isTablatureLine(line.text) ? ' tablature' : ''}`}>
      {units.length ? units.map((unit, i) => <Unit key={i} unit={unit} onChord={onChord} notation={notation} />) : ' '}
    </div>
  );
}

function Unit({ unit, onChord, notation }: { unit: LyricUnit } & ChordProps) {
  if (!('chords' in unit)) return <>{unit.text}</>;
  const { text, chords } = unit;
  // Each chord sits after a slot as wide as the wider of: the text up to its letter (drawn
  // invisibly), or the chords before it plus a space. So a chord stays over its letter unless the
  // chord before it is in the way, without measuring anything, in any font.
  let slot: ComponentChildren = null;
  for (let i = 0; i < chords.length; i++) {
    slot = (
      <span class="chord-slot">
        <span class="chord-slot-text">{text.substring(0, chords[i].offset)}</span>
        {i > 0 && (
          <span>
            {slot}
            <ChordButton chord={chords[i - 1].chord} onChord={onChord} notation={notation} />
            <span class="chord-gap">{'\u00a0'}</span>
          </span>
        )}
      </span>
    );
  }
  const last = chords[chords.length - 1].chord;
  return (
    <span class="word">
      <span class="word-chords">
        {slot}
        <ChordButton chord={last} onChord={onChord} notation={notation} />
        {/* a space after the last chord too, so the next word's chords stay clear of it */}
        <span class="chord-gap">{'\u00a0'}</span>
      </span>
      <span class="word-text">{text}</span>
    </span>
  );
}

function Part({ part, onChord, notation }: { part: InlinePart } & ChordProps) {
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
      return <ChordButton chord={part.chord} onChord={onChord} notation={notation} inline />;
  }
}

function ChordButton({ chord, onChord, notation, inline }: { chord: string; inline?: boolean } & ChordProps) {
  return (
    <button type="button" class={inline ? 'chord inline-chord' : 'chord'} onClick={() => onChord(chord)}>
      {displayChord(chord, notation)}
    </button>
  );
}
