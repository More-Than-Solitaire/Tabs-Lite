import { useAccount } from '../../account/account';
import { kindLabel, PROBLEM_TEXT, tuningLabel, type NewTabKind, type SubmitProblem } from '../../model/newTab';
import { capitalize } from '../text';
import { Modal } from './Modal';
import { SignInToSubmit } from './SignInToSubmit';
import { capoText, type Details } from './TabDetails';
import { TermsNotice } from './TermsNotice';

/**
 * What the page is for: a tab of a song picked in the editor (`new`), another version of a song,
 * which can start from an existing tab's content (`version`), a fix to someone's tab (`fix`), or
 * changes to your own private or pending tab (`edit`). A fix and an edit start from the tab as it is.
 */
export type Mode = 'new' | 'version' | 'fix' | 'edit';

/** How submitting the tab is going; `done` has the tab it was, and whether everyone can see it already */
export type Submission = { kind: 'idle' } | { kind: 'submitting' } | { kind: 'error'; message: string } | { kind: 'done'; tabId: string; published: boolean };

/** Shown when submitting a fix replaces another the user suggested */
export const REPLACES_EARLIER_FIX = 'You already suggested another fix to this tab. Submitting this one replaces it.';

/**
 * Shown before submitting (the app's `ReviewTabSheet`): what's still missing, with a way to fix each,
 * the tab's details, and the submit button
 */
export function ReviewTabDialog({
  mode,
  song,
  songIsNew,
  problems,
  details,
  tabKind,
  keepPrivate,
  onKeepPrivateChange,
  hint,
  resubmits,
  publishes,
  replacesEarlierFix,
  onSignIn,
  signedIn,
  signInReady,
  submission,
  onMakeNewVersion,
  failed,
  onFix,
  onSubmit,
  onClose,
}: {
  mode: Mode;
  song: { songName: string; artistName: string } | null;
  songIsNew: boolean;
  problems: SubmitProblem[];
  details: Details;
  /** What a new tab is; null for a fix or an edit, which keep the tab's type */
  tabKind: NewTabKind | null;
  keepPrivate: boolean;
  /** Set for a new tab, which can be kept private */
  onKeepPrivateChange?: (keepPrivate: boolean) => void;
  hint: string;
  /** Whether an edit sends the user's declined tab for review again, rather than just being saved */
  resubmits: boolean;
  /** Whether submitting publishes it at once, as an admin's */
  publishes: boolean;
  /** Whether a fix replaces an earlier one of the user's, which isn't filled in */
  replacesEarlierFix: boolean;
  /** The user is leaving to sign in */
  onSignIn: () => void;
  signedIn: boolean;
  signInReady: boolean;
  submission: Submission;
  /** Set for a fix that's better as a new version */
  onMakeNewVersion?: () => void;
  failed: string;
  onFix: (problem: SubmitProblem) => void;
  onSubmit: () => void;
  onClose: () => void;
}) {
  const { isAdmin } = useAccount();
  const submitting = submission.kind === 'submitting';
  /** Whether moderators get it, rather than it only being saved */
  const submits = mode === 'fix' || resubmits || (mode !== 'edit' && !keepPrivate);
  const submitText = publishes ? (mode === 'fix' ? 'Publish fix' : 'Publish') : mode === 'fix' ? 'Submit fix' : mode === 'edit' ? (resubmits ? 'Submit for review' : 'Save changes') : keepPrivate ? 'Save private tab' : 'Submit for review';
  return (
    <Modal title={publishes ? 'Ready to publish?' : submits ? 'Ready to submit?' : 'Ready to save?'} onClose={onClose} class="review-dialog">
      {song?.songName && (
        <p class="artist">
          {song.songName} · {song.artistName}
          {songIsNew && <span class="hint review-note">{publishes ? 'New song: it’s added along with your tab.' : 'New song: it’s added along with your tab, and shows in search once it’s reviewed.'}</span>}
        </p>
      )}
      <ul class="review-problems">
        {problems.length === 0 && (
          <li class="ready">
            <span aria-hidden="true">✓</span> Everything’s filled in.
          </li>
        )}
        {problems.map((problem) => (
          <li key={problem} class="problem">
            <span aria-hidden="true">⚠</span>
            <span class="problem-text">{PROBLEM_TEXT[problem]}</span>
            {problem !== 'songNotLoaded' && problem !== 'tabNotLoaded' && (
              <button type="button" class="link-button" onClick={() => onFix(problem)}>
                Fix
              </button>
            )}
          </li>
        ))}
      </ul>
      <dl class="review-details">
        {tabKind && (
          <>
            <dt>Type</dt>
            <dd>{kindLabel(tabKind)}</dd>
          </>
        )}
        {details.difficulty && (
          <>
            <dt>Difficulty</dt>
            <dd>{capitalize(details.difficulty)}</dd>
          </>
        )}
        {details.tuning && (
          <>
            <dt>Tuning</dt>
            <dd>{tuningLabel(details.tuning) === details.tuning ? details.tuning : `${tuningLabel(details.tuning)} (${details.tuning})`}</dd>
          </>
        )}
        <dt>Capo</dt>
        <dd>{capoText(details.capo)}</dd>
      </dl>
      {details.versionDescription.trim() && <p class="hint review-description">{details.versionDescription}</p>}
      {onKeepPrivateChange && (
        <label class="switch-row">
          <span>
            <strong>🔒 Keep private</strong>
            <span class="hint">{keepPrivateHint(keepPrivate, isAdmin)}</span>
          </span>
          <input type="checkbox" role="switch" checked={keepPrivate} onChange={(e) => onKeepPrivateChange(e.currentTarget.checked)} />
        </label>
      )}
      {onMakeNewVersion && (
        <div class="notice big-fix">
          <strong>This is a big change</strong>
          <p>
            {publishes ? 'It replaces the tab for everyone.' : 'Moderators may decline a fix this big.'} As a new version, it gets its own place beside the
            original.
          </p>
          <button type="button" disabled={submitting} onClick={onMakeNewVersion}>
            Make it a new version
          </button>
        </div>
      )}
      <p class="hint">
        {hint} Only submit tabs you wrote or have the right to share. <a href="/dmca">Copyright policy</a>
      </p>
      <TermsNotice doing="saving or submitting" />
      {submission.kind === 'error' && (
        <p class="status error">
          {failed} {submission.message}
        </p>
      )}
      {replacesEarlierFix && submission.kind !== 'done' && <p class="notice">{REPLACES_EARLIER_FIX}</p>}
      {signInReady && !signedIn ? (
        <SignInToSubmit onSignIn={onSignIn} />
      ) : (
        <div class="actions">
          <button type="button" class="primary" disabled={problems.length > 0 || !signedIn || submitting || submission.kind === 'done'} onClick={onSubmit}>
            {submitting ? (publishes ? 'Publishing…' : submits ? 'Submitting…' : 'Saving…') : submitText}
          </button>
        </div>
      )}
    </Modal>
  );
}

/** What the private switch means where it's set now */
function keepPrivateHint(keepPrivate: boolean, isAdmin: boolean): string {
  if (isAdmin) return keepPrivate ? 'Only you can see this tab. You can publish it later.' : 'Everyone can find it in search within a few minutes.';
  return keepPrivate ? 'Only you can see this tab. You can submit it for review later.' : 'Moderators review it, then everyone can find it in search.';
}
