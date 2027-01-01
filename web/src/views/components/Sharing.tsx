import type { ComponentChildren } from 'preact';
import { useEffect, useState } from 'preact/hooks';
import { useAccount } from '../../account/account';
import { cancelInviteLinks, hasLiveInvites, inviteToTab, leaveTab, removeTabReader, ShareError, tabAccessList } from '../../account/sharing';
import type { Tab } from '../../data/tabs';
import { INVITE_LIFETIME_MS, sharingRole, type Access, type InviteTarget } from '../../model/sharing';
import { reportError } from '../../sentry';
import { askToConfirm } from './ConfirmDialog';
import { Modal } from './Modal';
import { proPromptShown } from '../../account/proMetrics';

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

  const offersPro = account.plusKnown && !account.isPlus;
  useEffect(() => {
    if (offersPro) proPromptShown('invite');
  }, [offersPro]);

  if (!account.isPlus && !account.plusKnown) return <p class="status">Loading…</p>;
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

/**
 * Asks before removing someone. If invite links still work, they could use one to come back, so
 * removing them can also cancel those links, (with Pro) replace them with a new one, shown here, or
 * keep them. The app's `RemovePersonDialog` offers the same.
 */
function RemovePersonDialog({
  person,
  what,
  id,
  title,
  remove,
  invite,
  onRemoved,
  onLinksCancelled,
  onClose,
}: {
  person: Access;
  what: InviteTarget;
  /** The tab's or playlist's ID */
  id: string;
  title: string;
  remove: (uid: string) => Promise<void>;
  /** Makes a new invite link */
  invite: () => Promise<string>;
  onRemoved: () => void;
  onLinksCancelled: () => void;
  onClose: () => void;
}) {
  const { isPlus } = useAccount();
  const name = person.name || 'this person';
  /** Whether there are invite links that still work, or null until that's known */
  const [hasLinks, setHasLinks] = useState<boolean | null>(null);
  const [busy, setBusy] = useState(false);
  const [removed, setRemoved] = useState(false);
  /** Whether removing them cancelled the invite links */
  const [linksCancelled, setLinksCancelled] = useState(false);
  const [newLink, setNewLink] = useState<string | null>(null);
  const [error, setError] = useState('');

  useEffect(() => {
    hasLiveInvites(what, id).then(setHasLinks, (e) => {
      reportError(e, 'access.check_invites');
      setError("Couldn't check for invite links. Check your connection, then close this and try again.");
    });
  }, []);

  /** Removes them, cancelling the invite links unless `keepLinks`, then makes a new link if `makeNewLink` */
  const run = async (makeNewLink: boolean, keepLinks = false) => {
    setBusy(true);
    setError('');
    let isRemoved = removed;
    try {
      if (!isRemoved) {
        // the links first: if removing fails after this, they can't come back once it's tried again
        if (hasLinks && !keepLinks) {
          await cancelInviteLinks(what, id);
          setLinksCancelled(true);
          onLinksCancelled();
        }
        await remove(person.uid);
        isRemoved = true;
        setRemoved(true);
        onRemoved();
      }
      if (makeNewLink) setNewLink(await invite());
      else onClose();
    } catch (e) {
      if (!(e instanceof ShareError)) reportError(e, 'access.remove');
      setError(isRemoved ? (e instanceof ShareError ? e.message : "Couldn't create the link. Try again.") : "Couldn't remove them. Check your connection and try again.");
    } finally {
      setBusy(false);
    }
  };

  if (removed) {
    return (
      <Modal title={`Removed ${name}`} onClose={onClose}>
        <div class="stack">
          <p>
            {linksCancelled ? "The old invite links don't work any more." : ''}
            {newLink && ' Send this one only to the people you still want to invite.'}
          </p>
          {newLink ? (
            <CopyableLink link={newLink} title={title} label="New invite link" error={error} onError={setError}>
              <button type="button" onClick={onClose}>
                Done
              </button>
            </CopyableLink>
          ) : (
            <>
              {error && <p class="status error">{error}</p>}
              <div class="actions">
                <button type="button" onClick={onClose}>
                  Close
                </button>
                <button type="button" class="primary" disabled={busy} onClick={() => void run(true)}>
                  {busy ? 'Creating…' : 'Create invite link'}
                </button>
              </div>
            </>
          )}
        </div>
      </Modal>
    );
  }

  return (
    <Modal title={`Remove ${name}?`} onClose={onClose}>
      <div class="stack">
        <p>They won't be able to open this {what} any more.</p>
        {person.playlist && <p>They got this tab through a playlist. Remove them from the playlist too, or they can open it from there again.</p>}
        {hasLinks && (
          <p>
            Invite links you shared still work, so they could use one to come back. You can cancel those links for everyone who hasn't joined
            yet{isPlus ? ', and make a new one to send instead' : ''}, or keep them.
          </p>
        )}
        {hasLinks === null && !error && <p class="status">Checking for invite links…</p>}
        {error && <p class="status error">{error}</p>}
        <div class="actions">
          <button type="button" disabled={busy} onClick={onClose}>
            Go back
          </button>
          {hasLinks && isPlus && (
            <button type="button" disabled={busy} onClick={() => void run(true)}>
              Remove and make a new link
            </button>
          )}
          {hasLinks && (
            <button type="button" disabled={busy} onClick={() => void run(false, true)}>
              Remove and keep links
            </button>
          )}
          {hasLinks !== null && (
            <button type="button" class="danger" disabled={busy} onClick={() => void run(false)}>
              {busy ? 'Removing…' : hasLinks ? 'Remove and cancel links' : 'Remove'}
            </button>
          )}
        </div>
      </div>
    </Modal>
  );
}

/** The people something is shared with, by the names they chose, each with a Remove button. */
export function PeopleWithAccess({
  load,
  remove,
  invite,
  what,
  id,
  title,
  onChange,
  onLinksCancelled,
}: {
  load: () => Promise<Access[]>;
  remove: (uid: string) => Promise<void>;
  /** Makes a new invite link, to replace the ones cancelled when someone is removed */
  invite: () => Promise<string>;
  what: InviteTarget;
  /** The tab's or playlist's ID */
  id: string;
  title: string;
  onChange?: (people: Access[]) => void;
  /** Called when removing someone cancelled the invite links */
  onLinksCancelled: () => void;
}) {
  const [people, setPeople] = useState<Access[] | null>(null);
  const [error, setError] = useState('');
  const [removing, setRemoving] = useState<Access | null>(null);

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
              <button type="button" class="danger" onClick={() => setRemoving(person)}>
                Remove
              </button>
            </li>
          ))}
        </ul>
      )}
      {removing && (
        <RemovePersonDialog
          person={removing}
          what={what}
          id={id}
          title={title}
          remove={remove}
          invite={invite}
          onRemoved={() => void reload()}
          onLinksCancelled={onLinksCancelled}
          onClose={() => setRemoving(null)}
        />
      )}
    </div>
  );
}

/**
 * Sharing a private tab: invite links (Pro, for its author and anyone it's shared with), and for its
 * author with Pro, who has access. People it's shared with can leave.
 */
export function TabShareDialog({ tab, onClose, onChange }: { tab: Tab; onClose: () => void; onChange: (tab: Tab | null) => void }) {
  const account = useAccount();
  const role = sharingRole(tab, account.user?.uid);
  const title = `${tab.songName} by ${tab.artistName}`;
  const [error, setError] = useState('');
  /** How often the invite links were cancelled, so a cancelled link isn't still shown */
  const [cancelled, setCancelled] = useState(0);

  const leave = async () => {
    const sure = await askToConfirm({
      title: 'Remove your access?',
      text: "The tab won't be shared with you any more. You'll need a new invite to open it again.",
      action: 'Remove my access',
      danger: true,
    });
    if (!sure) return;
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
        <InviteLink key={cancelled} title={title} what="tab" create={() => inviteToTab(tab)} />
        {/* without Pro nobody else has access: sharing is paused until the author has it again */}
        {role === 'author' && account.isPlus && (
          <PeopleWithAccess
            what="tab"
            id={tab.id}
            title={title}
            invite={() => inviteToTab(tab)}
            onLinksCancelled={() => setCancelled((n) => n + 1)}
            load={() => tabAccessList(tab)}
            remove={(reader) => removeTabReader(tab, reader)}
            onChange={(people) => onChange({ ...tab, readers: [tab.contributorUid, ...people.map((p) => p.uid)] })}
          />
        )}
        {role === 'reader' && (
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
