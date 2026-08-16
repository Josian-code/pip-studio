import { describe, expect, it } from 'vitest';

import { getPipFrontendBase } from './pip-entry';

describe('Pip entry paths', () => {
  it.each(['/pip/admin/', '/pip/admin-dev/'])(
    'strips the admin entry from %s',
    (baseUrl) => {
      expect(getPipFrontendBase(baseUrl)).toBe('/pip/');
    },
  );
});
