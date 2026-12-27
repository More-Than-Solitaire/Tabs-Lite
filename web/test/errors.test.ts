import { describe, expect, it } from 'vitest';
import { errorCode, isCancelledSignIn, isDeniedOrMissing, isExpected, OfflineError, routeName } from '../src/model/errors';

describe('error codes', () => {
  it('reads the code of a Firebase error, and of nothing else', () => {
    expect(errorCode(Object.assign(new Error('no'), { code: 'permission-denied' }))).toBe('permission-denied');
    expect(errorCode(new Error('no'))).toBeUndefined();
    expect(errorCode(null)).toBeUndefined();
    expect(errorCode({ code: 7 })).toBeUndefined();
  });

  it('knows a sign-in the user gave up', () => {
    expect(isCancelledSignIn({ code: 'auth/popup-closed-by-user' })).toBe(true);
    expect(isCancelledSignIn({ code: 'auth/cancelled-popup-request' })).toBe(true);
    expect(isCancelledSignIn({ code: 'auth/popup-blocked' })).toBe(false);
    expect(isCancelledSignIn({ name: 'NotAllowedError', code: 'ERROR_PASSTHROUGH_SEE_CAUSE_PROPERTY' })).toBe(true);
    // the microphone's refusal has the same name
    expect(isCancelledSignIn(new DOMException('no', 'NotAllowedError'))).toBe(false);
  });

  it('knows a refusal from a failure', () => {
    expect(isDeniedOrMissing({ code: 'permission-denied' })).toBe(true);
    expect(isDeniedOrMissing({ code: 'not-found' })).toBe(true);
    expect(isDeniedOrMissing({ code: 'unavailable' })).toBe(false);
  });
});

describe('isExpected', () => {
  it('treats everything as expected while offline', () => {
    expect(isExpected(new Error('broken'), false)).toBe(true);
  });

  it('expects network failures, aborts and closed popups', () => {
    expect(isExpected(new TypeError('Failed to fetch'))).toBe(true);
    expect(isExpected(new TypeError('NetworkError when attempting to fetch resource.'))).toBe(true);
    expect(isExpected(new TypeError('Load failed'))).toBe(true);
    expect(isExpected(Object.assign(new Error('aborted'), { name: 'AbortError' }))).toBe(true);
    expect(isExpected(Object.assign(new Error('offline'), { code: 'unavailable' }))).toBe(true);
    expect(isExpected(Object.assign(new Error('closed'), { code: 'auth/popup-closed-by-user' }))).toBe(true);
    expect(isExpected(new OfflineError())).toBe(true);
    expect(isExpected(new Error('wrapped', { cause: new OfflineError() }))).toBe(true);
  });

  it('expects chunks from an older deploy failing to load', () => {
    expect(isExpected(new TypeError('Failed to fetch dynamically imported module: https://tabslite.com/assets/x.js'))).toBe(true);
    expect(isExpected(new TypeError('Importing a module script failed.'))).toBe(true);
  });

  it('follows causes', () => {
    expect(isExpected(new Error('wrapper', { cause: new TypeError('Failed to fetch') }))).toBe(true);
  });

  it('reports bugs', () => {
    expect(isExpected(new TypeError("Cannot read properties of undefined (reading 'content')"))).toBe(false);
    expect(isExpected(Object.assign(new Error('rules'), { code: 'permission-denied' }))).toBe(false);
    expect(isExpected(undefined)).toBe(false);
  });

  it('stops on a cause loop', () => {
    const a = new Error('a');
    const b = new Error('b', { cause: a });
    (a as { cause?: unknown }).cause = b;
    expect(isExpected(a)).toBe(false);
  });
});

describe('routeName', () => {
  it('replaces IDs', () => {
    expect(routeName('/tab/1234')).toBe('/tab/:id');
    expect(routeName('/song/abc/')).toBe('/song/:id');
    expect(routeName('/artist/7567-12')).toBe('/artist/:id');
    expect(routeName('/playlist/xyz')).toBe('/playlist/:id');
  });

  it('keeps other paths', () => {
    expect(routeName('/')).toBe('/');
    expect(routeName('/search')).toBe('/search');
    expect(routeName('/create/tab/')).toBe('/create/tab');
  });
});
