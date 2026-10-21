import { describe, expect, it } from 'vitest';

import { resolveSocialPlatformLogoUrl } from './social-platform-logo';

describe('social platform logo references', () => {
  it('uses built-in assets when a seeded platform has no Logo and honors custom images', () => {
    expect(resolveSocialPlatformLogoUrl(null, '/pip/admin-dev/', 'douyin')).toBe('/pip/assets/images/platform-logos/抖音.png');
    expect(resolveSocialPlatformLogoUrl('https://cdn.example.com/custom.png', '/pip/admin/', 'douyin')).toBe('https://cdn.example.com/custom.png');
    expect(resolveSocialPlatformLogoUrl(null, '/pip/admin/', 'unknown')).toBeUndefined();
  });
  it('preserves public URLs and explicit origin paths', () => {
    for (const source of ['https://cdn.example.com/logo.png', '/pip/assets/images/logo.png']) {
      expect(resolveSocialPlatformLogoUrl(source, '/pip/admin/')).toBe(source);
    }
  });

  it.each(['/pip/admin/', '/pip/admin-dev/'])(
    'uses the frontend static context from %s',
    (baseUrl) => {
      expect(resolveSocialPlatformLogoUrl('assets/images/platform-logos/TikTok.png', baseUrl))
        .toBe('/pip/assets/images/platform-logos/TikTok.png');
      expect(resolveSocialPlatformLogoUrl('platform-logos/TikTok.png', baseUrl))
        .toBe('/pip/assets/images/platform-logos/TikTok.png');
    },
  );

  it('leaves empty references and opaque storage keys to the existing icon fallback', () => {
    for (const source of [null, undefined, '', '   ', 'workspace/11/assets/logo.png']) {
      expect(resolveSocialPlatformLogoUrl(source, '/pip/admin/')).toBeUndefined();
    }
  });
});
