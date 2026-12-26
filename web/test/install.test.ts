import { describe, expect, it } from 'vitest';
import { installOffer, isIosBrowser, type InstallSituation } from '../src/model/install';

const ready: InstallSituation = {
  installed: false,
  dismissed: false,
  isPlus: false,
  favorites: 3,
  path: '/favorites',
  canPrompt: true,
  ios: false,
  android: false,
  appBannerDismissed: false,
};

describe('installOffer', () => {
  it("uses the browser's dialog, or the steps on iOS", () => {
    expect(installOffer(ready)).toBe('prompt');
    expect(installOffer({ ...ready, canPrompt: false, ios: true })).toBe('steps');
    expect(installOffer({ ...ready, canPrompt: false })).toBeNull();
  });

  it('waits for a few favorites, and stays away once installed or dismissed', () => {
    expect(installOffer({ ...ready, favorites: 2 })).toBeNull();
    expect(installOffer({ ...ready, installed: true })).toBeNull();
    expect(installOffer({ ...ready, dismissed: true })).toBeNull();
  });

  it('is offered to Pro accounts whatever they have saved, also where they bought it', () => {
    const pro = { ...ready, isPlus: true, favorites: 0 };
    expect(installOffer(pro)).toBe('prompt');
    expect(installOffer({ ...pro, path: '/account' })).toBe('prompt');
    expect(installOffer({ ...pro, path: '/tab/UG_1' })).toBeNull();
    expect(installOffer({ ...pro, dismissed: true })).toBeNull();
    expect(installOffer({ ...ready, path: '/account' })).toBeNull();
  });

  it('comes after the Android app has been turned down', () => {
    expect(installOffer({ ...ready, android: true })).toBeNull();
    expect(installOffer({ ...ready, android: true, appBannerDismissed: true })).toBe('prompt');
  });

  it('only shows on the home and library pages', () => {
    for (const path of ['/', '/favorites', '/favorites/', '/playlists']) expect(installOffer({ ...ready, path })).toBe('prompt');
    for (const path of ['/tab/UG_1', '/playlist/abc', '/settings', '/search']) expect(installOffer({ ...ready, path })).toBeNull();
  });
});

describe('isIosBrowser', () => {
  const iphone = 'Mozilla/5.0 (iPhone; CPU iPhone OS 18_0 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko)';
  const mac = 'Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.0 Safari/605.1.15';

  it('knows iPhones, and iPads that say they are Macs', () => {
    expect(isIosBrowser(`${iphone} Version/18.0 Mobile/15E148 Safari/604.1`, 5)).toBe(true);
    expect(isIosBrowser(mac, 5)).toBe(true);
    expect(isIosBrowser(mac, 0)).toBe(false);
  });

  it("leaves out apps' built-in browsers, which can't add to the Home Screen", () => {
    expect(isIosBrowser(`${iphone} Mobile/15E148 Instagram 300.0`, 5)).toBe(false);
  });
});
