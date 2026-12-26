import { describe, expect, it } from 'vitest';
import { codeApprovalError, formatTvCode, isCompleteTvCode, normalizeTvCode } from './tvCode';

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
    expect(codeApprovalError('functions/not-found', 'tv')).toContain('No TV is waiting');
    expect(codeApprovalError('functions/not-found', 'app')).not.toContain('TV');
    expect(codeApprovalError('functions/failed-precondition', 'tv')).toContain('already approved');
    expect(codeApprovalError(undefined, 'app')).toContain("Couldn't sign in");
  });
});
