import { useLayoutEffect, useState } from 'preact/hooks';
import { useAccount } from '../../account/account';
import type { PhoneLayout } from '../../model/tabLayout';
import { isCurrentLink, isEditorPath, isMainPage, isTabPath, phoneLinks, REVIEW } from '../navigation';
import { ActionRow } from './ActionRow';
import { BackButton } from './BackButton';
import { openFeedback } from './Feedback';
import { Icon } from './Icon';
import { Modal } from './Modal';
import { NewResponseDot, NewResponsesLink } from './ReviewResponses';

/** Beside a page's heading on phones: the avatar on the main pages (when it isn't in the rail), and Back on the others. */
export function PhoneHeader({ path, layout }: { path: string; layout: PhoneLayout }) {
  if (isTabPath(path)) return null; // tabs have their own top bar
  if (!isMainPage(path)) {
    return (
      <header class="phone-header">
        <BackButton up={path.startsWith('/playlist/') ? '/playlists' : '/'} />
      </header>
    );
  }
  if (layout === 'rail') return null;
  return (
    <header class="phone-header">
      <AvatarButton />
    </header>
  );
}

/**
 * The phone's navigation, at the bottom of the screen or in a rail at the left. `data-nav` on the root element tells the
 * stylesheet which bars there are to leave room for.
 */
export function PhoneNav({ path, layout }: { path: string; layout: PhoneLayout }) {
  const { isPlus } = useAccount();
  const shown = !isTabPath(path) && !isEditorPath(path);
  const room = shown ? layout : isTabPath(path) && layout === 'bar' ? 'tab' : null;
  useLayoutEffect(() => {
    const { dataset } = document.documentElement;
    if (room) dataset.nav = room;
    return () => void delete dataset.nav;
  }, [room]);
  if (!shown) return null;
  return (
    <nav class={`phone-nav ${layout}`} aria-label="Main" data-move="fade">
      {layout === 'rail' && <AvatarButton />}
      {phoneLinks(isPlus).map(({ href, label, icon }) => (
        <a
          key={href}
          href={href}
          aria-current={isCurrentLink(href, path) ? 'page' : undefined}
          // the page it's on already: back to its top, like apps do
          onClick={() => path === href && window.scrollTo({ top: 0, behavior: 'smooth' })}
        >
          <span class="nav-pill">
            <Icon name={icon} />
          </span>
          {label}
        </a>
      ))}
    </nav>
  );
}

/** The signed-in account's initial, or a person, which opens a sheet with the account, the settings and the site's other pages. */
function AvatarButton() {
  const { user, isPlus, isModerator } = useAccount();
  const [open, setOpen] = useState(false);
  const name = user && (user.displayName || user.email);
  return (
    <>
      <button type="button" class="icon-button" aria-label="Account and settings" aria-haspopup="dialog" onClick={() => setOpen(true)}>
        <span class="avatar">
          {name ? [...name][0].toUpperCase() : <Icon name="person" />}
          <NewResponseDot />
        </span>
      </button>
      {open && (
        <Modal title="Account and settings" hideTitle onClose={() => setOpen(false)}>
          <NewResponsesLink />
          <div class="action-list">
            {user ? (
              <ActionRow icon="person" href="/account" detail={isPlus ? [name, 'Tabs Lite Pro'].filter(Boolean).join(' · ') : name}>
                Account
              </ActionRow>
            ) : (
              <ActionRow icon="person" href="/account" detail="Free. Rate tabs, and keep notes on them">
                Sign in or sign up
              </ActionRow>
            )}
            {isModerator && (
              <ActionRow icon={REVIEW.icon} href={REVIEW.href} detail="Tabs and fixes that need a person to decide">
                {REVIEW.label}
              </ActionRow>
            )}
            <ActionRow icon="settings" href="/settings">
              Settings
            </ActionRow>
            <ActionRow icon="edit" href="/create">
              Contribute a tab
            </ActionRow>
            <ActionRow
              icon="feedback"
              detail="Report a bug or suggest an idea"
              onClick={() => {
                setOpen(false);
                openFeedback();
              }}
            >
              Send feedback
            </ActionRow>
            <ActionRow icon="info" href="/about">
              About Tabs Lite
            </ActionRow>
          </div>
        </Modal>
      )}
    </>
  );
}
