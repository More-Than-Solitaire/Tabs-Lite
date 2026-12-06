import { allKeys, noteName, type PianoVoicing } from '../../model/pianoChord';

const WHITE_PITCHES = [0, 2, 4, 5, 7, 9, 11];
const BLACK_AFTER_WHITE: Record<number, number> = { 0: 1, 2: 3, 5: 6, 7: 8, 9: 10 };
const WHITE_W = 22;
const WHITE_H = 110;
const BLACK_W = 14;
const BLACK_H = 68;

/** An SVG keyboard with the voicing's keys highlighted, like the app's PianoKeyboard. */
export function PianoKeyboard({ voicing, useFlats, label }: { voicing: PianoVoicing; useFlats: boolean; label: string }) {
  const pressed = new Set(allKeys(voicing));
  const highest = Math.max(...pressed);
  const octaves = Math.max(2, Math.ceil((highest + 1) / 12));
  const whites: number[] = [];
  for (let o = 0; o < octaves; o++) for (const p of WHITE_PITCHES) whites.push(o * 12 + p);
  const width = whites.length * WHITE_W;

  return (
    <svg class="piano" viewBox={`0 0 ${width + 2} ${WHITE_H + 24}`} role="img" aria-label={label}>
      {whites.map((key, i) => (
        <g key={key}>
          <rect
            x={1 + i * WHITE_W}
            y={1}
            width={WHITE_W}
            height={WHITE_H}
            class={pressed.has(key) ? 'white pressed' : 'white'}
          />
          {pressed.has(key) && (
            <text x={1 + i * WHITE_W + WHITE_W / 2} y={WHITE_H + 18} text-anchor="middle" class="note-label">
              {noteName(key, useFlats)}
            </text>
          )}
        </g>
      ))}
      {whites.map((key, i) => {
        const black = BLACK_AFTER_WHITE[key % 12];
        if (black === undefined) return null;
        const blackKey = key - (key % 12) + black;
        const x = 1 + (i + 1) * WHITE_W - BLACK_W / 2;
        return (
          <g key={blackKey}>
            <rect x={x} y={1} width={BLACK_W} height={BLACK_H} class={pressed.has(blackKey) ? 'black pressed' : 'black'} />
            {pressed.has(blackKey) && (
              <text x={x + BLACK_W / 2} y={WHITE_H + 18} text-anchor="middle" class="note-label">
                {noteName(blackKey, useFlats)}
              </text>
            )}
          </g>
        );
      })}
      {voicing.bassKey !== null && (
        <circle
          cx={keyCenter(voicing.bassKey)}
          cy={voicing.bassKey % 12 in BLACK_PITCHES ? BLACK_H - 12 : WHITE_H - 14}
          r={5}
          class="bass-dot"
        />
      )}
    </svg>
  );
}

const BLACK_PITCHES: Record<number, true> = { 1: true, 3: true, 6: true, 8: true, 10: true };

function keyCenter(key: number): number {
  const octave = Math.floor(key / 12);
  const pc = key % 12;
  const whiteIndex = (pc: number) => WHITE_PITCHES.indexOf(pc);
  if (pc in BLACK_PITCHES) return 1 + (octave * 7 + whiteIndex(pc - 1) + 1) * WHITE_W;
  return 1 + (octave * 7 + whiteIndex(pc)) * WHITE_W + WHITE_W / 2;
}
