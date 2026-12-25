import { afterEach, describe, expect, it, vi } from 'vitest';
import { contentPageFor } from '../src/views/ContentPage';

// The router reads `location` on load, which the Node test environment doesn't have
vi.mock('../src/router', () => ({ scrollToAnchor: () => {} }));

describe('contentPageFor', () => {
  const hasOwn = Object.hasOwn;
  afterEach(() => {
    Object.hasOwn = hasOwn;
  });

  it('maps old and new paths to their page, ignoring case', () => {
    expect(contentPageFor('/dmca')).toBe('dmca');
    expect(contentPageFor('/terms')).toBe('terms');
    expect(contentPageFor('/Privacy.html')).toBe('privacy');
    expect(contentPageFor('/delete-account/')).toBe('delete-account');
  });

  it('ignores unknown paths and inherited object properties', () => {
    expect(contentPageFor('/nope')).toBeNull();
    expect(contentPageFor('/constructor')).toBeNull();
    expect(contentPageFor('/toString')).toBeNull();
  });

  it('works in browsers without Object.hasOwn', () => {
    // Chrome before 93 (Sentry WEB-5)
    (Object as { hasOwn?: unknown }).hasOwn = undefined;
    expect(contentPageFor('/dmca')).toBe('dmca');
  });
});
