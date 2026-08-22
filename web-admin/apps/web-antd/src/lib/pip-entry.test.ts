import { describe, expect, it } from 'vitest';

import { getPipAssetUrl, getPipFrontendBase } from './pip-entry';

describe('Pip entry paths', () => {
  it.each(['/pip/admin/', '/pip/admin-dev/'])(
    'strips the admin entry from %s',
    (baseUrl) => {
      expect(getPipFrontendBase(baseUrl)).toBe('/pip/');
    },
  );

  it('resolves frontend static assets from the admin entry', () => {
    expect(
      getPipAssetUrl(
        'assets/images/platform-logos/catalog/v2ex-brand-1024.png',
        '/pip/admin/',
      ),
    ).toBe('/pip/assets/images/platform-logos/catalog/v2ex-brand-1024.png');
    expect(
      getPipAssetUrl('https://cdn.example.com/logo.png', '/pip/admin/'),
    ).toBe('https://cdn.example.com/logo.png');
  });
});
