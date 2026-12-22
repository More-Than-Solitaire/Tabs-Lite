import { describe, expect, it } from 'vitest';
import { feedbackEmailUrl, feedbackResult, MAX_SCREENSHOT_BYTES, screenshotProblem } from '../src/model/feedback';

describe('screenshotProblem', () => {
  it('takes images up to the limit', () => {
    expect(screenshotProblem({ type: 'image/png', size: MAX_SCREENSHOT_BYTES })).toBeNull();
    expect(screenshotProblem({ type: 'image/png', size: MAX_SCREENSHOT_BYTES + 1 })).toMatch(/too big/);
  });

  it('refuses other files', () => {
    expect(screenshotProblem({ type: 'application/pdf', size: 10 })).toMatch(/images/);
    expect(screenshotProblem({ type: '', size: 10 })).toMatch(/images/);
  });
});

describe('feedbackResult', () => {
  it('is sent only when Sentry accepted it', () => {
    expect(feedbackResult(200, true)).toBe('sent');
    expect(feedbackResult(403, true)).toBe('failed');
    expect(feedbackResult(429, true)).toBe('failed');
  });

  it('waits for a connection offline, but fails when something blocks it online', () => {
    expect(feedbackResult(undefined, false)).toBe('queued');
    expect(feedbackResult(undefined, true)).toBe('failed');
  });
});

describe('feedbackEmailUrl', () => {
  it('names the tab in the subject', () => {
    expect(feedbackEmailUrl('a@example.com')).toBe('mailto:a@example.com?subject=Tabs%20Lite%20feedback');
    expect(feedbackEmailUrl('a@example.com', '123')).toBe('mailto:a@example.com?subject=Tabs%20Lite%20feedback%20(tab%20123)');
  });
});
