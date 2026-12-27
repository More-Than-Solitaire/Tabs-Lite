import { useEffect, useRef, useState } from 'preact/hooks';
import { onProFeatureUsed } from '../../account/sponsorship';
import { fetchSongVersions, knownSongVersions } from '../../data/songs';
import { cacheListedTab } from '../../data/tabs';
import { isFavorite } from '../../model/playlists';
import { shortRating } from '../../model/rating';
import { isAuthor, isPrivate } from '../../model/sharing';
import { PENDING, REJECTED, type Tab } from '../../model/tab';
import { chordsInstrument, noOthersText, versionGroups } from '../../model/versions';
import { useBackToClose } from '../../router';
import { reportError } from '../../sentry';
import { useLibrary } from '../../store/library';
import { tabUrl } from '../routes';
import { capitalize, versionDetails } from '../text';
import { Icon, type IconName } from './Icon';
import { Modal } from './Modal';

/**
 * A button with the version of the tab shown, which lists the song's versions to switch to, in sections by kind
 * (Pro, like the app's): in a menu under it, or on phones a sheet.
 */
export function VersionPicker({ tab, uid, phone }: { tab: Tab; uid: string | null; phone: boolean }) {
  const [open, setOpen] = useState(false);
  const close = () => setOpen(false);
  const picker = useRef<HTMLDivElement>(null);
  const button = useRef<HTMLButtonElement>(null);
  const menuOpen = open && !phone;
  useBackToClose(menuOpen, close);
  useEffect(() => {
    if (!menuOpen) return;
    const onPointerDown = (event: PointerEvent) => {
      if (!picker.current?.contains(event.target as Node)) close();
    };
    const onKeyDown = (event: KeyboardEvent) => {
      if (event.key !== 'Escape') return;
      close();
      button.current?.focus();
    };
    document.addEventListener('pointerdown', onPointerDown);
    document.addEventListener('keydown', onKeyDown);
    return () => {
      document.removeEventListener('pointerdown', onPointerDown);
      document.removeEventListener('keydown', onKeyDown);
    };
  }, [menuOpen]);

  const list = <VersionOptions tab={tab} uid={uid} onClose={close} />;
  return (
    <div
      ref={picker}
      class="version-picker"
      // Safari doesn't focus a clicked button, so a click in the menu may move focus to nothing
      onFocusOut={(e) => menuOpen && e.relatedTarget && !picker.current?.contains(e.relatedTarget as Node) && close()}
    >
      <button
        ref={button}
        type="button"
        class="version-button"
        title="Other versions"
        aria-haspopup={phone ? 'dialog' : undefined}
        aria-expanded={phone ? undefined : open}
        onClick={() => setOpen(!open)}
      >
        Version {tab.version || 1}
        <Icon name="down" />
      </button>
      {menuOpen && <div class="version-menu">{list}</div>}
      {open && phone && (
        <Modal title="Versions" onClose={close}>
          {list}
        </Modal>
      )}
    </div>
  );
}

/** The versions to switch to, loaded when it's first shown, and a note when there aren't others. */
function VersionOptions({ tab, uid, onClose }: { tab: Tab; uid: string | null; onClose: () => void }) {
  const [versions, setVersions] = useState(() => knownSongVersions(tab.songId));
  const [failed, setFailed] = useState(false);
  /** Goes up to load the versions again after that failed */
  const [attempt, setAttempt] = useState(0);
  useEffect(() => {
    if (versions) return;
    let cancelled = false;
    setFailed(false);
    fetchSongVersions(tab.songId).then(
      (loaded) => !cancelled && setVersions(loaded),
      (e: unknown) => {
        reportError(e, 'song.versions', { song_id: tab.songId });
        if (!cancelled) setFailed(true);
      },
    );
    return () => {
      cancelled = true;
    };
  }, [tab.songId, attempt]);

  const groups = versionGroups(versions ?? [], tab);
  /** Null until they're loaded, as there may be others */
  const noOthers = versions && noOthersText(groups);
  return (
    <>
      {groups.map((group, i) => (
        <details key={group.kind} class="version-group" open={i === 0}>
          <summary>
            {group.kind}
            {versions && <span class="count">{group.versions.length}</span>}
            <Icon name="down" />
          </summary>
          <ul class="version-options">
            {group.versions.map((version) => (
              <li key={version.id}>
                {version.id === tab.id ? (
                  // not a link, which would leave the playlist the tab was opened from
                  <button type="button" class="version-option" aria-current="true" onClick={onClose}>
                    <VersionOption version={version} uid={uid} />
                  </button>
                ) : (
                  <a
                    class="version-option"
                    href={tabUrl(version.id)}
                    data-replace
                    onClick={() => {
                      cacheListedTab(version); // it's already downloaded, so opening it needn't read it again
                      void onProFeatureUsed();
                    }}
                  >
                    <VersionOption version={version} uid={uid} />
                  </a>
                )}
              </li>
            ))}
          </ul>
        </details>
      ))}
      {failed ? (
        <p class="status error" role="alert">
          Couldn't load the other versions.{' '}
          <button type="button" onClick={() => setAttempt((n) => n + 1)}>
            Try again
          </button>
        </p>
      ) : (
        !versions && (
          <p class="status" role="status">
            Loading versions…
          </p>
        )
      )}
      {noOthers && <p class="no-other-versions">{noOthers}</p>}
    </>
  );
}

/** What tells a version apart: its number and part, its capo, key and difficulty, its rating, and what the user has to do with it. */
function VersionOption({ version, uid }: { version: Tab; uid: string | null }) {
  const library = useLibrary();
  const details = versionDetails(version);
  const rating = isPrivate(version) ? null : shortRating(version.rating, version.votes);
  return (
    <>
      <span class="version-text">
        <span class="version-title">
          Version {version.version || 1}
          {version.part && ` · ${capitalize(version.part)}`}
          {chordsInstrument(version) && ` · ${chordsInstrument(version)}`}
          {isAuthor(version, uid) && <Mark icon="edit" label="Your tab" />}
          {isFavorite(library, version.id) && <Mark icon="heartFilled" label="In your favorites" />}
          {library.playlists.some((p) => p.entries.some((e) => e.tabId === version.id)) && <Mark icon="playlist" label="In a playlist" />}
        </span>
        {details && <small>{details}</small>}
      </span>
      {isPrivate(version) && <span class="private-badge">Private</span>}
      {version.status === PENDING && <span class="pending-badge">Waiting for review</span>}
      {version.status === REJECTED && <span class="pending-badge">Not approved</span>}
      {rating && <span class="version-rating">{rating}</span>}
    </>
  );
}

/** A small icon after a version's name, which `label` says to screen readers and on hover. */
function Mark({ icon, label }: { icon: IconName; label: string }) {
  return (
    <span class="version-mark" title={label}>
      <Icon name={icon} />
      <span class="visually-hidden">, {label}</span>
    </span>
  );
}
