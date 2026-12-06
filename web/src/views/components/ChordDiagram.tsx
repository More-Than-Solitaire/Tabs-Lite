import type { Diagram } from '../../model/chordDiagram';

const STRING_GAP = 22;
const FRET_GAP = 28;
const LEFT = 30; // room for the fret number
const TOP = 26; // room for open/muted markers
const DOT_R = 9;

/** SVG chord diagram: strings run top to bottom, lowest string on the left. */
export function ChordDiagram({ diagram, label }: { diagram: Diagram; label: string }) {
  const { strings, firstFret, fretCount } = diagram;
  const width = LEFT + (strings - 1) * STRING_GAP + 20;
  const height = TOP + fretCount * FRET_GAP + 10;
  const x = (s: number) => LEFT + s * STRING_GAP;
  // center of the space for a fret, relative to the first fret shown
  const y = (fret: number) => TOP + (fret - firstFret + 0.5) * FRET_GAP;
  const bottom = TOP + fretCount * FRET_GAP;

  return (
    <svg class="chord-diagram" viewBox={`0 0 ${width} ${height}`} role="img" aria-label={label}>
      {/* frets */}
      {Array.from({ length: fretCount + 1 }, (_, i) => (
        <line
          key={`f${i}`}
          x1={x(0)}
          x2={x(strings - 1)}
          y1={TOP + i * FRET_GAP}
          y2={TOP + i * FRET_GAP}
          stroke="currentColor"
          stroke-width={i === 0 && firstFret === 1 ? 5 : 1}
        />
      ))}
      {/* strings */}
      {Array.from({ length: strings }, (_, s) => (
        <line key={`s${s}`} x1={x(s)} x2={x(s)} y1={TOP} y2={bottom} stroke="currentColor" stroke-width={1} />
      ))}
      {firstFret > 1 && (
        <text x={LEFT - 12} y={y(firstFret) + 5} text-anchor="end" class="fret-number">
          {firstFret}
        </text>
      )}
      {diagram.open.map((s) => (
        <circle key={`o${s}`} cx={x(s)} cy={TOP - 12} r={5} fill="none" stroke="currentColor" stroke-width={1.5} />
      ))}
      {diagram.muted.map((s) => (
        <text key={`m${s}`} x={x(s)} y={TOP - 7} text-anchor="middle" class="muted-mark">
          ×
        </text>
      ))}
      {diagram.barres.map((b, i) => (
        <g key={`b${i}`}>
          <rect
            x={x(b.from) - DOT_R}
            y={y(b.fret) - DOT_R}
            width={x(b.to) - x(b.from) + 2 * DOT_R}
            height={2 * DOT_R}
            rx={DOT_R}
            class="dot"
          />
          {b.finger > 0 && (
            <text x={(x(b.from) + x(b.to)) / 2} y={y(b.fret) + 4} text-anchor="middle" class="finger">
              {b.finger}
            </text>
          )}
        </g>
      ))}
      {diagram.dots.map((d) => (
        <g key={`d${d.string}`}>
          <circle cx={x(d.string)} cy={y(d.fret)} r={DOT_R} class="dot" />
          {d.finger > 0 && (
            <text x={x(d.string)} y={y(d.fret) + 4} text-anchor="middle" class="finger">
              {d.finger}
            </text>
          )}
        </g>
      ))}
    </svg>
  );
}
