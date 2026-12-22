import { describe, expect, it } from 'vitest';
import { openInAppUrl } from '../src/views/links';

/** The tabslite.com path an intent URL asks the app to open. */
const pathOf = (url: string) => url.slice('intent://tabslite.com'.length, url.indexOf('#'));

describe('Open in app', () => {
  it('opens the pages the app has a screen for', () => {
    for (const path of ['/tab/abc', '/tab/abc?invite=s', '/playlist/abc', '/tv', '/tv?code=ABCD', '/sign-in/?oobCode=x']) {
      expect(pathOf(openInAppUrl(path))).toBe(path);
    }
  });

  it('opens the home page of the app from the rest, whose links it leaves to the browser', () => {
    for (const path of ['/', '/dmca', '/search?q=oasis', '/tv/cast', '/account', '/playlists', '/sign-in']) {
      expect(pathOf(openInAppUrl(path))).toBe('/');
    }
  });
});
