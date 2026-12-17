import { describe, expect, it } from 'vitest';
import { formatTvCode, isCompleteTvCode, normalizeTvCode, tvApprovalError } from './tvCode';

describe('TV sign-in codes', () => {
  it('reads a code however it was typed', () => {
    expect(normalizeTvCode(' bcdf-ghjk ')).toBe('BCDFGHJK');
    expect(normalizeTvCode('BCDF GHJK LMN')).toBe('BCDFGHJK');
    expect(isCompleteTvCode('BCDF-GHJ')).toBe(false);
    expect(isCompleteTvCode('bcdfghjk')).toBe(true);
  });

  it('shows a whole code in two halves', () => {
    expect(formatTvCode('BCDFGHJK')).toBe('BCDF-GHJK');
    expect(formatTvCode('BCD')).toBe('BCD');
  });

  it('explains a refused code', () => {
    expect(tvApprovalError('functions/not-found')).toContain('No TV is waiting');
    expect(tvApprovalError('functions/failed-precondition')).toContain('already approved');
    expect(tvApprovalError(undefined)).toContain("Couldn't sign in");
  });
});
