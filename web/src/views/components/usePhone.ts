import { useEffect, useState } from 'preact/hooks';
import { PHONE_QUERIES, TABLET_APP_QUERY, type PhoneLayout } from '../../model/tabLayout';
import { runsAsApp } from '../../store/install';

const LAYOUTS = Object.keys(PHONE_QUERIES) as PhoneLayout[];

/** How the site is laid out like an app: as on a phone, or as the installed app on a tablet */
export type AppLayout = PhoneLayout | 'tablet';

/** The phone layout the screen gets now, or null on tablets and computers. */
export const phoneLayout = (): PhoneLayout | null => LAYOUTS.find((layout) => matchMedia(PHONE_QUERIES[layout]).matches) ?? null;

/** The phone layout, kept up to date when the screen turns or the window resizes; null on tablets and computers. */
export function usePhone(): PhoneLayout | null {
  const [layout, setLayout] = useState(phoneLayout);
  useEffect(() => {
    const update = () => setLayout(phoneLayout());
    const queries = LAYOUTS.map((l) => matchMedia(PHONE_QUERIES[l]));
    queries.forEach((q) => q.addEventListener('change', update));
    update(); // it may have turned since the first render
    return () => queries.forEach((q) => q.removeEventListener('change', update));
  }, []);
  return layout;
}

/** Whether this is the installed app on a tablet, kept up to date as its window is resized. */
function useTabletApp(): boolean {
  const read = () => runsAsApp() && matchMedia(TABLET_APP_QUERY).matches;
  const [tablet, setTablet] = useState(read);
  useEffect(() => {
    const update = () => setTablet(read());
    const query = matchMedia(TABLET_APP_QUERY);
    query.addEventListener('change', update);
    update(); // it may have turned since the first render
    return () => query.removeEventListener('change', update);
  }, []);
  return tablet;
}

/** The app-like layout, kept up to date; null for the site in a tablet's or computer's browser. */
export function useAppLayout(): AppLayout | null {
  const phone = usePhone();
  const tablet = useTabletApp();
  return phone ?? (tablet ? 'tablet' : null);
}
