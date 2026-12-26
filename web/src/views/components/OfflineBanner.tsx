import { useEffect } from 'preact/hooks';
import { useOnline } from '../../store/online';
import { showSnackbar } from './Snackbar';
import { useAppLayout } from './usePhone';

/** What still works without a connection */
const OFFLINE = "You're offline. Your favorites, playlists and the tabs you've opened recently still work.";

/** Says what still works while the browser is offline: for a moment where it's like an app, whose screen is for the music. */
export function OfflineBanner() {
  const online = useOnline();
  const appLike = useAppLayout() !== null;
  useEffect(() => {
    if (!online && appLike) showSnackbar(OFFLINE);
  }, [online, appLike]);
  if (online || appLike) return null;
  return (
    <div class="offline-banner" role="status">
      {OFFLINE}
    </div>
  );
}
