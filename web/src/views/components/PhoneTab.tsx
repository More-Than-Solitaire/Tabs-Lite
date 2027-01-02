import type { ComponentChildren, ComponentProps, RefObject } from 'preact';
import { useState } from 'preact/hooks';
import { artistUrl } from '../../data/songs';
import type { StatusAction } from '../../model/sharing';
import type { Tab } from '../../model/tab';
import type { FontStyle } from '../../store/settings';
import { canPrint } from '../../store/install';
import { linkify } from '../../model/tabContent';
import { tabMenuItemPicked, type TabMenuItem } from '../../usage';
import { songUrl } from '../routes';
import { ActionRow } from './ActionRow';
import { BackButton } from './BackButton';
import { Icon } from './Icon';
import { Modal } from './Modal';
import type { PlaylistPlace } from './PlaylistNavigation';
import type { FadingBars } from './useFadingBars';
import { Switch } from './Switch';
import type { TabActionsState } from './useTabActions';

/** What's written on a tab besides its music, as it's shown. `tuning` and `key` are blank when it doesn't say. */
export interface TabFacts {
  type: string;
  capo: string;
  tuning: string;
  key: string;
}

/** The More sheet's rows for the author's changes to the tab's review */
const STATUS_ROWS: Record<StatusAction, { item: TabMenuItem; icon: 'check' | 'close'; text: string; detail?: string }> = {
  publish: { item: 'publish', icon: 'check', text: 'Publish' },
  submit: { item: 'submit_for_review', icon: 'check', text: 'Submit for review' },
  takeBack: { item: 'take_back', icon: 'close', text: 'Take back from review', detail: 'Makes it private again' },
};

/** The sheets this screen opens itself; the others belong to the tab page */
type Sheet = 'more' | 'details' | 'text';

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
 * The tab screen on phones, laid out like the Android app's: a slim bar over the tab with the song, transposing and the
 * versions at the top of the tab, and autoscroll's button floating over its corner. The rest is in the More sheet. While
 * the tab autoscrolls, everything but a faint button fades, until a tap or scrolling by hand.
 */
export function PhoneTab({
  article,
  top,
  bars,
  up,
  tab,
  facts,
  ratingText,
  status,
  keyPicker,
  onKeyCalculator,
  viewMode,
  onViewMode,
  onExport,
  onReload,
  versionPicker,
  isPlus,
  actions,
  tagsAndNote,
  writingNote,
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
  compactSpacing,
  onCompactSpacingChange,
  fontStyle,
  onFontStyleChange,
  chords,
  body,
  dialogs,
}: {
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
  /** Shows the key and capo and chooses another key, or null for a tab without chords */
  keyPicker: ComponentChildren;
  /** Opens the key calculator, or null for a tab without a key or chords */
  onKeyCalculator: (() => void) | null;
  /** What the view mode shown is called */
  viewMode: string;
  /** Opens the choice of view modes */
  onViewMode: () => void;
  /** Opens the sheet to export the tab to a file, or null for one with nothing in it */
  onExport: (() => void) | null;
  /** Downloads the tab again */
  onReload: () => void;
  /** Switches to the song's other versions, or null without Pro */
  versionPicker: ComponentChildren;
  isPlus: boolean;
  actions: TabActionsState;
  /** The user's tags and note, and the chips to add them */
  tagsAndNote: ComponentChildren;
  /** Whether the user is writing their note, which autoscroll's button would cover on a phone's side */
  writingNote: boolean;
  /** The tab's rating and the user's own, or false for a private tab */
  rating: ComponentChildren;
  /** Where the tab is in the playlist it was opened from, or null */
  place: PlaylistPlace | null;
  /** Transposes, or null while the chords aren't shown */
  transposeControl: ComponentChildren;
  /** The Cast button, or null where casting isn't offered */
  castButton: ComponentChildren;
  castMessage: ComponentChildren;
  scrolling: boolean;
  onScrollingChange: (scrolling: boolean) => void;
  speedSlider: ComponentChildren;
  textSizeControl: ComponentChildren;
  /** What the simplify button says, or null to leave it out (no chords are shown) */
  simplifyText: string | null;
  onSimplify: () => void;
  useFlats: boolean;
  onUseFlatsChange: (useFlats: boolean) => void;
  /** Whether every song has less space between its lines and sections */
  compactSpacing: boolean;
  onCompactSpacingChange: (compact: boolean) => void;
  /** The font of every song */
  fontStyle: FontStyle;
  onFontStyleChange: (fontStyle: FontStyle) => void;
  /** The tab's chord diagrams, or null while no chords are shown */
  chords: {
    pinned: boolean;
    onPinnedChange: (pinned: boolean) => void;
    /** The diagrams under the top bar, or false when they aren't pinned there */
    pinnedStrip: ComponentChildren;
    /** Chooses the diagrams' instrument and tuning */
    picker: ComponentChildren;
  } | null;
  /** The music, with `controls` at the end of it */
  body: (controls?: ComponentChildren) => ComponentChildren;
  /** The sheets the tab page opens */
  dialogs: ComponentChildren;
}) {
  const [sheet, setSheet] = useState<Sheet | null>(null);
  const close = () => setSheet(null);
  const textSheetName = chords ? 'Text and chords' : 'Text and layout';
  /** Runs `action` as the sheet closes, for one that opens another sheet or leaves something to see */
  const closeAnd = (action: () => void) => () => {
    close();
    action();
  };
  const meta = [facts.type, !keyPicker && facts.capo, !keyPicker && facts.key && `Key ${facts.key}`, ratingText].filter(Boolean).join(' · ');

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
      {castButton}
      {chords && (
        <button
          type="button"
          class="icon-button pin-chords"
          aria-label="Pin chord diagrams"
          aria-pressed={chords.pinned}
          onClick={() => chords.onPinnedChange(!chords.pinned)}
        >
          <Icon name={chords.pinned ? 'chordsPinned' : 'chords'} />
        </button>
      )}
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
              </small>
            </button>
          </h1>
          <div class="tab-tools" role="toolbar" aria-label="Tab controls">
            {tools}
          </div>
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
        {keyPicker}
        <div class="tab-key">
          {transposeControl}
          {versionPicker}
        </div>
        {tagsAndNote}
      </div>
      {status}
      {castMessage}

      {body(
        !writingNote && (
          <div class="tab-float" data-bar {...barEvents}>
            {scrolling && <div class="speed">{speedSlider}</div>}
            {playButton}
          </div>
        ),
      )}
      {rating}

      {place && (
        <nav class="playlist-card-nav" aria-label="Playlist">
          <a href={place.url}>
            <strong>{place.name}</strong>
            <small>
              {place.number} of {place.count}
            </small>
          </a>
          {playlistLink('previous')}
          {playlistLink('next')}
        </nav>
      )}

      {sheet === 'more' && (
        <Modal title="More" hideTitle onClose={close}>
          <div class="action-list">
            <MenuRow item="playlists" icon="playlistAdd" onClick={closeAnd(actions.choosePlaylists)}>
              Playlists
            </MenuRow>
            <MenuRow item="share" icon="share" onClick={closeAnd(actions.share)}>
              Share
            </MenuRow>
            <MenuRow item="view_mode" icon="view" onClick={closeAnd(onViewMode)}>
              {viewMode}
            </MenuRow>
            {onKeyCalculator && (
              <MenuRow item="key_calculator" icon="calculator" onClick={closeAnd(onKeyCalculator)}>
                Key calculator
              </MenuRow>
            )}
            <MenuRow item="text_and_layout" icon="textSize" onClick={() => setSheet('text')}>
              {textSheetName}
            </MenuRow>
            {canPrint() && (
              // before the sheet closes, while the tap still lets Safari print; the print styles leave the sheet out
              <MenuRow
                item="print"
                icon="print"
                onClick={() => {
                  window.print();
                  close();
                }}
              >
                Print
              </MenuRow>
            )}
            {onExport && (
              <MenuRow item="export" icon="export" onClick={closeAnd(onExport)}>
                Export
              </MenuRow>
            )}
            {actions.editUrl && (
              <MenuRow item="edit" icon="edit" href={actions.editUrl}>
                Edit
              </MenuRow>
            )}
            {actions.statusActions.map(({ action, run }) => {
              const { text, ...row } = STATUS_ROWS[action];
              return (
                <MenuRow key={action} {...row} disabled={actions.statusBusy} onClick={closeAnd(run)}>
                  {text}
                </MenuRow>
              );
            })}
            {actions.contribute && (
              <MenuRow item="edit" icon="edit" detail="Make your own version, or fix a mistake" onClick={closeAnd(actions.contribute)}>
                Edit tab
              </MenuRow>
            )}
            <MenuRow item="reload" icon="reload" onClick={closeAnd(onReload)}>
              Reload
            </MenuRow>
            <MenuRow item="feedback" icon="feedback" onClick={closeAnd(actions.sendFeedback)}>
              Send feedback
            </MenuRow>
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
        <Modal title={textSheetName} hideTitle class="clear-sheet" onClose={close}>
          <div class="setting-row">
            <span>Text size</span>
            {textSizeControl}
          </div>
          <div class="setting-row">
            <span>Spacing</span>
            <div class="group" role="group" aria-label="Spacing">
              <button type="button" aria-pressed={!compactSpacing} onClick={() => onCompactSpacingChange(false)}>
                Normal
              </button>
              <button type="button" aria-pressed={compactSpacing} onClick={() => onCompactSpacingChange(true)}>
                Compact
              </button>
            </div>
          </div>
          <label class="setting-row">
            <span>Monospace font</span>
            <Switch checked={fontStyle === 'monospace'} onChange={(on) => onFontStyleChange(on ? 'monospace' : 'modern')} />
          </label>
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
            <div class="diagram-setting">
              <span>Chord diagrams</span>
              {chords.picker}
            </div>
          )}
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

/** A row of the More sheet, whose picks are counted as `item` */
function MenuRow({ item, onClick, ...row }: { item: TabMenuItem } & ComponentProps<typeof ActionRow>) {
  return (
    <ActionRow
      {...row}
      onClick={() => {
        tabMenuItemPicked(item);
        onClick?.();
      }}
    />
  );
}
