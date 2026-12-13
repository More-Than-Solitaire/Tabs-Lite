import { useEffect } from 'preact/hooks';

/** Sets the browser tab's title to `title · Tabs Lite`. While `title` is null (still loading), it's left as it was. */
export function useTitle(title: string | null) {
  useEffect(() => {
    if (title !== null) document.title = `${title} · Tabs Lite`;
  }, [title]);
}
