import { describe, expect, it } from 'vitest';
import { scrubBreadcrumb, scrubEvent, scrubUrl } from './scrub';

describe('scrubUrl', () => {
  it('drops the query string', () => {
    expect(scrubUrl('https://tabslite.com/playlist/abc?invite=secret')).toBe('https://tabslite.com/playlist/abc');
  });

  it('drops the fragment', () => {
    expect(scrubUrl('https://tabslite.com/account#oobCode=123')).toBe('https://tabslite.com/account');
  });

  it('drops an email sign-in code', () => {
    expect(scrubUrl('https://tabslite.com/?apiKey=k&oobCode=code&mode=signIn')).toBe('https://tabslite.com/');
  });

  it('leaves a URL without either alone', () => {
    expect(scrubUrl('https://tabslite.com/tab/123')).toBe('https://tabslite.com/tab/123');
    expect(scrubUrl('/tab/123')).toBe('/tab/123');
  });
});

describe('scrubEvent', () => {
  it('cleans the request, breadcrumbs and spans', () => {
    const event = scrubEvent({
      request: { url: 'https://tabslite.com/tab/1?invite=s', query_string: 'invite=s', headers: { Referer: 'https://tabslite.com/?oobCode=x', Accept: '*/*' }, cookies: { a: 'b' } },
      breadcrumbs: [
        { data: { from: '/a?invite=s', to: '/b#frag', other: '?keep' } },
        { data: { url: 'https://api.example.com/x?token=t', 'http.query': '?token=t' } },
      ],
      spans: [{ description: 'GET https://api.example.com/x?token=t', data: { 'http.url': 'https://api.example.com/x?token=t' } }],
    });
    expect(event.request).toEqual({ url: 'https://tabslite.com/tab/1', headers: { Referer: 'https://tabslite.com/', Accept: '*/*' } });
    expect(event.breadcrumbs?.[0].data).toEqual({ from: '/a', to: '/b', other: '?keep' });
    expect(event.breadcrumbs?.[1].data).toEqual({ url: 'https://api.example.com/x' });
    expect(event.spans?.[0]).toEqual({ description: 'GET https://api.example.com/x', data: { 'http.url': 'https://api.example.com/x' } });
  });

  it('copes with an event that has none of them', () => {
    expect(scrubEvent({})).toEqual({});
  });
});

describe('scrubBreadcrumb', () => {
  it('cleans the urls in its data', () => {
    expect(scrubBreadcrumb({ data: { to: '/playlist/a?invite=s' } }).data).toEqual({ to: '/playlist/a' });
  });
});
