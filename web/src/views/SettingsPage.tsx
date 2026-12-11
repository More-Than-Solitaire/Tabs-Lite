import { useEffect, useState } from 'preact/hooks';
import { useAccount } from '../account/account';
import { chordChoice } from '../model/chordInstruments';
import { MAX_OTHER_TABS } from '../model/offline';
import { savedTabInfo } from '../store/offline';
import { loadPreferences, updatePreferences, type Preferences } from '../store/settings';
import { ChordInstrumentPicker } from './components/ChordInstrumentPicker';
import { ProBadge } from './components/ProBadge';
import { exportLibrary } from './PlaylistsPage';

export function SettingsPage() {
  const [prefs, setPrefs] = useState<Preferences>(loadPreferences);
  const { isPlus } = useAccount();
  useEffect(() => {
    document.title = 'Settings · Tabs Lite';
  }, []);
  const set = (change: Partial<Preferences>) => setPrefs(updatePreferences(change));

  return (
    <section class="settings">
      <h1>Settings</h1>
      <fieldset>
        <legend>Theme</legend>
        <Choice
          name="theme"
          value={prefs.theme}
          options={[
            ['system', 'System default'],
            ['light', 'Light'],
            ['dark', 'Dark'],
          ]}
          onChange={(theme) => set({ theme })}
        />
      </fieldset>
      <fieldset>
        <legend>Tab font</legend>
        <Choice
          name="font"
          value={prefs.fontStyle}
          options={[
            ['mono', 'Monospace (columns line up)'],
            ['modern', 'Modern (easier to read; tablature stays monospace)'],
          ]}
          onChange={(fontStyle) => set({ fontStyle })}
        />
      </fieldset>
      <fieldset>
        <legend>Tab columns</legend>
        <p class="hint">On tablets and large screens, tabs can be laid out like a songbook: pages as tall as the screen, in two columns.</p>
        <Choice
          name="tabColumns"
          value={prefs.tabColumns}
          options={[
            ['auto', 'Auto (two columns on large screens in landscape)'],
            ['one', 'One column'],
            ['two', 'Two columns (on screens wider than a phone)'],
          ]}
          onChange={(tabColumns) => set({ tabColumns })}
        />
      </fieldset>
      <fieldset>
        <legend>
          Page turner and keyboard <ProBadge isPro={isPlus} />
        </legend>
        <p class="hint">What Page Down, Space and the arrow keys do in a tab. Most Bluetooth page-turner pedals send these keys.</p>
        <Choice
          name="pageTurner"
          // without Pro it's off, and the other modes are shown marked Pro but can't be chosen
          value={isPlus ? prefs.pageTurnerMode : 'off'}
          locked={(mode) => !isPlus && mode !== 'off'}
          options={[
            ['autoscroll', 'Start and stop autoscroll, adjust speed'],
            ['pageDown', 'Scroll a screen at a time'],
            ['lineDown', 'Scroll a few lines at a time'],
            ['off', 'Browser default'],
          ]}
          onChange={(pageTurnerMode) => set({ pageTurnerMode })}
        />
      </fieldset>
      <fieldset>
        <legend>Chords</legend>
        <label class="check">
          <input type="checkbox" checked={prefs.useFlats} onChange={(e) => set({ useFlats: e.currentTarget.checked })} /> Use flats
          (B♭) instead of sharps (A♯)
        </label>
        <label class="check">
          <input type="checkbox" checked={prefs.pinChords} onChange={(e) => set({ pinChords: e.currentTarget.checked })} /> Pin the
          chord diagrams to the top while scrolling
        </label>
        <div class="chord-instrument-setting">
          <span>Chord diagrams for</span>
          <ChordInstrumentPicker choice={chordChoice(prefs, isPlus)} isPlus={isPlus} chordTunings={prefs.chordTunings} onChange={set} />
        </div>
      </fieldset>
      <fieldset>
        <legend>Chord names</legend>
        <p class="hint">How chords and notes are named in tabs, chord diagrams and the tuner.</p>
        <Choice
          name="chordNotation"
          value={prefs.chordNotation}
          options={[
            ['english', 'English (C D E F G A B)'],
            ['german', 'German (C D E F G A H)'],
            ['solfege', 'Do Re Mi (Do Re Mi Fa Sol La Si)'],
          ]}
          onChange={(chordNotation) => set({ chordNotation })}
        />
      </fieldset>
      <OfflineSettings />
      <fieldset>
        <legend>Backup</legend>
        <p class="hint">Favorites and playlists are stored in this browser. Export them to keep a copy or move them to the app.</p>
        <button type="button" onClick={exportLibrary}>
          Export playlists
        </button>{' '}
        <a href="/playlists">Import…</a>
      </fieldset>
      <fieldset>
        <legend>About</legend>
        <p>
          Tabs Lite is a free, open source guitar tab app with over a million songs, built for speed and simplicity, with no ads. It's
          run by More Than Solitaire, Inc, a 501(c)(3) nonprofit dedicated to software learning.
        </p>
        <p>
          Questions or problems? Email <a href="mailto:support@tabslite.com">support@tabslite.com</a>.
        </p>
        <p>
          <a href="https://github.com/More-Than-Solitaire/Tabs-Lite" target="_blank" rel="noopener noreferrer">
            Source code
          </a>{' '}
          ·{' '}
          <a href="/Privacy">Privacy policy</a>{' '}
          ·{' '}
          <a href="https://play.google.com/store/apps/details?id=com.gbros.tabslite" target="_blank" rel="noopener noreferrer">
            Android app
          </a>{' '}
          ·{' '}
          <a href="/Acknowledgements">Acknowledgements</a>{' '}
          ·{' '}
          <a href="/delete-account/">Delete your account</a>
        </p>
      </fieldset>
    </section>
  );
}

function OfflineSettings() {
  const [saved, setSaved] = useState<number | null>(null);
  useEffect(() => {
    savedTabInfo().then((info) => setSaved(info.length));
  }, []);
  return (
    <fieldset>
      <legend>Offline</legend>
      <p>
        Tabs in your favorites and playlists are saved on this device so they open without a connection, along with chord
        diagrams for your instrument and the last {MAX_OTHER_TABS} other tabs you opened.
      </p>
      {saved !== null && <p>{saved === 1 ? '1 tab is' : `${saved} tabs are`} saved on this device.</p>}
    </fieldset>
  );
}

function Choice<T extends string>({
  name,
  value,
  options,
  onChange,
  locked,
}: {
  name: string;
  value: T;
  options: [T, string][];
  onChange: (value: T) => void;
  /** Options that need Pro: marked with the Pro badge and disabled */
  locked?: (value: T) => boolean;
}) {
  return (
    <>
      {options.map(([v, label]) => {
        const isLocked = locked?.(v) ?? false;
        return (
          <label key={v} class={isLocked ? 'check locked' : 'check'}>
            <input type="radio" name={name} value={v} checked={value === v} disabled={isLocked} onChange={() => onChange(v)} /> {label}
            {isLocked && <ProBadge isPro={false} />}
          </label>
        );
      })}
    </>
  );
}
