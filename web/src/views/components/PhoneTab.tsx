import type { ComponentChildren, RefObject } from 'preact';
import { useEffect, useState } from 'preact/hooks';
import { returnAfterSignIn } from '../../account/account';
import { artistUrl } from '../../data/songs';
import { PRIVATE, REJECTED, type Tab } from '../../model/tab';
import { linkify } from '../../model/tabContent';
import type { PhoneLayout } from '../../model/tabLayout';
import { songUrl } from '../routes';
import type { PlaylistPlace, TabActionsState, TabNoteState } from '../TabPage';
import { ActionRow } from './ActionRow';
import { BackButton } from './BackButton';
import { Icon } from './Icon';
import { Modal } from './Modal';
import { Switch } from './Switch';
import type { FadingBars } from './useFadingBars';

/** What's written on a tab besides its music, as it's shown. `tuning` and `key` are blank when it doesn't say. */
export interface TabFacts {
  type: string;
  capo: string;
  tuning: string;
  key: string;
}

/** The sheets this screen opens itself; the others belong to the tab page */
type Sheet = 'more' | 'details' | 'text' | 'chords';

/** The top bar over what a tab's page shows before or instead of the tab: Back, and `names` while the tab loads if they're known. */
export function PhoneTabFrame({ up, names, children }: { up: string; names: { songName: string; artistName: string } | null; children: ComponentChildren }) {
  return (
    <div class="phone-tab">
      <div class="tab-top">
        <div class="tab-bar">
          <BackButton up={up} />
          {names && (
            <h1 class="tab-title">
              {names.songName} <small>{names.artistName}</small>
            </h1>
          )}
        </div>
      </div>
      {children}
    </div>
  );
}

/**
 * The tab screen on phones: a slim bar over the tab with the song, and the controls in reach of a thumb under it (beside
 * the song on a phone's side). The rest is in sheets. The bars fade while the tab autoscrolls, until a tap on it pauses.
 */
export function PhoneTab({
  layout,
  article,
  top,
  bars,
  up,
  tab,
  facts,
  ratingText,
  status,
  versionPicker,
  isPlus,
  actions,
  note,
  rating,
  place,
  transposeControl,
  castButton,
  castMessage,
  scrolling,
  onScrollingChange,
  speedSlider,
  textSizeControl,
  simplifyText,
  onSimplify,
  useFlats,
  onUseFlatsChange,
  chords,
  body,
  dialogs,
}: {
  layout: PhoneLayout;
  article: RefObject<HTMLElement | null>;
  /** Set to what sticks to the top of the screen */
  top: RefObject<HTMLDivElement | null>;
  bars: FadingBars;
  /** The page the tab belongs to, for Back when it was opened from a link */
  up: string;
  tab: Tab;
  facts: TabFacts;
  /** The rating in a few characters, or null for a tab that isn't rated */
  ratingText: string | null;
  /** Whether it's private or waiting for review, and what moderators answered */
  status: ComponentChildren;
  /** Switches to the song's other versions, or null without Pro */
  versionPicker: ComponentChildren;
  isPlus: boolean;
  actions: TabActionsState;
  note: TabNoteState;
  /** The tab's rating and the user's own, or false for a private tab */
  rating: ComponentChildren;
  /** Where the tab is in the playlist it was opened from, or null */
  place: PlaylistPlace | null;
  transposeControl: ComponentChildren;
  /** The Cast button, or null where casting isn't offered */
  castButton: ComponentChildren;
  castMessage: ComponentChildren;
  scrolling: boolean;
  onScrollingChange: (scrolling: boolean) => void;
  speedSlider: ComponentChildren;
  textSizeControl: ComponentChildren;
  /** What the simplify button says, or null to leave it out (a tab without chords) */
  simplifyText: string | null;
  onSimplify: () => void;
  useFlats: boolean;
  onUseFlatsChange: (useFlats: boolean) => void;
  /** The tab's chord diagrams, or null for a tab without chords */
  chords: {
    pinned: boolean;
    onPinnedChange: (pinned: boolean) => void;
    /** The diagrams under the top bar, or false when they aren't pinned there */
    pinnedStrip: ComponentChildren;
    /** The diagrams for their sheet */
    strip: ComponentChildren;
    /** Chooses the diagrams' instrument and tuning */
    picker: ComponentChildren;
  } | null;
  /** The note and the music, with `controls` at the end of them */
  body: (controls?: ComponentChildren) => ComponentChildren;
  /** The sheets the tab page opens */
  dialogs: ComponentChildren;
}) {
  const [sheet, setSheet] = useState<Sheet | null>(null);
  const close = () => setSheet(null);
  /** Runs `action` as the sheet closes, for one that opens another sheet or leaves something to see */
  const closeAnd = (action: () => void) => () => {
    close();
    action();
  };
  const upright = layout === 'bar';
  const meta = [facts.type, facts.capo, facts.key && `Key ${facts.key}`, ratingText].filter(Boolean).join(' · ');

  // the stylesheet leaves more room under the tab for the playlist's row
  const hasPlaylistRow = upright && place !== null;
  useEffect(() => {
    const { dataset } = document.documentElement;
    if (hasPlaylistRow) dataset.playlistRow = '';
    return () => void delete dataset.playlistRow;
  }, [hasPlaylistRow]);

  const playlistLink = (step: 'previous' | 'next') => {
    const href = place?.[step];
    const label = step === 'previous' ? 'Previous song' : 'Next song';
    return href ? (
      <a class="button icon-button" href={href} rel={step === 'previous' ? 'prev' : 'next'} data-replace aria-label={label}>
        <Icon name={step} />
      </a>
    ) : (
      <span class="icon-button unavailable">
        <Icon name={step} />
      </span>
    );
  };
  const tools = (
    <>
      {transposeControl}
      {chords && (
        <button type="button" class="icon-button" aria-label="Chords" aria-haspopup="dialog" onClick={() => setSheet('chords')}>
          <Icon name="chords" />
        </button>
      )}
      <button type="button" class="icon-button" aria-label="Text and chords" aria-haspopup="dialog" onClick={() => setSheet('text')}>
        <Icon name="textSize" />
      </button>
      {castButton}
    </>
  );
  const playButton = (
    <button
      type="button"
      class="play-button primary"
      aria-label={scrolling ? 'Pause autoscroll' : 'Autoscroll'}
      onClick={() => onScrollingChange(!scrolling)}
    >
      <Icon name={scrolling ? 'pause' : 'play'} />
    </button>
  );
  const speed = (
    <label class="speed">
      <span aria-hidden="true">Slower</span>
      {speedSlider}
      <span aria-hidden="true">Faster</span>
    </label>
  );
  // using a bar keeps it, and tabbing to it brings it back
  const barEvents = { onPointerDown: bars.reveal, onInput: bars.reveal, onKeyDown: bars.reveal, onFocusIn: bars.reveal };
  const covers = bars.hidden ? undefined : '';

  return (
    <article ref={article} class={bars.hidden ? 'phone-tab bars-hidden' : 'phone-tab'}>
      <div class="tab-top" ref={top} data-covers={covers}>
        <div class="tab-bar" data-bar {...barEvents}>
          <BackButton up={up} />
          <h1 class="tab-title">
            <button type="button" aria-haspopup="dialog" onClick={() => setSheet('details')}>
              {tab.songName}{' '}
              <small>
                {tab.artistName}
                {!upright && place && ` · ${place.name} ${place.number} of ${place.count}`}
              </small>
            </button>
          </h1>
          {!upright && (
            <div class="tab-tools" role="toolbar" aria-label="Tab controls">
              {place && playlistLink('previous')}
              {place && playlistLink('next')}
              {tools}
            </div>
          )}
          <button
            type="button"
            class="icon-button favorite"
            aria-label="Favorite"
            aria-pressed={actions.favorite}
            onClick={actions.toggleFavorite}
          >
            <Icon name={actions.favorite ? 'heartFilled' : 'heart'} />
          </button>
          <button type="button" class="icon-button" aria-label="More" aria-haspopup="dialog" onClick={() => setSheet('more')}>
            <Icon name="more" />
          </button>
        </div>
        {chords?.pinnedStrip}
      </div>

      <div class="tab-summary">
        <button type="button" class="tab-meta" aria-haspopup="dialog" onClick={() => setSheet('details')}>
          <span>{meta}</span>
          <Icon name="down" />
        </button>
        {versionPicker}
      </div>
      {status}
      {castMessage}

      {upright ? (
        <>
          {body()}
          {rating}
        </>
      ) : (
        <>
          {body(
            <div class="tab-float" data-bar {...barEvents}>
              {scrolling && !bars.hidden && speed}
              {playButton}
            </div>,
          )}
          {rating}
        </>
      )}

      {upright && (
        <div class="tab-bottom" data-bar data-covers={covers} {...barEvents}>
          {place && (
            <nav class="playlist-row" aria-label="Playlist">
              {playlistLink('previous')}
              <a href={place.url}>
                <strong>{place.name}</strong> · {place.number} of {place.count}
              </a>
              {playlistLink('next')}
            </nav>
          )}
          <div class="tab-tools" role="toolbar" aria-label="Tab controls">
            {scrolling ? speed : tools}
            {playButton}
          </div>
        </div>
      )}

      {sheet === 'more' && (
        <Modal title="More" hideTitle onClose={close}>
          <div class="action-list">
            <ActionRow icon="add" onClick={closeAnd(actions.addToPlaylist)}>
              Add to playlist
            </ActionRow>
            <ActionRow icon="share" onClick={closeAnd(actions.share)}>
              Share
            </ActionRow>
            <NoteRow note={note} close={close} />
            <ActionRow icon="info" onClick={() => setSheet('details')}>
              {rating ? 'Details and rating' : 'Details'}
            </ActionRow>
            {isPlus && tab.songId && (
              <ActionRow icon="playlist" href={songUrl(tab.songId)}>
                Other versions
              </ActionRow>
            )}
            {actions.editUrl && (
              <>
                <ActionRow icon="edit" href={actions.editUrl}>
                  Edit
                </ActionRow>
                {actions.publish && (
                  <ActionRow icon="check" disabled={actions.statusBusy} onClick={closeAnd(actions.publish)}>
                    Publish
                  </ActionRow>
                )}
                {tab.status === PRIVATE ? (
                  !actions.publish && (
                    <ActionRow icon="check" disabled={actions.statusBusy} onClick={closeAnd(actions.changeStatus)}>
                      Submit for review
                    </ActionRow>
                  )
                ) : tab.status === REJECTED ? null : (
                  <ActionRow icon="close" disabled={actions.statusBusy} detail="Makes it private again" onClick={closeAnd(actions.changeStatus)}>
                    Take back from review
                  </ActionRow>
                )}
              </>
            )}
            {actions.contribute && (
              <ActionRow icon="edit" detail="Make your own version, or fix a mistake" onClick={closeAnd(actions.contribute)}>
                Edit tab
              </ActionRow>
            )}
            <ActionRow icon="feedback" onClick={closeAnd(actions.sendFeedback)}>
              Send feedback
            </ActionRow>
          </div>
        </Modal>
      )}

      {sheet === 'details' && (
        <Modal title={tab.songName} onClose={close}>
          <p class="details-links">
            {isPlus ? <a href={artistUrl(tab.artistId, tab.artistName)}>{tab.artistName}</a> : tab.artistName}
            {isPlus && tab.songId && (
              <>
                {' · '}
                <a href={songUrl(tab.songId)}>Other versions</a>
              </>
            )}
          </p>
          <dl class="facts">
            <Fact name="Type">
              {facts.type}
              {tab.version > 1 && `, version ${tab.version}`}
            </Fact>
            <Fact name="Tuning">{facts.tuning}</Fact>
            <Fact name="Capo">{tab.capo > 0 ? `Fret ${tab.capo}` : 'None'}</Fact>
            <Fact name="Key">{facts.key}</Fact>
          </dl>
          {tab.versionDescription.trim() && <Description text={tab.versionDescription.trim()} />}
          {rating}
        </Modal>
      )}

      {sheet === 'text' && (
        <Modal title="Text and chords" hideTitle class="clear-sheet" onClose={close}>
          <div class="setting-row">
            <span>Text size</span>
            {textSizeControl}
          </div>
          {simplifyText !== null && (
            <div class="setting-row">
              <span>Simplify chords</span>
              <button type="button" aria-haspopup="dialog" onClick={closeAnd(onSimplify)}>
                {simplifyText === 'Simplify' ? 'Off' : simplifyText}
              </button>
            </div>
          )}
          <div class="setting-row">
            <span>Sharps or flats</span>
            <div class="group" role="group" aria-label="Sharps or flats">
              <button type="button" aria-label="Sharps" aria-pressed={!useFlats} onClick={() => onUseFlatsChange(false)}>
                ♯
              </button>
              <button type="button" aria-label="Flats" aria-pressed={useFlats} onClick={() => onUseFlatsChange(true)}>
                ♭
              </button>
            </div>
          </div>
          {chords && (
            <label class="setting-row">
              <span>Keep chord diagrams on screen</span>
              <Switch checked={chords.pinned} onChange={chords.onPinnedChange} />
            </label>
          )}
        </Modal>
      )}

      {sheet === 'chords' && chords && (
        <Modal title="Chords" class="clear-sheet" onClose={close}>
          {/* a chord opens its own sheet in this one's place */}
          <div onClick={(e) => (e.target as Element).closest('.chord-strip-item') && close()}>{chords.strip}</div>
          <div class="chords-options">
            {chords.picker}
            <button type="button" onClick={closeAnd(() => chords.onPinnedChange(!chords.pinned))}>
              {chords.pinned ? 'Unpin' : 'Keep on screen'}
            </button>
          </div>
        </Modal>
      )}

      {dialogs}
    </article>
  );
}

/** What the tab's author wrote about it, with the links in it to tap. */
function Description({ text }: { text: string }) {
  return (
    <p class="details-description">
      {linkify(text).map((part, i) =>
        part.kind === 'link' ? (
          <a key={i} href={part.href} target="_blank" rel="noopener noreferrer">
            {part.text}
          </a>
        ) : (
          part.kind === 'text' && part.text
        ),
      )}
    </p>
  );
}

/** A row of the details sheet; nothing when the tab doesn't say. */
function Fact({ name, children }: { name: string; children: ComponentChildren }) {
  if (!children) return null;
  return (
    <div>
      <dt>{name}</dt>
      <dd>{children}</dd>
    </div>
  );
}

/** What the More sheet offers to do with the user's note. `close` closes the sheet. */
function NoteRow({ note, close }: { note: TabNoteState; close: () => void }) {
  if (note.ready && !note.signedIn) {
    return (
      <ActionRow icon="note" href="/account" onClick={() => returnAfterSignIn(location.pathname + location.search)}>
        Sign in to add a note
      </ActionRow>
    );
  }
  if (!note.ready || note.offer === 'wait') {
    return (
      <ActionRow icon="note" disabled>
        Loading your note…
      </ActionRow>
    );
  }
  if (note.offer === 'retry') {
    return (
      <ActionRow icon="note" onClick={note.retry}>
        Couldn't load your note. Try again
      </ActionRow>
    );
  }
  return (
    <ActionRow
      icon="note"
      onClick={() => {
        close();
        note.setDraft(note.note ?? '');
      }}
    >
      {note.offer === 'edit' ? 'Edit your note' : 'Add a note'}
    </ActionRow>
  );
}
