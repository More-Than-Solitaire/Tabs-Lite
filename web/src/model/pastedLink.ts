/** Reading a Tabs Lite link someone pasted, for the installed iOS app, which links elsewhere never open in. */
import { LINK_ORIGIN } from './sharing';

/** What a link has to lead to: one tab or one playlist */
const PATHS = /^\/(tab|playlist)\/([^/]+)\/?$/;
/** Links in a text, with or without `https://` */
const LINKS = /(?:https?:\/\/)?[\w.-]+(?::\d+)?\/(?:tab|playlist)\/[^\s<>"]+/gi;
/** What a sentence or brackets around a link leave at its end */
const TRAILING = /[.,;:!?)\]}'’”]+$/;

/** The path and parameters of the first link to a tab or playlist on Tabs Lite (or `origin`, this site's) in `text`, or null if it has none. */
export function pastedLinkPath(text: string, origin: string): string | null {
  const hosts = [LINK_ORIGIN, LINK_ORIGIN.replace('://', '://www.'), origin].map((o) => new URL(o).host);
  for (const [match] of text.matchAll(LINKS)) {
    const link = match.replace(TRAILING, '');
    try {
      const url = new URL(/^https?:/i.test(link) ? link : `https://${link}`);
      const id = PATHS.exec(url.pathname)?.[2];
      if (!id || !hosts.includes(url.host)) continue;
      decodeURIComponent(id); // the router decodes it too, and would throw while rendering
      return url.pathname + url.search;
    } catch {
      // not a link after all
    }
  }
  return null;
}
