import type { ComponentChildren } from 'preact';
import { useEffect, useRef, useState } from 'preact/hooks';
import {
  decideReview,
  fetchEscalatedReviews,
  ReviewRefusedError,
  type EscalatedFix,
  type EscalatedReview,
  type ReviewDecision,
  type ReviewedFields,
} from '../data/reviews';
import { tuningLabel } from '../model/newTab';
import { fullTypeOf } from '../model/versions';
import { useBackToClose } from '../router';
import { reportError } from '../sentry';
import { ActionRow } from './components/ActionRow';
import { openFeedback } from './components/Feedback';
import { Icon } from './components/Icon';
import { LoadProblem } from './components/LoadProblem';
import { Modal } from './components/Modal';
import { showSnackbar } from './components/Snackbar';
import { TabDiff } from './components/TabDiff';
import { TabPreview } from './components/TabPreview';
import { useTitle } from './components/useTitle';
import { tabUrl } from './routes';
import { capitalize } from './text';

type Loaded = { kind: 'loading' } | { kind: 'error' } | { kind: 'loaded'; reviews: EscalatedReview[] };

/** The longest reason and song name the backend takes */
const MAX_REASON = 1000;
const MAX_NAME = 300;

const songOf = (review: EscalatedReview) =>
  review.kind === 'fix' ? { title: review.songName, artist: review.artistName } : { title: review.tab.song_name, artist: review.tab.artist_name };

const kindName = (review: EscalatedReview) => (review.kind === 'fix' ? 'Suggested fix' : review.newSong ? 'New tab, new song' : 'New tab');

/** When `review` was submitted, as a date, or nothing if that isn't known */
function Submitted({ review: { version } }: { review: EscalatedReview }) {
  if (!version) return null;
  const date = new Date(version);
  return (
    <time class="review-date" dateTime={date.toISOString()} title={date.toLocaleString()}>
      Submitted {date.toLocaleDateString(undefined, { dateStyle: 'medium' })}
    </time>
  );
}

/** The ⋯ button beside the page's heading and its menu. `review` is the one that's open, which feedback is then about. */
function MoreMenu({ review }: { review?: EscalatedReview }) {
  const [open, setOpen] = useState(false);
  return (
    <div class="title-actions">
      <button type="button" class="icon-button" aria-label="More" aria-haspopup="dialog" onClick={() => setOpen(true)}>
        <Icon name="more" />
      </button>
      {open && (
        <Modal title="Review" hideTitle onClose={() => setOpen(false)}>
          <div class="action-list">
            <ActionRow
              icon="feedback"
              onClick={() => {
                setOpen(false);
                openFeedback({ tabId: review?.tabId, tags: { screen: 'review', review_kind: review?.kind } });
              }}
            >
              Send feedback
            </ActionRow>
          </div>
        </Modal>
      )}
    </div>
  );
}

/** What the snackbar says after each decision */
const DONE: Record<ReviewDecision, string> = { approve: 'Approved', reject: 'Rejected', new_version: 'Made a new version' };

/**
 * The tabs and fixes the automatic review couldn't decide on, for admins to decide one by one (`/review`).
 * `main.tsx` only shows it to admins, and the backend refuses anyone else.
 */
export function ReviewPage() {
  const [state, setState] = useState<Loaded>({ kind: 'loading' });
  const [openId, setOpenId] = useState<string | null>(null);
  const heading = useRef<HTMLHeadingElement>(null);
  const reviews = state.kind === 'loaded' ? state.reviews : [];
  const open = reviews.find((r) => r.reviewId === openId);
  useTitle('Review');
  useBackToClose(!!open, () => setOpenId(null));

  const load = async () => {
    try {
      setState({ kind: 'loaded', reviews: await fetchEscalatedReviews() });
    } catch (e) {
      reportError(e, 'review.load');
      setState({ kind: 'error' });
    }
  };
  useEffect(() => void load(), []);
  useEffect(() => {
    if (!openId) return;
    window.scrollTo(0, 0);
    // the button that was used is gone, so keyboards and screen readers go on from the top
    heading.current?.focus({ preventScroll: true });
  }, [openId]);

  /** Goes on to the review after `done`, or back to the list after the last one. */
  const next = (done: EscalatedReview) => {
    const index = reviews.indexOf(done);
    const left = reviews.filter((r) => r !== done);
    setState({ kind: 'loaded', reviews: left });
    setOpenId(left[index]?.reviewId ?? left[0]?.reviewId ?? null);
    // the list has at most 50, so there may be more
    if (left.length === 0) void load();
  };

  if (open) {
    return (
      <Review
        // starts over if it comes back changed
        key={`${open.reviewId}:${open.version}:${open.kind === 'fix' ? open.tabVersion : ''}`}
        review={open}
        heading={heading}
        position={`${reviews.indexOf(open) + 1} of ${reviews.length}`}
        onBack={() => setOpenId(null)}
        onDecided={() => next(open)}
        onRefused={load}
      />
    );
  }
  return (
    <section>
      <div class="page-title">
        <h1>Review</h1>
        <MoreMenu />
      </div>
      <p class="hint">Tabs and fixes the automatic review couldn’t decide on.</p>
      {state.kind === 'loading' && <p class="status">Loading…</p>}
      {state.kind === 'error' && (
        <LoadProblem
          onRetry={() => {
            setState({ kind: 'loading' });
            void load();
          }}
        >
          Couldn’t load what’s waiting for review.
        </LoadProblem>
      )}
      {state.kind === 'loaded' && reviews.length === 0 && <p class="status">Nothing to review right now.</p>}
      {reviews.length > 0 && (
        <ul class="song-list review-list">
          {reviews.map((review) => {
            const { title, artist } = songOf(review);
            return (
              <li key={review.reviewId}>
                <button type="button" onClick={() => setOpenId(review.reviewId)}>
                  <span class="response-outcome">{kindName(review)}</span>
                  <span class="song-name">
                    {title} · {artist}
                  </span>
                  {review.note && <span class="response-reason">{review.note}</span>}
                  <Submitted review={review} />
                </button>
              </li>
            );
          })}
        </ul>
      )}
    </section>
  );
}

/** One submission, with what's needed to decide it and the buttons that do. */
function Review({
  review,
  heading,
  position,
  onBack,
  onDecided,
  onRefused,
}: {
  review: EscalatedReview;
  heading: { current: HTMLHeadingElement | null };
  /** Where it is in the list, such as "2 of 5" */
  position: string;
  onBack: () => void;
  onDecided: () => void;
  /** Loads the list again, since this review isn't as it was listed */
  onRefused: () => Promise<void>;
}) {
  const song = songOf(review);
  const [title, setTitle] = useState(song.title);
  const [artist, setArtist] = useState(song.artist);
  const [rejecting, setRejecting] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const isNewSong = review.kind === 'tab' && review.newSong;
  const renamed = isNewSong && (title.trim() !== song.title || artist.trim() !== song.artist);
  const nameMissing = isNewSong && !(title.trim() && artist.trim());

  const decide = async (decision: ReviewDecision, reason?: string) => {
    setRejecting(false);
    setBusy(true);
    setError('');
    try {
      const songCorrection = decision === 'approve' && renamed ? { title: title.trim(), artist: artist.trim() } : undefined;
      await decideReview(review, decision, { reason, songCorrection });
      showSnackbar(`${DONE[decision]}: ${title.trim() || song.title}`);
      onDecided();
    } catch (e) {
      const refused = e instanceof ReviewRefusedError;
      const message = refused ? e.message : 'Couldn’t save that. Check your connection and try again.';
      setError(message);
      if (refused) {
        // it may not be in the list any more, taking this page's own message with it
        showSnackbar(message);
        await onRefused();
      }
    } finally {
      setBusy(false);
    }
  };

  return (
    <article class="review-page">
      <div class="page-title">
        <h1 ref={heading} tabIndex={-1}>
          {song.title}
        </h1>
        <MoreMenu review={review} />
      </div>
      <p class="artist">
        {song.artist} · {kindName(review)} · {position}
        <br />
        <Submitted review={review} />
      </p>
      <p class="review-links">
        <button type="button" class="link-button" onClick={onBack}>
          All waiting
        </button>
        <a href={tabUrl(review.tabId)} target="_blank" rel="noopener">
          Open the tab
        </a>
      </p>
      {review.note && (
        <p class="notice">
          <strong>Why it needs a person:</strong> {review.note}
        </p>
      )}
      {isNewSong && (
        <fieldset class="card">
          <legend>New song</legend>
          <p class="hint">It’s approved along with the tab. Correct the spelling here if you need to.</p>
          <label>
            Song name
            <input type="text" value={title} maxLength={MAX_NAME} onInput={(e) => setTitle(e.currentTarget.value)} />
          </label>
          <label>
            Artist
            <input type="text" value={artist} maxLength={MAX_NAME} onInput={(e) => setArtist(e.currentTarget.value)} />
          </label>
        </fieldset>
      )}
      {review.kind === 'fix' ? <FixDetails fix={review} /> : <TabDetails tab={review.tab} type={fullTypeOf(review.tab)} />}
      <div class="review-bar">
        {error && (
          <p class="status error" role="alert">
            {error}
          </p>
        )}
        <div class="actions">
          <button type="button" class="primary" disabled={busy || nameMissing} onClick={() => void decide('approve')}>
            {busy ? 'Saving…' : 'Approve'}
          </button>
          {review.kind === 'fix' && (
            <button type="button" disabled={busy} title="Adds the fix as a version of its own, and leaves this tab as it is" onClick={() => void decide('new_version')}>
              New version
            </button>
          )}
          <button type="button" class="danger" disabled={busy} onClick={() => setRejecting(true)}>
            Reject…
          </button>
        </div>
      </div>
      {rejecting && <RejectDialog onReject={(reason) => void decide('reject', reason)} onClose={() => setRejecting(false)} />}
    </article>
  );
}

/** Difficulty, tuning, capo and description of a new tab, and the tab as readers will see it */
function TabDetails({ tab, type }: { tab: ReviewedFields; type: string }) {
  return (
    <>
      <dl class="review-details">
        <dt>Type</dt>
        <dd>{type}</dd>
        {fieldTexts(tab).map(({ name, text }) => (
          <Detail key={name} name={name}>
            {text}
          </Detail>
        ))}
        {tab.description.trim() && (
          <Detail name="Description">
            <span class="review-text">{tab.description}</span>
          </Detail>
        )}
      </dl>
      <TabPreview content={tab.content} />
    </>
  );
}

/** What a fix changes, line by line, or the tab as it would become */
function FixDetails({ fix }: { fix: EscalatedFix }) {
  const [showResult, setShowResult] = useState(false);
  const before = fieldTexts(fix.current);
  const changes = fieldTexts(fix.suggested).filter(({ text }, i) => text !== before[i].text);
  return (
    <>
      {fix.outOfDate && (
        <p class="notice">
          <strong>The tab changed after this fix was made.</strong> Approving it could undo that change, so check what it removes.
        </p>
      )}
      <dl class="review-details">
        <Detail name="From">{fix.fromAuthor ? 'The tab’s author' : 'Someone other than the author'}</Detail>
        <Detail name="They say">{fix.summary.trim() ? <span class="review-text">{fix.summary}</span> : <span class="hint">Nothing</span>}</Detail>
        {changes.map(({ name, text }) => (
          <Detail key={name} name={name}>
            {before.find((b) => b.name === name)?.text} → {text}
          </Detail>
        ))}
      </dl>
      {fix.current.description.trim() !== fix.suggested.description.trim() && (
        <>
          <h2>Description</h2>
          <TabDiff before={fix.current.description} after={fix.suggested.description} />
        </>
      )}
      <div class="review-heading">
        <h2>Tab</h2>
        <div class="segmented">
          <button type="button" aria-pressed={!showResult} onClick={() => setShowResult(false)}>
            Changes
          </button>
          <button type="button" aria-pressed={showResult} onClick={() => setShowResult(true)}>
            Result
          </button>
        </div>
      </div>
      {showResult ? <TabPreview content={fix.suggested.content} /> : <TabDiff before={fix.current.content} after={fix.suggested.content} />}
    </>
  );
}

function Detail({ name, children }: { name: string; children: ComponentChildren }) {
  return (
    <>
      <dt>{name}</dt>
      <dd>{children}</dd>
    </>
  );
}

/** A tab's short details as text, always in the same order */
function fieldTexts({ difficulty, tuning, capo }: ReviewedFields): { name: string; text: string }[] {
  return [
    { name: 'Difficulty', text: capitalize(difficulty) || 'None' },
    { name: 'Tuning', text: tuning ? tuningLabel(tuning) : 'None' },
    { name: 'Capo', text: capo === 0 ? 'None' : `Fret ${capo}` },
  ];
}

/** Asks for the reason, which the submitter needs to fix it. */
function RejectDialog({ onReject, onClose }: { onReject: (reason: string) => void; onClose: () => void }) {
  const [reason, setReason] = useState('');
  return (
    <Modal title="Reject it?" onClose={onClose}>
      <p class="hint">Say what to change. The person who submitted it sees this, and can submit it again.</p>
      <textarea class="detail-text" rows={4} value={reason} maxLength={MAX_REASON} aria-label="Reason" autoFocus onInput={(e) => setReason(e.currentTarget.value)} />
      <div class="actions">
        <button type="button" onClick={onClose}>
          Cancel
        </button>
        <button type="button" class="primary" disabled={!reason.trim()} onClick={() => onReject(reason.trim())}>
          Reject
        </button>
      </div>
    </Modal>
  );
}
