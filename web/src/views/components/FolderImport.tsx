import { useEffect, useRef, useState } from 'preact/hooks';
import { useAccount } from '../../account/account';
import { folderImport } from '../../data/folderImport';
import { canPickFolder, failedText, foundText, resultText, type FolderImportState } from '../../model/folderImport';
import { TAB_FILE_ACCEPT } from '../../model/tabFile';
import { isTabPath } from '../../views/navigation';
import { runsAsApp } from '../../store/install';
import { useStore } from '../../store/state';
import { isIos } from '../links';
import { playlistUrl } from '../routes';
import { useLocalOnlyGuard } from './LocalOnly';
import { Modal } from './Modal';
import { SignInLink } from './SignInLink';
import { useWakeLock } from './useWakeLock';

/** Whether this browser can pick a folder, or else several files */
const picksFolder = canPickFolder(navigator.userAgent, isIos(), 'webkitdirectory' in HTMLInputElement.prototype);

/** What the button for it says */
export const FOLDER_IMPORT_LABEL = picksFolder ? 'Import a folder of tabs' : 'Import several tabs';
/** What it does, in smaller text */
export const FOLDER_IMPORT_DETAIL = 'Makes a playlist from your tab files';

const TITLE = picksFolder ? 'Import a folder' : 'Import several tabs';

/** The most names of files that failed that are listed */
const MAX_NAMES = 100;

let openPicker: (() => void) | null = null;

/** Asks for a folder of tab files (or several files) and imports them, or shows the import that's running. Call it straight from a tap, or the browser blocks the picker. */
export const importFolder = (): void => openPicker?.();

/**
 * Where importing a folder asks, shows its progress and says how it went. The app has one, so an import carries on over the site's
 * pages; `path` is the one that's open.
 */
export function FolderImport({ path }: { path: string }) {
  const state = useStore(folderImport.state);
  const { user } = useAccount();
  const [hidden, setHidden] = useState(false);
  const running = state.stage === 'running';

  // the next import's progress shows, whether or not this one's was hidden
  useEffect(() => {
    if (!running) setHidden(false);
  }, [running]);
  // phones stop the page when the screen turns off
  useWakeLock(running);
  useEffect(() => {
    if (!running) return;
    const warn = (event: BeforeUnloadEvent) => event.preventDefault();
    window.addEventListener('beforeunload', warn);
    return () => window.removeEventListener('beforeunload', warn);
  }, [running]);

  const startImport = () => {
    if (user) return void folderImport.start();
    folderImport.close();
    importFolder();
  };
  return (
    <>
      {/* a new one for each page, or its questions would stay open over the page a link in them leads to */}
      <Picker key={path} onShowProgress={() => setHidden(false)} />
      {/* an import that ends while a tab is being played says so once the tab is closed */}
      {state.stage !== 'idle' && !(running && hidden) && !isTabPath(path) && (
        <Modal title={TITLE} onClose={() => (folderImport.state.get().stage === 'running' ? setHidden(true) : folderImport.close())}>
          {state.stage === 'ready' && <Found state={state} onImport={startImport} />}
          {running && <Progress state={state} onHide={() => setHidden(true)} />}
          {state.stage === 'finished' && <Result state={state} />}
        </Modal>
      )}
    </>
  );
}

/** Asks for the files, or first to sign in, and says that playlists are only in this browser; `onShowProgress` is for a running import */
function Picker({ onShowProgress }: { onShowProgress: () => void }) {
  const { user, ready } = useAccount();
  const [askToSignIn, setAskToSignIn] = useState(false);
  const input = useRef<HTMLInputElement>(null);
  const localOnly = useLocalOnlyGuard();

  useEffect(() => {
    const open = () => {
      if (folderImport.state.get().stage === 'running') onShowProgress();
      else if (ready && !user) setAskToSignIn(true);
      else localOnly.guard(() => input.current?.click());
    };
    openPicker = open;
    return () => {
      if (openPicker === open) openPicker = null;
    };
  });

  return (
    <>
      <input
        ref={input}
        type="file"
        multiple
        hidden
        // @ts-expect-error not in the types, as it isn't part of the HTML standard
        webkitdirectory={picksFolder}
        // a folder's other files are counted as skipped
        accept={picksFolder ? undefined : `${TAB_FILE_ACCEPT},.tab,.chord`}
        onChange={(e) => {
          const files = [...(e.currentTarget.files ?? [])];
          // so picking the same folder again imports it again
          e.currentTarget.value = '';
          folderImport.choose(files);
        }}
      />
      {localOnly.dialog}
      {askToSignIn && !user && (
        <Modal title={TITLE} onClose={() => setAskToSignIn(false)}>
          <p>Sign in first. Imported tabs are saved to your account as private tabs, so only you can see them.</p>
          <div class="actions">
            <button type="button" onClick={() => setAskToSignIn(false)}>
              Cancel
            </button>
            <SignInLink class="button primary">Sign in</SignInLink>
          </div>
        </Modal>
      )}
    </>
  );
}

/** What was found in the folder and what importing it does, or that there's nothing to import */
function Found({ state, onImport }: { state: FolderImportState; onImport: () => void }) {
  return (
    <>
      <Paragraphs text={foundText(state)} />
      <div class="actions">
        <button type="button" onClick={folderImport.close}>
          {state.fileCount ? 'Cancel' : 'Close'}
        </button>
        {state.fileCount > 0 && (
          <button type="button" class="primary" onClick={onImport}>
            Import
          </button>
        )}
      </div>
    </>
  );
}

/** How far the import is, which the user can hide or stop */
function Progress({ state, onHide }: { state: FolderImportState; onHide: () => void }) {
  return (
    <>
      <progress class="import-progress" value={state.doneCount} max={state.fileCount} aria-label="Import progress" />
      <Paragraphs
        text={[
          state.isCancelled ? 'Stopping…' : `${state.doneCount} of ${state.fileCount} files`,
          runsAsApp() ? 'You can hide this and keep using the app.' : 'You can hide this and keep using the site, but don’t close it.',
        ]}
      />
      <div class="actions">
        <button type="button" disabled={state.isCancelled} onClick={folderImport.cancel}>
          Stop
        </button>
        <button type="button" class="primary" onClick={onHide}>
          Hide
        </button>
      </div>
    </>
  );
}

/** How the import went, with the playlist it made */
function Result({ state }: { state: FolderImportState }) {
  const { failedFiles, playlistId } = state;
  return (
    <>
      <Paragraphs text={[...resultText(state), ...(failedFiles.length ? [failedText(failedFiles.length)] : [])]} />
      {failedFiles.length > 0 && (
        <ul class="import-failed">
          {failedFiles.slice(0, MAX_NAMES).map((name, i) => (
            <li key={i}>{name}</li>
          ))}
          {failedFiles.length > MAX_NAMES && <li>…</li>}
        </ul>
      )}
      <div class="actions">
        <button type="button" onClick={folderImport.close}>
          Close
        </button>
        {playlistId && (
          <a class="button primary" href={playlistUrl(playlistId)} onClick={folderImport.close}>
            Open playlist
          </a>
        )}
      </div>
    </>
  );
}

/** Paragraphs of one message */
const Paragraphs = ({ text }: { text: string[] }) => (
  <div class="import-text">
    {text.map((paragraph) => (
      <p key={paragraph}>{paragraph}</p>
    ))}
  </div>
);
