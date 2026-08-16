import { describe, expect, it } from 'vitest';

import routes from './modules/profile';

describe('profile route', () => {
  it('keeps personal center hidden from the sidebar while allowing admin access', () => {
    const [profileRoute] = routes;

    expect(profileRoute).toMatchObject({
      name: 'Profile',
      path: '/profile',
      meta: {
        authority: ['admin'],
        hideInMenu: true,
      },
    });
  });
});
