import { chooseTv, stopCasting, useCast, type CastState } from '../../data/cast';
import { tabUrl } from '../routes';
import type { CastProblem } from './useTabCast';

/** Material's "cast" icon */
const CAST_ICON =
  'M21 3H3c-1.1 0-2 .9-2 2v3h2V5h18v14h-7v2h7c1.1 0 2-.9 2-2V5c0-1.1-.9-2-2-2zM1 18v3h3c0-1.66-1.34-3-3-3zm0-4v2c2.76 0 5 2.24 5 5h2c0-3.87-3.13-7-7-7zm0-4v2c4.97 0 9 4.03 9 9h2c0-6.08-4.93-11-11-11z';
/** Material's "cast_connected" icon */
const CAST_CONNECTED_ICON =
  'M1 18v3h3c0-1.66-1.34-3-3-3zm0-4v2c2.76 0 5 2.24 5 5h2c0-3.87-3.13-7-7-7zm18-7H5v1.63c3.96 1.28 7.09 4.41 8.37 8.37H19V7zM1 10v2c4.97 0 9 4.03 9 9h2c0-6.08-4.93-11-11-11zm20-7H3c-1.1 0-2 .9-2 2v3h2V5h18v14h-7v2h7c1.1 0 2-.9 2-2V5c0-1.1-.9-2-2-2z';

/** Whether to offer the Cast button: the browser can cast and sees a device, or is casting already */
export function canOfferCast(cast: CastState): boolean {
  return cast.status.kind === 'idle' ? cast.status.devices : cast.status.kind !== 'unavailable';
}

/** The toolbar's Cast button, which opens the browser's Cast dialog to pick a TV or stop casting */
export function CastButton({ cast }: { cast: CastState }) {
  const connected = cast.status.kind === 'connected';
  return (
    <button type="button" class="cast-button" aria-pressed={connected} title={connected ? 'Casting to a TV' : 'Show on a TV'} onClick={chooseTv}>
      <svg class="cast-icon" viewBox="0 0 24 24" aria-hidden="true">
        <path d={connected ? CAST_CONNECTED_ICON : CAST_ICON} />
      </svg>
      <span class="wide-only">Cast</span>
    </button>
  );
}

/** Shown on every page while casting: which TV, the tab it shows (a link back to it) and a button to stop */
export function CastBar() {
  const cast = useCast();
  const { status, tv } = cast;
  if (status.kind !== 'connecting' && status.kind !== 'connected') return null;
  const tvName = status.tvName || 'the TV';
  return (
    <div class="cast-bar" role="status">
      <svg class="cast-icon" viewBox="0 0 24 24" aria-hidden="true">
        <path d={CAST_CONNECTED_ICON} />
      </svg>
      <span class="cast-bar-text">
        {status.kind === 'connecting' ? (
          `Connecting to ${tvName}…`
        ) : tv?.tabId ? (
          <>
            <a href={tabUrl(tv.tabId)}>{tv.title || 'A tab'}</a> on {tvName}
          </>
        ) : (
          `Casting to ${tvName}`
        )}
      </span>
      {/* there's no session to stop yet while it connects */}
      {status.kind === 'connected' && (
        <button type="button" onClick={stopCasting}>
          Stop
        </button>
      )}
    </div>
  );
}

/** What the tab page says when the tab isn't shown on the TV, with a button to try again where that can help */
export function CastProblemMessage({ cast, problem, onRetry }: { cast: CastState; problem: CastProblem | null; onRetry: () => void }) {
  if (cast.status.kind === 'error') return <p class="status error cast-problem">{cast.status.message}. Try again from the Cast button.</p>;
  if (cast.status.kind !== 'connected' || !problem) return null;
  if (problem === 'appMissing') {
    return (
      <p class="status error cast-problem">
        This TV doesn't have Tabs Lite. Install it from Google Play on the TV (it needs an Android TV or Google TV), then cast again.
      </p>
    );
  }
  if (problem === 'tooLong') return <p class="status error cast-problem">This tab is too long to send to the TV.</p>;
  return (
    <p class="status error cast-problem">
      The TV didn't open this tab.{' '}
      <button type="button" class="link-button" onClick={onRetry}>
        Try again
      </button>
    </p>
  );
}
