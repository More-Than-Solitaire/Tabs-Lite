import { useEffect, useState } from 'preact/hooks';
import { useAccount } from '../account/account';
import { onProFeatureUsed } from '../account/sponsorship';
import { setReviewEmails, turnOffReviewNotifications, turnOnReviewNotifications, usePushStatus, useReviewEmails } from '../data/reviewNotifications';
import { chordChoice } from '../model/chordInstruments';
import { isIosBrowser } from '../model/install';
import { MAX_OTHER_TABS } from '../model/offline';
import { canPromptInstall, isInstalled, promptInstall } from '../store/install';
import { savedTabInfo } from '../store/offline';
import { usePreferences } from '../store/settings';
import { ChordInstrumentPicker } from './components/ChordInstrumentPicker';
import { FeedbackButton } from './components/Feedback';
import { ExportBackupDialog } from './components/BackupDialogs';
import { confirmClearHistory, setKeepPlayHistory } from './components/playHistoryDialogs';
import { IosInstallSteps } from './components/InstallOffer';
import { ProBadge } from './components/ProBadge';
import { sayHowOptInWent } from './components/reviewNotificationMessages';
import { showSnackbar } from './components/Snackbar';
import { Switch } from './components/Switch';
import { canListen, chooseAutoscrollMode } from './components/useSmartScroll';
import { inThisPlace } from './text';
import { useTitle } from './components/useTitle';
import { PLAY_STORE_URL, SOURCE_CODE_URL, SUPPORT_EMAIL } from './links';

export function SettingsPage() {
  const [prefs, set] = usePreferences();
  const { isPlus } = useAccount();
  const [exporting, setExporting] = useState(false);
  useTitle('Settings');

  return (
    <>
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
              ['modern', 'Modern (easier to read; tablature stays monospace)'],
              ['monospace', 'Monospace (columns line up)'],
            ]}
            onChange={(fontStyle) => set({ fontStyle })}
          />
        </fieldset>
        <fieldset>
          <legend>Tab spacing</legend>
          <Choice
            name="spacing"
            value={prefs.compactSpacing ? 'compact' : 'normal'}
            options={[
              ['normal', 'Normal'],
              ['compact', 'Compact (fits more of a song on the screen)'],
            ]}
            onChange={(spacing) => set({ compactSpacing: spacing === 'compact' })}
          />
        </fieldset>
        <fieldset>
          <legend>
            Page turner and keyboard <ProBadge isPro={isPlus} feature="page_turner" />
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
              ['off', 'Off'],
            ]}
            onChange={(pageTurnerMode) => {
              set({ pageTurnerMode });
              void onProFeatureUsed('page_turner');
            }}
          />
        </fieldset>
        <fieldset>
          <legend>Chords</legend>
          <label class="setting-row">
            <span>Use flats (B♭) instead of sharps (A♯)</span>
            <Switch checked={prefs.useFlats} onChange={(useFlats) => set({ useFlats })} />
          </label>
          <label class="setting-row">
            <span>Pin the chord diagrams to the top while scrolling in portrait</span>
            <Switch checked={prefs.pinChords} onChange={(pinChords) => set({ pinChords })} />
          </label>
          <label class="setting-row">
            <span>Pin the chord diagrams beside the tab in landscape</span>
            <Switch checked={prefs.pinChordsLandscape} onChange={(pinChordsLandscape) => set({ pinChordsLandscape })} />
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
        <fieldset>
          <legend>Play history</legend>
          <label class="setting-row">
            <span>Keep play history</span>
            <Switch checked={prefs.keepPlayHistory} onChange={setKeepPlayHistory} />
          </label>
          <p class="hint">Remember which songs you open and play, so you can find them again. Your history stays {inThisPlace()}.</p>
          <button type="button" onClick={() => void confirmClearHistory()}>
            Clear play history
          </button>
        </fieldset>
        <SmartScrollSetting />
        <ReviewSettings />
        <InstallSettings isPlus={isPlus} />
        <OfflineSettings />
        <fieldset>
          <legend>Backup</legend>
          <p class="hint">Favorites, playlists, tags, saved searches and settings are stored {inThisPlace()}. Export them to keep a copy or move them to the app.</p>
          <button type="button" onClick={() => setExporting(true)}>
            Export backup
          </button>
          <a href="/playlists">Import…</a>
        </fieldset>
        <fieldset>
          <legend>About</legend>
          <p>
            Tabs Lite is a free, open source guitar tab app with over a million songs, built for speed and simplicity, with no ads. It's
            run by More Than Solitaire, Inc, a 501(c)(3) nonprofit dedicated to software learning.
          </p>
          <p>
            Questions or problems? <FeedbackButton class="link-button" /> or email <a href={`mailto:${SUPPORT_EMAIL}`}>{SUPPORT_EMAIL}</a>.
          </p>
          {/* phones don't show the footer, so everything it links to is here or on the home page */}
          <p class="about-links">
            <a href="/about">About Tabs Lite</a>{' '}
            ·{' '}
            <a href="/create">Contribute</a>{' '}
            ·{' '}
            <a href={SOURCE_CODE_URL} target="_blank" rel="noopener noreferrer">
              Source code
            </a>{' '}
            ·{' '}
            <a href="/Privacy">Privacy policy</a>{' '}
            ·{' '}
            <a href="/terms">Terms of use</a>{' '}
            ·{' '}
            <a href="/dmca">Copyright</a>{' '}
            ·{' '}
            <a href={PLAY_STORE_URL} target="_blank" rel="noopener noreferrer">
              Android app
            </a>{' '}
            ·{' '}
            <a href="/Acknowledgements">Acknowledgements</a>{' '}
            ·{' '}
            <a href="/delete-account/">Delete your account</a>
          </p>
        </fieldset>
      </section>
      {/* outside the section, whose styles for labels aren't meant for the dialog */}
      {exporting && <ExportBackupDialog onClose={() => setExporting(false)} />}
    </>
  );
}

/** Smart Scroll: autoscroll follows the chords being played. A beta that needs an account. Nothing where the browser can't listen. */
function SmartScrollSetting() {
  const [{ autoscrollMode }] = usePreferences();
  const { user } = useAccount();
  const [, setAnswers] = useState(0);
  if (!canListen()) return null;
  return (
    <fieldset>
      <legend>Autoscroll</legend>
      <label class="setting-row">
        <span>
          Smart Scroll <span class="beta-badge">Beta</span>
        </span>
        <Switch
          checked={user !== null && autoscrollMode === 'FollowChords'}
          onChange={(on) =>
            // the switch moved with the tap, and goes back only if this renders again
            void chooseAutoscrollMode(on ? 'FollowChords' : 'Timed', user !== null).then(() => setAnswers((n) => n + 1))
          }
        />
      </label>
      <p class="hint">Autoscroll follows the chords you play. It’s still in progress, so it may lose your place.</p>
    </fieldset>
  );
}

/** How the user hears what moderators answered about their tabs and fixes. Nothing while signed out, as only accounts submit any. */
function ReviewSettings() {
  const { user } = useAccount();
  const push = usePushStatus();
  const emails = useReviewEmails();
  const [, setAnswers] = useState(0);
  if (!user || (push === 'unsupported' && !user.email)) return null;
  const changePush = (on: boolean) => {
    if (on)
      void turnOnReviewNotifications().then((outcome) => {
        sayHowOptInWent(outcome);
        // the switch moved with the tap, and goes back only if this renders again
        setAnswers((n) => n + 1);
      });
    else turnOffReviewNotifications();
  };
  const changeEmails = (on: boolean) => {
    setReviewEmails(on).catch(() => showSnackbar('Couldn’t save that. Check your connection and try again.'));
  };
  return (
    <fieldset>
      <legend>Reviews</legend>
      <p class="hint">Hear what moderators decide about the tabs and fixes you submit.</p>
      {push !== 'unsupported' && (
        <label class="setting-row">
          <span>Review notifications {inThisPlace()}</span>
          <Switch checked={push === 'on'} disabled={push === 'blocked'} onChange={changePush} />
        </label>
      )}
      {push === 'blocked' && <p class="hint">Notifications from this site are blocked. Allow them in your browser’s settings to turn this on.</p>}
      {user.email && (
        <label class="setting-row">
          <span>Review emails</span>
          <Switch checked={emails === true} disabled={typeof emails !== 'boolean'} onChange={changeEmails} />
        </label>
      )}
      {user.email && emails === 'failed' && <p class="hint">Couldn’t load whether you get emails. Check your connection.</p>}
    </fieldset>
  );
}

/** Installing the site as an app, for whoever dismissed the offer to or never saw it. Nothing where it's installed or can't be. */
function InstallSettings({ isPlus }: { isPlus: boolean }) {
  const [asked, setAsked] = useState(false);
  if (isInstalled() || asked) return null;
  const canPrompt = canPromptInstall();
  if (!canPrompt && !isIosBrowser(navigator.userAgent, navigator.maxTouchPoints)) return null;
  return (
    <fieldset>
      <legend>Install</legend>
      {canPrompt ? (
        <button
          type="button"
          onClick={() => {
            // the browser's dialog can only be shown once
            setAsked(true);
            void promptInstall().catch(() => {});
          }}
        >
          Install Tabs Lite
        </button>
      ) : (
        <p>
          <IosInstallSteps isPlus={isPlus} />
        </p>
      )}
    </fieldset>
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
        Tabs in your favorites, playlists and tags are saved on this device so they open without a connection, along with chord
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
            {/* the only options that need Pro are the page turner's */}
            {isLocked && <ProBadge isPro={false} feature="page_turner" />}
          </label>
        );
      })}
    </>
  );
}
