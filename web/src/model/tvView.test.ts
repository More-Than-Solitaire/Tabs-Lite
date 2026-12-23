import { describe, expect, it } from 'vitest';
import { newCastCode, formatCastCode, msUntilRenew, CAST_CODE_ALPHABET, PAIRING_LIFETIME_MS, RENEW_BEFORE_MS } from './castCode';
import { autoscrollPxPerSecond, clampFontSize, normalizeSteps, parseCustomization, pxPerDp, simplifyFromCommand } from './tvView';

describe('cast codes', () => {
  it('makes six characters from the alphabet, skipping bytes that would favor some', () => {
    const bytes = [255, 0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10];
    const code = newCastCode((b) => b.map((_, i) => bytes[i] ?? 0));
    expect(code).toBe('234567');
    expect(newCastCode()).toMatch(new RegExp(`^[${CAST_CODE_ALPHABET}]{6}$`));
  });

  it('shows a code in two halves', () => {
    expect(formatCastCode('ABC234')).toBe('ABC 234');
  });

  it('renews a code a minute before it expires', () => {
    const now = 1_000_000;
    expect(msUntilRenew(now + PAIRING_LIFETIME_MS, now)).toBe(PAIRING_LIFETIME_MS - RENEW_BEFORE_MS);
    expect(msUntilRenew(now + 10, now)).toBe(0);
  });
});

describe('the TV view', () => {
  it('treats the window as a 540 dp tall TV screen', () => {
    expect(pxPerDp(1080)).toBe(2);
    expect(pxPerDp(300)).toBe(1);
  });

  it("autoscrolls at the app's speeds", () => {
    // the middle of the slider is 17.2 ms per reference pixel of 1/2.75 dp
    expect(autoscrollPxPerSecond(0.5, 2.75)).toBeCloseTo(1000 / 17.2);
    expect(autoscrollPxPerSecond(1, 2.75)).toBeCloseTo(1000 / 1.8);
    expect(autoscrollPxPerSecond(0, 2)).toBe(0);
    expect(autoscrollPxPerSecond(0.2, 2)).toBeLessThan(autoscrollPxPerSecond(0.3, 2));
  });

  it('keeps text sizes in range', () => {
    expect(clampFontSize(100)).toBe(42);
    expect(clampFontSize(1)).toBe(6);
    expect(clampFontSize(20)).toBe(20);
  });

  it('reads simplify commands as the app does', () => {
    expect(simplifyFromCommand(false, 2, undefined)).toBeNull();
    expect(simplifyFromCommand(true, undefined, undefined)).toEqual({ level: 1, customization: null });
    expect(simplifyFromCommand(true, 9, undefined)).toEqual({ level: 4, customization: null });
    expect(simplifyFromCommand(true, 2, '{"added":["DOM7","Nonsense"],"keepBass":true}')).toEqual({
      level: 2,
      customization: { added: ['DOM7'], removed: [], keepBass: true, keepRepeats: null },
    });
    expect(parseCustomization('not json')).toBeNull();
  });

  it('transposes by the 0 to 11 half steps the app sends', () => {
    expect(normalizeSteps(-1)).toBe(11);
    expect(normalizeSteps(14)).toBe(2);
  });
});
