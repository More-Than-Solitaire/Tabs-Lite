import type { ComponentChildren } from 'preact';
import { useEffect, useState } from 'preact/hooks';
import { useAccount } from '../../account/account';
import { inviteToTab, leaveTab, removeTabReader, ShareError, tabAccessList } from '../../account/sharing';
import type { Tab } from '../../data/tabs';
import { INVITE_LIFETIME_MS, isAuthor, type Access, type InviteTarget } from '../../model/sharing';
import { reportError } from '../../sentry';
import { Modal } from './Modal';

/** "Shared with 2 people" style text. */
export function peopleCount(n: number): string {
  return n === 1 ? '1 person' : `${n} people`;
}

/** The icon shown on tabs and playlists shared with specific people. */
export function MembersIcon({ count }: { count: number }) {
  if (count <= 0) return null;
  return (
    <span class="members-badge" title={`Shared with ${peopleCount(count)}`} aria-label={`Shared with ${peopleCount(count)}`}>
      <svg viewBox="0 -960 960 960" width="16" height="16" aria-hidden="true">
        <path
          fill="currentColor"
          d="M40-160v-112q0-34 17.5-62.5T104-378q62-31 126-46.5T360-440q66 0 130 15.5T616-378q29 15 46.5 43.5T680-272v112H40Zm720 0v-120q0-44-24.5-84.5T666-434q51 6 96 20.5t84 35.5q36 20 55 44.5t19 53.5v120H760ZM360-480q-66 0-113-47t-47-113q0-66 47-113t113-47q66 0 113 47t47 113q0 66-47 113t-113 47Zm400-160q0 66-47 113t-113 47q-11 0-28-2.5t-28-5.5q27-32 41.5-71t14.5-81q0-42-14.5-81T544-792q14-5 28-6.5t28-1.5q66 0 113 47t47 113Z"
        />
      </svg>
      {count}
    </span>
  );
}

/**
 * A link to copy or send: the address in a field, then `error` if there is one, then the Copy and
 * (where the browser can share) Send buttons, followed by `children`.
 */
export function CopyableLink({
  link,
  title,
  label,
  error,
  onError,
  disabled,
  children,
}: {
  link: string;
  /** What's being shared, for the share sheet */
  title: string;
  /** The field's accessible name */
  label: string;
  error: string | null;
  onError: (message: string) => void;
  disabled?: boolean;
  children?: ComponentChildren;
}) {
  const [copied, setCopied] = useState(false);
  const copy = async () => {
    try {
      await navigator.clipboard.writeText(link);
      setCopied(true);
    } catch {
      onError("Couldn't copy the link. Select it and copy it instead.");
    }
  };
  return (
    <>
      <p>
        <input class="share-link" type="text" readOnly value={link} onFocus={(e) => e.currentTarget.select()} aria-label={label} />
      </p>
      {error && <p class="status error">{error}</p>}
      <div class="actions">
        <button type="button" class="primary" onClick={copy} disabled={disabled}>
          {copied ? 'Copied' : 'Copy link'}
        </button>
        {typeof navigator.share === 'function' && (
          <button type="button" disabled={disabled} onClick={() => navigator.share({ title, url: link }).catch(() => undefined)}>
            Send link
          </button>
        )}
        {children}
      </div>
    </>
  );
}

const INVITE_LIFETIME_DAYS = INVITE_LIFETIME_MS / (24 * 60 * 60 * 1000);

/**
 * Making an invite link (Pro): a button, then the link to copy or send. Each press makes a new
 * link, which works for `INVITE_LIFETIME_MS`.
 */
export function InviteLink({ title, create, what }: { title: string; create: () => Promise<string>; what: InviteTarget }) {
  const account = useAccount();
  const [link, setLink] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');

  if (!account.isPlus) {
    return (
      <p class="hint">
        Inviting people is part of Tabs Lite Pro. <a href="/account">Get Pro</a>
      </p>
    );
  }

  const make = async () => {
    setBusy(true);
    setError('');
    try {
      setLink(await create());
    } catch (e) {
      if (!(e instanceof ShareError)) reportError(e, `${what}.invite`);
      setError(e instanceof Error ? e.message : String(e));
    } finally {
      setBusy(false);
    }
  };

  return (
    <div class="stack">
      <p>
        Anyone who opens an invite link in the next {INVITE_LIFETIME_DAYS} days and signs in can view this {what}. They can't change it. Send
        each link only to the people you mean to share with.
      </p>
      {link ? (
        // keyed, so a new link isn't marked as copied
        <CopyableLink key={link} link={link} title={title} label="Invite link" error={error} onError={setError}>
          <button type="button" disabled={busy} onClick={make}>
            New link
          </button>
        </CopyableLink>
      ) : (
        <>
          {error && <p class="status error">{error}</p>}
          <div class="actions">
            <button type="button" class="primary" disabled={busy} onClick={make}>
              {busy ? 'Creating…' : 'Create invite link'}
            </button>
          </div>
        </>
      )}
    </div>
  );
}

/** The people something is shared with, by the names they chose, each with a Remove button. */
export function PeopleWithAccess({
  load,
  remove,
  what,
  onChange,
}: {
  load: () => Promise<Access[]>;
  remove: (uid: string) => Promise<void>;
  what: InviteTarget;
  onChange?: (people: Access[]) => void;
}) {
  const [people, setPeople] = useState<Access[] | null>(null);
  const [error, setError] = useState('');
  const [removing, setRemoving] = useState<string | null>(null);

  const reload = () =>
    load().then(
      (list) => {
        setPeople(list);
        onChange?.(list);
      },
      (e) => {
        console.warn("Couldn't load who has access", e);
        setError("Couldn't load who has access. Check your connection and try again.");
      },
    );

  useEffect(() => {
    void reload();
  }, []);

  const removePerson = async (person: Access) => {
    if (!confirm(`Remove ${person.name || 'this person'}? They won't be able to open this ${what} any more.`)) return;
    setRemoving(person.uid);
    setError('');
    try {
      await remove(person.uid);
      await reload();
    } catch (e) {
      reportError(e, 'access.remove');
      setError("Couldn't remove them. Check your connection and try again.");
    } finally {
      setRemoving(null);
    }
  };

  return (
    <div class="stack">
      <h3>People with access</h3>
      {error && <p class="status error">{error}</p>}
      {people === null && !error && <p class="status">Loading…</p>}
      {people?.length === 0 && <p class="hint">Nobody yet. People appear here once they open an invite link.</p>}
      {people && people.length > 0 && (
        <ul class="people-list">
          {people.map((person) => (
            <li key={person.uid}>
              <span>
                <span class="name">{person.name || 'Someone'}</span>
                {person.playlist && <span class="hint"> · through a playlist</span>}
              </span>
              <button type="button" class="danger" disabled={removing !== null} onClick={() => void removePerson(person)}>
                {removing === person.uid ? 'Removing…' : 'Remove'}
              </button>
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}

/**
 * Sharing a private tab: invite links (Pro, for its author and anyone it's shared with), and for its
 * author, who has access. People it's shared with can leave.
 */
export function TabShareDialog({ tab, onClose, onChange }: { tab: Tab; onClose: () => void; onChange: (tab: Tab | null) => void }) {
  const account = useAccount();
  const uid = account.user?.uid;
  const author = isAuthor(tab, uid);
  const title = `${tab.songName} by ${tab.artistName}`;
  const [error, setError] = useState('');

  const leave = async () => {
    if (!confirm("Remove this tab from what's shared with you? You'll need a new invite to open it again.")) return;
    try {
      await leaveTab(tab);
      onChange(null);
      onClose();
    } catch (e) {
      reportError(e, 'access.remove');
      setError("Couldn't remove your access. Check your connection and try again.");
    }
  };

  return (
    <Modal title="Share private tab" onClose={onClose}>
      <div class="stack">
        <InviteLink title={title} what="tab" create={() => inviteToTab(tab)} />
        {author ? (
          <PeopleWithAccess
            what="tab"
            load={() => tabAccessList(tab)}
            remove={(reader) => removeTabReader(tab, reader)}
            onChange={(people) => onChange({ ...tab, readers: [tab.contributorUid, ...people.map((p) => p.uid)] })}
          />
        ) : (
          <div class="stack">
            <p class="hint">This tab was shared with you. Its author can see who has access.</p>
            {error && <p class="status error">{error}</p>}
            <div class="actions">
              <button type="button" class="danger" onClick={() => void leave()}>
                Remove my access
              </button>
            </div>
          </div>
        )}
      </div>
    </Modal>
  );
}
