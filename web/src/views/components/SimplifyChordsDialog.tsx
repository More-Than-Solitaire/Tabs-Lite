import { useState } from 'preact/hooks';
import { onProFeatureUsed } from '../../account/sponsorship';
import {
  applyCustomization,
  LEVEL_DESCRIPTIONS,
  LEVEL_EXAMPLES,
  LEVEL_NAMES,
  LEVEL_SHORT_NAMES,
  ORIGINAL_LEVEL,
  profileForLevel,
  QUALITIES,
  QUALITY_INFO,
  SUFFIX,
  withQuality,
  type ChordCustomization,
  type ChordQuality,
} from '../../model/chordSimplify';
import { displayChord } from '../../model/chord';
import type { Preferences } from '../../store/settings';
import { Modal } from './Modal';
import { ProBadge } from './ProBadge';
import { useLongPress } from './useLongPress';
import { proPromptShown } from '../../account/proMetrics';

/**
 * The label for the button that opens this dialog, like the app's: "Simplify" while chords are
 * shown as written, otherwise a couple of words saying how they're simplified.
 */
export function simplifyLabel(prefs: Preferences, isPlus: boolean, active: boolean): string {
  if (!active) return 'Simplify';
  if (prefs.simplifyCustom && isPlus) return 'Custom';
  return LEVEL_SHORT_NAMES[prefs.simplifyLevel] ?? 'Simplify';
}

/**
 * Pick how far chords are simplified, like the app's simplify chords sheet: a slider from majors
 * only to every chord as written, and (with Tabs Lite Pro) exactly which kinds of chord to keep.
 */
export function SimplifyChordsDialog({
  prefs,
  isPlus,
  onChange,
  onClose,
}: {
  prefs: Preferences;
  isPlus: boolean;
  onChange: (change: Partial<Preferences>) => void;
  onClose: () => void;
}) {
  // the slider shows its level as it's dragged; the level is saved when it's let go
  const [level, setLevel] = useState(prefs.simplifyLevel);
  /** The kind of chord being explained, after a long press on it */
  const [explained, setExplained] = useState<ChordQuality | null>(null);
  const longPress = useLongPress();
  const customization = prefs.chordCustomization;
  // without Pro, the chips show what the slider's level keeps, which is what applies
  const profile = isPlus ? applyCustomization(customization, profileForLevel(level)) : profileForLevel(level);
  const customize = (change: (c: ChordCustomization) => ChordCustomization) => {
    if (!isPlus) return;
    onChange({ chordCustomization: change(customization) });
    void onProFeatureUsed('simplify');
  };

  return (
    <>
      <Modal title="Simplify chords" class="clear-sheet" onClose={onClose}>
        <div class="simplify-dialog stack">
          <label>
            <strong>{LEVEL_NAMES[level]}</strong>
            <input
              type="range"
              min={0}
              max={ORIGINAL_LEVEL}
              step={1}
              value={level}
              onInput={(e) => setLevel(Number(e.currentTarget.value))}
              onChange={(e) => onChange({ simplifyLevel: Number(e.currentTarget.value) })}
            />
          </label>
          <div class="simplify-stops" role="group" aria-label="Levels">
            {[...LEVEL_EXAMPLES.map((chord, i) => (i ? '+ ' : '') + displayChord(chord, prefs.chordNotation)), 'All'].map((label, i) => (
              <button
                key={i}
                type="button"
                class="simplify-stop"
                aria-label={LEVEL_NAMES[i]}
                aria-pressed={i === level}
                onClick={() => {
                  setLevel(i);
                  onChange({ simplifyLevel: i });
                }}
              >
                {label}
              </button>
            ))}
          </div>
          <p class="hint">{LEVEL_DESCRIPTIONS[level]}</p>

          <label class="simplify-check">
            <input type="checkbox" checked={prefs.simplifyCustom} onChange={(e) => onChange({ simplifyCustom: e.currentTarget.checked })} />
            Customize <ProBadge isPro={isPlus} feature="simplify" />
          </label>

          {prefs.simplifyCustom && (
            <>
              <p class="hint">Pick the kinds of chord to keep, starting from the slider's level. Other chords become the closest kind you keep.</p>
              <div class="simplify-chips" role="group" aria-label="Chord kinds to keep">
                {QUALITIES.map((quality) => {
                  const kept = profile.kept.has(quality);
                  return (
                    <button
                      key={quality}
                      type="button"
                      aria-pressed={kept}
                      // not `disabled`, which would also take the long press that explains it
                      aria-disabled={!isPlus}
                      // every other kind of chord simplifies down to a major chord, so those are always kept
                      onClick={() => quality !== 'MAJOR' && customize((c) => withQuality(c, quality, !kept))}
                      {...longPress(() => setExplained(quality))}
                    >
                      C{SUFFIX[quality]}
                    </button>
                  );
                })}
              </div>
              <label class="simplify-check">
                <input
                  type="checkbox"
                  checked={profile.keepBass}
                  disabled={!isPlus}
                  onChange={(e) => customize((c) => ({ ...c, keepBass: e.currentTarget.checked }))}
                />
                Keep bass notes (D/F#)
              </label>
              <label class="simplify-check">
                <input
                  type="checkbox"
                  checked={!profile.removeRepeats}
                  disabled={!isPlus}
                  onChange={(e) => customize((c) => ({ ...c, keepRepeats: e.currentTarget.checked }))}
                />
                Keep repeated chords
              </label>
              {!isPlus && (
                <p class="hint">
                  Customizing needs <a href="/account" onClick={() => proPromptShown('simplify')}>Tabs Lite Pro</a>. Until then, the slider's level is used.
                </p>
              )}
            </>
          )}
        </div>
      </Modal>
      {explained && (
        <Modal title={`C${SUFFIX[explained]}`} onClose={() => setExplained(null)}>
          <h3>{QUALITY_INFO[explained].name}</h3>
          <p>{QUALITY_INFO[explained].description}</p>
          <p>
            <strong>{QUALITY_INFO[explained].commonness}</strong>
          </p>
        </Modal>
      )}
    </>
  );
}
