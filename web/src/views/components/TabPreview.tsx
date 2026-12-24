import { useMemo, useState } from 'preact/hooks';
import { useAccount } from '../../account/account';
import { chordChoice } from '../../model/chordInstruments';
import { parseTabContent } from '../../model/tabContent';
import { usePreferences } from '../../store/settings';
import { ChordDialog } from './ChordDialog';
import { TabContentBlocks } from './TabContentBlocks';

/** The tab as the tab page will show it. Chords open their diagrams. */
export function TabPreview({ content }: { content: string }) {
  const parsed = useMemo(() => parseTabContent(content), [content]);
  const [prefs, updatePrefs] = usePreferences();
  const [openChord, setOpenChord] = useState<string | null>(null);
  const { isPlus } = useAccount();
  if (parsed.blocks.length === 0) return <p class="status">Nothing to preview yet.</p>;
  return (
    <>
      <TabContentBlocks class="preview" blocks={parsed.blocks} onChord={setOpenChord} />
      {openChord && (
        <ChordDialog
          chord={openChord}
          choice={chordChoice(prefs, isPlus)}
          chordTunings={prefs.chordTunings}
          isPlus={isPlus}
          useFlats={prefs.useFlats}
          onChoiceChange={updatePrefs}
          onClose={() => setOpenChord(null)}
        />
      )}
    </>
  );
}
