import { useEffect, useState } from 'preact/hooks';
import { PHONE_QUERIES, type PhoneLayout } from '../../model/tabLayout';

const LAYOUTS = Object.keys(PHONE_QUERIES) as PhoneLayout[];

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
