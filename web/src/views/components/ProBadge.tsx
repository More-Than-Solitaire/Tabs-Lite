import { proPromptShown } from '../../account/proMetrics';
import type { ProFeature } from '../../model/proMetrics';

const STAR = 'M12 17.27 18.18 21l-1.64-7.03L22 9.24l-7.19-.61L12 2 9.19 8.63 2 9.24l5.46 4.73L5.82 21z';
const LOCK =
  'M18 8h-1V6c0-2.76-2.24-5-5-5S7 3.24 7 6v2H6c-1.1 0-2 .9-2 2v10c0 1.1.9 2 2 2h12c1.1 0 2-.9 2-2V10c0-1.1-.9-2-2-2zm-6 9c-1.1 0-2-.9-2-2s.9-2 2-2 2 .9 2 2-.9 2-2 2zm3.1-9H8.9V6c0-1.71 1.39-3.1 3.1-3.1 1.71 0 3.1 1.39 3.1 3.1v2z';

/** What a [ProBadge] looks like, without its link, for inside something else to tap */
export function ProMark({ isPro }: { isPro: boolean }) {
  return (
    <span class={isPro ? 'pro-badge unlocked' : 'pro-badge'}>
      Pro
      <svg viewBox="0 0 24 24" aria-hidden="true">
        <path d={isPro ? STAR : LOCK} />
      </svg>
    </span>
  );
}

/**
 * Marks a Tabs Lite Pro feature: "Pro" with a star when the account has Pro, or a lock when it
 * doesn't. Links to the account page, where Pro is explained and bought.
 */
export function ProBadge({ isPro, feature }: { isPro: boolean; feature: ProFeature }) {
  const label = isPro ? 'Tabs Lite Pro feature, included in your subscription' : 'Tabs Lite Pro feature, needs Tabs Lite Pro';
  return (
    <a href="/account" class={`pro-badge${isPro ? ' unlocked' : ''}`} title={label} aria-label={label} onClick={() => proPromptShown(feature)}>
      Pro
      <svg viewBox="0 0 24 24" aria-hidden="true">
        <path d={isPro ? STAR : LOCK} />
      </svg>
    </a>
  );
}
