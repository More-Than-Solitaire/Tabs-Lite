import { beforeEach, expect, it, vi } from 'vitest';

const account = vi.hoisted(() => ({ isAdmin: true, call: vi.fn() }));
const reportError = vi.hoisted(() => vi.fn());
vi.mock('../src/account/account', () => ({
  getAccount: () => ({ isAdmin: account.isAdmin }),
  callFunction: (...args: unknown[]) => account.call(...args),
}));
vi.mock('../src/sentry', () => ({ countMetric: vi.fn(), failureOutcome: () => 'error', reportError }));

import { publishSubmission } from '../src/data/publish';

beforeEach(() => {
  account.isAdmin = true;
  account.call.mockReset();
  reportError.mockReset();
});

it("publishes an admin's submission", async () => {
  account.call.mockResolvedValue({ published: true });
  expect(await publishSubmission('fix', 't1')).toBe(true);
  expect(account.call).toHaveBeenCalledWith('publishSubmission', { kind: 'fix', tabId: 't1' });
});

it('leaves it waiting for review if publishing fails, or the tab it fixes waits itself', async () => {
  account.call.mockRejectedValue(new Error('internal'));
  expect(await publishSubmission('tab', 't1')).toBe(false);
  expect(reportError).toHaveBeenCalledOnce();
  account.call.mockResolvedValue({ published: false });
  expect(await publishSubmission('fix', 't1')).toBe(false);
});

it("doesn't ask the backend for anyone else", async () => {
  account.isAdmin = false;
  expect(await publishSubmission('tab', 't1')).toBe(false);
  expect(account.call).not.toHaveBeenCalled();
});
