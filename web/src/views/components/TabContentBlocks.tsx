import { useMemo } from 'preact/hooks';
import { displayChord, type ChordNotation } from '../../model/chord';
import { isTablatureLine } from '../../model/pageTurner';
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
}: {
  blocks: ContentBlock[];
  onChord: (chord: string) => void;
  notation?: ChordNotation;
}) {
  return (
    <>
      {blocks.map((block, i) => (
        <Block key={i} block={block} onChord={onChord} notation={notation} />
      ))}
    </>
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
  if ('text' in unit) return <>{unit.text}</>;
  return (
    <span class="word">
      {unit.pieces.map((piece, i) =>
        piece.chord ? (
          piece.reserve ? (
            // The chord name is drawn again, invisibly, under the text so the text is at least as wide.
            <span key={i} class="anchor reserve" data-chord={displayChord(piece.chord, notation)}>
              <ChordButton chord={piece.chord} onChord={onChord} notation={notation} />
              {piece.splitsWord ? (
                // A dash fills whatever room is left after the text, so a word split by the chord reads as one
                <span class="split-word">
                  <span>{piece.text}</span>
                  <span class="split-dash" aria-hidden="true">
                    -
                  </span>
                </span>
              ) : (
                <span>{piece.text}</span>
              )}
            </span>
          ) : (
            <span key={i} class="anchor">
              <ChordButton chord={piece.chord} onChord={onChord} notation={notation} />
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
