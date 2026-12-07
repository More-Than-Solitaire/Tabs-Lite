import { useOnline } from '../../store/online';

/** Says what still works while the browser is offline. */
export function OfflineBanner() {
  if (useOnline()) return null;
  return (
    <div class="offline-banner" role="status">
      You're offline. Your favorites, playlists and the tabs you've opened recently still work.
    </div>
  );
}
