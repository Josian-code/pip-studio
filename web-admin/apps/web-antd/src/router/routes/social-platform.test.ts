import { describe, expect, it } from 'vitest';
import { createMemoryHistory, createRouter } from 'vue-router';

import { generateAccessible } from '@vben/access';

import routes from './modules/social-platform';

describe('social media management route nesting', () => {
  it('keeps existing platform, account and scene URLs and name links under the common parent', () => {
    const router = createRouter({ history: createMemoryHistory(), routes });
    const platform = router.resolve({ name: 'SocialPlatformManagement' });
    expect(platform.path).toBe('/admin/social-platform');
    expect(platform.matched.map((item) => item.name)).toEqual([
      'SocialMediaManagement',
      'SocialPlatformManagement',
    ]);
    const accounts = router.resolve('/admin/social-platform/accounts');
    expect(accounts.name).toBe('SocialPlatformAccounts');
    expect(accounts.matched.map((item) => item.name)).toEqual([
      'SocialMediaManagement',
      'SocialPlatformAccounts',
    ]);
    expect(accounts.meta.hideInMenu).not.toBe(true);
    const accountDetail = router.resolve({
      name: 'SocialPlatformAccountDetail',
      params: { workspaceId: '11', accountId: '9007199254740993' },
    });
    expect(accountDetail.path).toBe('/admin/social-platform/accounts/11/9007199254740993');
    expect(accountDetail.meta.hideInMenu).toBe(true);
    expect(accountDetail.meta.activePath).toBe('/admin/social-platform/accounts');
    const detail = router.resolve({ name: 'SocialPlatformDetail', params: { platformKey: 'douyin' } });
    expect(detail.path).toBe('/admin/social-platform/detail/douyin');
    expect(detail.meta.hideInMenu).toBe(true);
    expect(detail.meta.activePath).toBe('/admin/social-platform');
    const scene = router.resolve({
      name: 'SocialPlatformScene',
      params: { sceneKey: 'douyin.video.submit' },
    });
    expect(scene.path).toBe('/admin/social-platform/scene/douyin.video.submit');
    expect(scene.meta.hideInMenu).toBe(true);
    expect(scene.meta.activePath).toBe('/admin/social-platform');
  });
});

describe('social media management route responsibilities', () => {
  async function generate(permissions: string[]) {
    const router = createRouter({
      history: createMemoryHistory(),
      routes: [],
    });
    return generateAccessible('frontend', {
      roles: ['admin', ...permissions],
      router,
      routes,
    });
  }

  it('shows both management entries when both read responsibilities exist', async () => {
    const { accessibleMenus, accessibleRoutes } = await generate([
      'socialPlatform.read',
      'socialPlatform.account.read',
    ]);

    expect(accessibleMenus[0]?.children?.map((menu) => menu.path)).toEqual([
      '/admin/social-platform',
      '/admin/social-platform/accounts',
    ]);
    expect(accessibleRoutes[0]?.redirect).toBe('/admin/social-platform');
    expect(accessibleRoutes[0]?.children?.map((route) => route.name)).toEqual([
      'SocialPlatformManagement',
      'SocialPlatformAccounts',
      'SocialPlatformAccountDetail',
      'SocialPlatformDetail',
      'SocialPlatformScene',
    ]);
  });

  it('keeps cross Workspace account reading out of catalog-only menus and routes', async () => {
    const { accessibleMenus, accessibleRoutes } = await generate([
      'socialPlatform.read',
    ]);

    expect(accessibleMenus[0]?.children?.map((menu) => menu.path)).toEqual([
      '/admin/social-platform',
    ]);
    expect(accessibleRoutes[0]?.children?.map((route) => route.name)).toEqual([
      'SocialPlatformManagement',
      'SocialPlatformDetail',
      'SocialPlatformScene',
    ]);
  });

  it('redirects an account-only reader to the permitted account entry', async () => {
    const { accessibleMenus, accessibleRoutes } = await generate([
      'socialPlatform.account.read',
    ]);

    expect(accessibleMenus[0]?.children?.map((menu) => menu.path)).toEqual([
      '/admin/social-platform/accounts',
    ]);
    expect(accessibleRoutes[0]?.children?.map((route) => route.name)).toEqual([
      'SocialPlatformAccounts',
      'SocialPlatformAccountDetail',
    ]);
    expect(accessibleRoutes[0]?.redirect).toBe(
      '/admin/social-platform/accounts',
    );
  });

  it('does not infer social media reading from an admin or an edit responsibility', async () => {
    for (const permissions of [[], ['socialPlatform.config.edit']]) {
      const { accessibleMenus, accessibleRoutes } = await generate(permissions);
      expect(accessibleMenus).toEqual([]);
      expect(accessibleRoutes).toEqual([]);
    }
  });
});
