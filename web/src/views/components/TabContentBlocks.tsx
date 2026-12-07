import { useMemo } from 'preact/hooks';
import { isTablatureLine } from '../../model/pageTurner';
import { toLyricUnits, type ContentBlock, type InlinePart, type LyricUnit, type TabLine } from '../../model/tabContent';

/** Renders parsed tab content (used by the tab page and the create-tab preview). */
export function TabContentBlocks({ blocks, onChord }: { blocks: ContentBlock[]; onChord: (chord: string) => void }) {
  return (
    <>
      {blocks.map((block, i) => (
        <Block key={i} block={block} onChord={onChord} />
      ))}
    </>
  );
}

function Block({ block, onChord }: { block: ContentBlock; onChord: (chord: string) => void }) {
  const space = block.spaceBefore ? ' space-before' : '';
  if (block.tab) {
    return (
      <div class={`block tab-block${space}`}>
        {block.lines.map((line, i) => (
          <LyricLine key={i} line={line} onChord={onChord} />
        ))}
      </div>
    );
  }
  return (
    <div class={`block inline-block${space}`}>
      {block.lines.map((parts, i) => (
        <div key={i} class={parts.some((p) => p.kind === 'text' && isTablatureLine(p.text)) ? 'line tablature' : 'line'}>
          {parts.length ? parts.map((part, j) => <Part key={j} part={part} onChord={onChord} />) : ' '}
        </div>
      ))}
    </div>
  );
}

function LyricLine({ line, onChord }: { line: TabLine; onChord: (chord: string) => void }) {
  const units = useMemo(() => toLyricUnits(line), [line]);
  return (
    <div class={`line lyric-line${line.chords.length ? ' has-chords' : ''}${isTablatureLine(line.text) ? ' tablature' : ''}`}>
      {units.length ? units.map((unit, i) => <Unit key={i} unit={unit} onChord={onChord} />) : ' '}
    </div>
  );
}

function Unit({ unit, onChord }: { unit: LyricUnit; onChord: (chord: string) => void }) {
  if ('text' in unit) return <>{unit.text}</>;
  return (
    <span class="word">
      {unit.pieces.map((piece, i) =>
        piece.chord ? (
          piece.reserve ? (
            // The chord name is drawn again, invisibly, under the text so the text is at least as wide.
            <span key={i} class="anchor reserve" data-chord={piece.chord}>
              <ChordButton chord={piece.chord} onChord={onChord} />
              <span>{piece.text}</span>
            </span>
          ) : (
            <span key={i} class="anchor">
              <ChordButton chord={piece.chord} onChord={onChord} />
              {piece.text}
            </span>
          )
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
