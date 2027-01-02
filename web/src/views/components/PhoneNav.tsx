import type { ComponentChildren } from 'preact';
import { useEffect, useLayoutEffect, useRef, useState } from 'preact/hooks';
import { useAccount } from '../../account/account';
import type { AppLayout } from './usePhone';
import { openSection } from '../../router';
import { isCurrentLink, isEditorPath, isMainPage, isTabPath, phoneLinks, REVIEW, upFrom } from '../navigation';
import { ActionRow } from './ActionRow';
import { BackButton } from './BackButton';
import { openFeedback } from './Feedback';
import { FOLDER_IMPORT_DETAIL, FOLDER_IMPORT_LABEL, importFolder } from './FolderImport';
import { Icon } from './Icon';
import { Modal } from './Modal';
import { TITLE_SUFFIX } from './usePageChange';
import { useDrafts } from '../../store/tabDrafts';
import { DRAFTS_PATH } from '../routes';
import { NewResponseDot, NewResponsesLink } from './ReviewResponses';

/** How far a page has to be scrolled for its title to show in the bar, in px */
const TITLE_FROM_PX = 8;

/**
 * What stays at the top of a page as it scrolls: `children`, its button, and once the page's heading has started to
 * scroll away, a bar with the heading's text, or on the home page with its search field.
 */
function TopBar({ children }: { children?: ComponentChildren }) {
  const header = useRef<HTMLElement>(null);
  const [title, setTitle] = useState('');
  const [scrolled, setScrolled] = useState(false);
  useEffect(() => {
    const update = () => {
      const main = document.querySelector('main');
      if (!header.current || !main) return;
      // it sticks where the page has moved from
      const isScrolled = header.current.getBoundingClientRect().top - main.getBoundingClientRect().top > TITLE_FROM_PX;
      setScrolled(isScrolled);
      if (!isScrolled) return;
      // the home page's search field stays in the bar, where a title would show around it
      const searchStays = main.querySelector('.hero.compact [data-search-field]') !== null;
      // read each time, as a page can learn its name late, and some have no heading
      setTitle(searchStays ? '' : main.querySelector('h1')?.textContent || document.title.replace(TITLE_SUFFIX, ''));
    };
    update();
    window.addEventListener('scroll', update, { passive: true });
    // what's above the page can come and go, and the page load, without a scroll
    const observer = new ResizeObserver(update);
    observer.observe(document.body);
    return () => {
      window.removeEventListener('scroll', update);
      observer.disconnect();
    };
  }, []);
  return (
    <header class="phone-header" ref={header}>
      {/* the heading itself is still in the page for screen readers */}
      <div class={scrolled ? 'phone-title shown' : 'phone-title'} aria-hidden="true">
        <span>{title}</span>
      </div>
      {children}
    </header>
  );
}

/** Beside a page's heading on phones: the avatar on the main pages (when it isn't in the rail), and Back on the others. */
export function PhoneHeader({ path, layout }: { path: string; layout: AppLayout }) {
  if (isTabPath(path)) return null; // tabs have their own top bar
  if (layout === 'tablet') return <TopBar />; // Back and the avatar are in its navigation
  if (!isMainPage(path)) {
    return (
      <TopBar>
        <BackButton up={upFrom(path)} />
      </TopBar>
    );
  }
  if (layout === 'rail') return null;
  return (
    <TopBar>
      <AvatarButton />
    </TopBar>
  );
}

/**
 * The app-like layouts' navigation, at the bottom of the screen or in a rail at the left, which on tablets is always there
 * and has Back too. `data-nav` on the root element tells the
 * stylesheet which bars there are to leave room for.
 */
export function PhoneNav({ path, layout }: { path: string; layout: AppLayout }) {
  const { isPlus } = useAccount();
  const tablet = layout === 'tablet';
  const shown = tablet || (!isTabPath(path) && !isEditorPath(path));
  const room = shown ? layout : isTabPath(path) && layout === 'bar' ? 'tab' : null;
  useLayoutEffect(() => {
    const { dataset } = document.documentElement;
    if (room) dataset.nav = room;
    return () => void delete dataset.nav;
  }, [room]);
  if (!shown) return null;
  return (
    <nav class={`phone-nav ${layout}`} aria-label="Main" data-move="fade">
      {tablet && <div class="nav-back">{!isMainPage(path) && <BackButton key={path} up={upFrom(path)} />}</div>}
      {layout === 'rail' && <AvatarButton />}
      {phoneLinks(isPlus).map(({ href, label, icon }) => (
        <a
          key={href}
          href={href}
          aria-current={isCurrentLink(href, path) ? 'page' : undefined}
          onClick={(event) => {
            event.preventDefault();
            if (path !== href) openSection(href);
            // the page it's on already: back to its top, like apps do, and from there to typing a search
            else if (window.scrollY > 0) window.scrollTo({ top: 0, behavior: 'smooth' });
            else document.querySelector<HTMLElement>('main [data-search-field]')?.focus();
          }}
        >
          <span class="nav-pill">
            <Icon name={icon} />
          </span>
          {label}
        </a>
      ))}
      {tablet && <AvatarButton />}
    </nav>
  );
}

/** The signed-in account's initial, or a person, which opens a sheet with the account, the settings and the site's other pages. */
function AvatarButton() {
  const { user, isPlus, isAdmin } = useAccount();
  const drafts = useDrafts().length;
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
            {isAdmin && (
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
              icon="playlistAdd"
              detail={FOLDER_IMPORT_DETAIL}
              onClick={() => {
                setOpen(false);
                importFolder();
              }}
            >
              {FOLDER_IMPORT_LABEL}
            </ActionRow>
            {drafts > 0 && (
              <ActionRow icon="edit" href={DRAFTS_PATH} detail="Tabs you haven’t finished">
                Drafts ({drafts})
              </ActionRow>
            )}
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
