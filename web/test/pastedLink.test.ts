import { describe, expect, it } from 'vitest';
import { pastedLinkPath } from '../src/model/pastedLink';

const path = (text: string) => pastedLinkPath(text, 'https://preview.web.app');

describe('pastedLinkPath', () => {
  it('opens tabs and playlists, with their invite and key', () => {
    expect(path('https://tabslite.com/tab/UG_123')).toBe('/tab/UG_123');
    expect(path(' https://tabslite.com/tab/UG_123?transpose=-2\n')).toBe('/tab/UG_123?transpose=-2');
    expect(path('https://tabslite.com/playlist/3f2a-77?invite=ab_C-d')).toBe('/playlist/3f2a-77?invite=ab_C-d');
    expect(path('https://tabslite.com/playlist/abc/#top')).toBe('/playlist/abc/');
  });

  it("takes www, this site's own host and links without https://", () => {
    expect(path('https://www.tabslite.com/tab/1')).toBe('/tab/1');
    expect(path('https://preview.web.app/tab/1')).toBe('/tab/1');
    expect(path('TabsLite.com/tab/1')).toBe('/tab/1');
  });

  it('finds the link in a message', () => {
    expect(path('Our setlist (https://tabslite.com/playlist/abc?invite=x_-).')).toBe('/playlist/abc?invite=x_-');
    expect(path('https://example.com/tab/9 or https://tabslite.com/tab/1, thanks')).toBe('/tab/1');
  });

  it('refuses other sites', () => {
    for (const link of [
      'https://example.com/tab/1',
      'https://tabslite.com.example.com/tab/1',
      'https://tabslite.com@example.com/tab/1',
      'https://example.com/https://tabslite.com.evil.org/tab/1',
      'https://evil-tabslite.com/tab/1',
      'https://tabslite.com:8080/tab/1',
      'javascript:alert(1)//tabslite.com/tab/1/2',
    ])
      expect(path(link), link).toBeNull();
  });

  it('refuses other pages, and what the router could not open', () => {
    for (const link of [
      '',
      'UG_123',
      'https://tabslite.com/',
      'https://tabslite.com/sign-in?oobCode=1',
      'https://tabslite.com/tab/',
      'https://tabslite.com/tab/1/more',
      'https://tabslite.com/tab/../account',
      'https://tabslite.com/tab/%E0%A4%A',
    ])
      expect(path(link), link).toBeNull();
  });
});
