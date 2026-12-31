import { describe, expect, it } from 'vitest';
import { scrubAccountIds, scrubBreadcrumb, scrubEvent, scrubMetric, scrubSpan, scrubUrl } from './scrub';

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

  it('drops the Firebase installation ID', () => {
    expect(scrubUrl('https://fcmregistrations.googleapis.com/v1/projects/tabslite/registrations/cFid_1-x')).toBe(
      'https://fcmregistrations.googleapis.com/v1/projects/tabslite/registrations/[installation]',
    );
    expect(scrubUrl('https://firebaseinstallations.googleapis.com/v1/projects/tabslite/installations/cFid_1-x/authTokens:generate')).toBe(
      'https://firebaseinstallations.googleapis.com/v1/projects/tabslite/installations/[installation]/authTokens:generate',
    );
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

describe('scrubSpan', () => {
  it('drops query strings, fragments and the user', () => {
    const span = scrubSpan({
      name: 'GET https://api.example.com/x?token=t',
      attributes: { 'url.full': 'https://tabslite.com/tab/1?invite=s', 'url.query': 'invite=s', 'user.id': 'uid', 'http.request.method': 'GET' },
    });
    expect(span).toEqual({ name: 'GET https://api.example.com/x', attributes: { 'url.full': 'https://tabslite.com/tab/1', 'http.request.method': 'GET' } });
  });
});

describe('installation IDs', () => {
  it('are taken out of span names and messages', () => {
    const url = 'https://firebaseinstallations.googleapis.com/v1/projects/tabslite/installations/';
    expect(scrubSpan({ name: `DELETE ${url}cFid` }).name).toBe(`DELETE ${url}[installation]`);
    expect(scrubAccountIds(`Couldn't reach ${url}cFid: 500`, [])).toBe(`Couldn't reach ${url}[installation]: 500`);
  });
});

describe('scrubMetric', () => {
  it('drops the user only', () => {
    expect(scrubMetric({ attributes: { 'user.id': 'uid', 'user.email': 'a@example.com', signed_in: true } }).attributes).toEqual({ signed_in: true });
    expect(scrubMetric({})).toEqual({});
  });
});

// the app's ErrorReportsTest has the same cases
describe('scrubAccountIds', () => {
  const uid = 'aB3dE5fG7hI9jK1lM3nO5pQ7rS9t';

  it('drops the IDs in Firestore paths', () => {
    expect(scrubAccountIds(`Write failed at entitlements/${uid}: PERMISSION_DENIED`, [])).toBe('Write failed at entitlements/[account]: PERMISSION_DENIED');
    expect(scrubAccountIds(`Write failed at tabs/t1/edits/${uid}`, [])).toBe('Write failed at tabs/t1/edits/[account]');
    expect(scrubAccountIds(`Listen for Query(notes/${uid}/tabs/t1) failed`, [])).toBe('Listen for Query(notes/[account]/tabs/t1) failed');
  });

  it("drops a known account's ID anywhere", () => {
    expect(scrubAccountIds(`Listen for Query(playlists where ownerUid==${uid}) failed`, [uid])).toBe('Listen for Query(playlists where ownerUid==[account]) failed');
  });

  it('keeps tab and playlist IDs', () => {
    expect(scrubAccountIds("Couldn't load tabs/t1 or playlists/p1", [uid])).toBe("Couldn't load tabs/t1 or playlists/p1");
  });
});
