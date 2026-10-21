import type { App } from 'vue';
import type { AdminPlatformAccountDetail } from '../api/platform-account-admin.api';

import { createApp, h, nextTick } from 'vue';
import { createMemoryHistory, createRouter, RouterView } from 'vue-router';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';

import PlatformAccountDetailView from './PlatformAccountDetailView.vue';

const api = vi.hoisted(() => ({
  permissions: vi.fn(),
  detail: vi.fn(),
  list: vi.fn(),
  save: vi.fn(),
  platforms: vi.fn(),
}));
vi.mock('#/features/admin', () => ({
  getCurrentAdminPermissions: api.permissions,
}));
vi.mock('../api/platform-account-admin.api', () => ({
  getAdminPlatformAccount: api.detail,
  listAdminPlatformAccounts: api.list,
  saveAdminPlatformAccount: api.save,
  uploadAdminAccountAvatar: vi.fn(),
}));
vi.mock('../api/social-platform.api', () => ({
  listSocialPlatforms: api.platforms,
  getSocialPlatform: vi.fn(),
}));
vi.mock('@vben/common-ui', () => ({
  Page: { template: '<main><slot /></main>' },
}));
vi.mock('#/features/publish', () => ({
  ACCOUNT_PUBLISH_CONTENT_LABELS: { article: '图文', image: '图片' },
  AccountPublishAdminPanel: { template: '<div>发布记录</div>' },
}));

let app: App | undefined;
const target: AdminPlatformAccountDetail = {
  id: '9007199254740993',
  workspaceId: '11',
  workspaceName: '运营团队',
  workspaceDefault: true,
  createUserId: '9',
  updateUserId: null,
  platformKey: 'wechat_mp',
  platformName: '微信公众号',
  platformLogoUrl: null,
  name: '账号原名称',
  avatarUrl: null,
  authorName: '原署名',
  externalAccountId: 'original',
  supportedContentTypes: ['article'],
  platformDeclaredContentTypes: ['article', 'image'],
  preferredContentTypes: null,
  publishStatistics: null,
  identityBinding: 'userReported',
  authStatus: 'configured',
  status: 'active',
  version: '2',
  createTime: null,
  updateTime: null,
  identityVersion: 1,
  authVersion: 1,
  verifiedExternalIdentity: null,
  scopes: [],
  authExpiresAt: null,
  credentialConfigured: false,
  profile: {
    workspaceId: '11',
    accountId: '9007199254740993',
    identityVersion: 1,
    profileVersion: 0,
    schemaVersion: 3,
    source: null,
    profile: {
      positioning: '',
      domain: '',
      topics: [],
      audience: '',
      languageTag: '',
      writingPersona: '',
      writingStyle: '',
      visualStyle: '',
      constraints: null,
    },
    platformContentDefaults: {
      article: { targetWords: 1200, paragraphCount: 8, imageCount: 2 },
      image: {
        imageCount: 3,
        canvas: { mode: 'ratio', ratioWidth: 16, ratioHeight: 9 },
      },
    },
  },
  connectionParameters: null,
  connection: null,
};
function button(text: string, root: ParentNode = document) {
  return [...root.querySelectorAll<HTMLButtonElement>('button')].find(
    (item) => item.textContent?.replaceAll(/\s/g, '') === text,
  )!;
}
async function mountDetail() {
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      {
        name: 'SocialPlatformAccountDetail',
        path: '/accounts/:workspaceId/:accountId',
        component: PlatformAccountDetailView,
      },
      {
        name: 'SocialPlatformAccounts',
        path: '/accounts',
        component: { template: '<div>账号列表</div>' },
      },
    ],
  });
  await router.push(`/accounts/${target.workspaceId}/${target.id}`);
  await router.isReady();
  app = createApp({ render: () => h(RouterView) });
  app
    .use(router)
    .mount(document.body.appendChild(document.createElement('div')));
  await vi.waitFor(() =>
    expect(document.querySelector('h2')?.textContent).toBe(target.name),
  );
  return router;
}
beforeEach(() => {
  vi.resetAllMocks();
  api.permissions.mockResolvedValue({
    permissions: [
      'socialPlatform.account.read',
      'socialPlatform.account.edit',
    ].map((key) => ({ key })),
  });
  api.detail.mockImplementation(
    async (request: { workspaceId: string; accountId: string }) => ({
      ...target,
      workspaceId: request.workspaceId,
      id: request.accountId,
    }),
  );
});
afterEach(() => {
  app?.unmount();
  document.body.innerHTML = '';
});

describe('account detail and edit separation', () => {
  it('loads a direct URL without list access and follows an explicit account route change', async () => {
    const router = await mountDetail();
    expect(api.detail).toHaveBeenCalledWith(
      { workspaceId: '11', accountId: target.id },
      expect.any(AbortSignal),
    );
    expect(api.list).not.toHaveBeenCalled();
    expect(api.platforms).not.toHaveBeenCalled();
    expect(document.querySelector('.ant-drawer')).toBeNull();
    expect(
      document.querySelector('[title="工作空间 ID：11"]')?.textContent,
    ).toBe('所属工作空间：运营团队');
    expect(document.querySelector('[role="tabpanel"] h3')?.textContent).toBe(
      '账号资料',
    );
    expect(document.body.textContent).not.toContain('未填写');
    expect(document.body.textContent).not.toContain('空间默认账号');
    expect(
      [...document.querySelectorAll('[role="tab"]')].map(
        (tab) => tab.textContent,
      ),
    ).toEqual(['基本信息', '账号画像', '作品发布']);
    await router.push('/accounts/12/42');
    await vi.waitFor(() =>
      expect(api.detail).toHaveBeenLastCalledWith(
        { workspaceId: '12', accountId: '42' },
        expect.any(AbortSignal),
      ),
    );
  });

  it('edits the selected account and confirms before discarding a draft', async () => {
    const router = await mountDetail();
    button('编辑账号').click();
    await vi.waitFor(() =>
      expect(document.querySelector('.ant-drawer input')).toBeTruthy(),
    );
    const drawer = document.querySelector('.ant-drawer')!;
    expect(
      [...drawer.querySelectorAll('[role="tab"]')].map(
        (tab) => tab.textContent,
      ),
    ).toEqual(['基本信息', '账号画像']);
    expect(drawer.textContent).not.toContain('维护原因');
    const avatarInput = drawer.querySelector<HTMLInputElement>('input[type="file"]')!;
    expect(avatarInput).toBeTruthy();
    expect(getComputedStyle(avatarInput).display).toBe('none');
    const pickAvatar = vi.spyOn(avatarInput, 'click');
    button('上传头像', drawer).click();
    expect(pickAvatar).toHaveBeenCalledOnce();
    const name = drawer.querySelector<HTMLInputElement>(
      '#admin-account-record_name',
    )!;
    name.value = '未保存名称';
    name.dispatchEvent(new Event('input', { bubbles: true }));
    await nextTick();
    button('取消', drawer).click();
    await vi.waitFor(() =>
      expect(document.querySelector('.ant-modal-confirm')).toBeTruthy(),
    );
    button('继续编辑', document.querySelector('.ant-modal-confirm')!).click();
    await vi.waitFor(
      () => expect(document.querySelector('.ant-modal-confirm')).toBeNull(),
      { timeout: 3000 },
    );
    expect(name.value).toBe('未保存名称');
    const leaving = router.push('/accounts');
    await vi.waitFor(() =>
      expect(document.querySelector('.ant-modal-confirm')).toBeTruthy(),
    );
    button('继续编辑', document.querySelector('.ant-modal-confirm')!).click();
    await leaving;
    await vi.waitFor(
      () => expect(document.querySelector('.ant-modal-confirm')).toBeNull(),
      { timeout: 3000 },
    );
    expect(router.currentRoute.value.name).toBe('SocialPlatformAccountDetail');
    expect(name.value).toBe('未保存名称');
    button('取消', drawer).click();
    await vi.waitFor(() =>
      expect(document.querySelector('.ant-modal-confirm')).toBeTruthy(),
    );
    button('放弃修改', document.querySelector('.ant-modal-confirm')!).click();
    await vi.waitFor(() =>
      expect(document.querySelector('.ant-drawer-open')).toBeNull(),
    );
    expect(document.querySelector('h2')?.textContent).toBe(target.name);
    expect(api.save).not.toHaveBeenCalled();
  });

  it('shows platform-supported forms with inherited defaults and allows profile editing', async () => {
    await mountDetail();
    const profileTab = [
      ...document.querySelectorAll<HTMLElement>('[role="tab"]'),
    ].find((tab) => tab.textContent === '账号画像')!;
    profileTab.click();
    await nextTick();
    expect(document.body.textContent).toContain('1200');
    expect(document.body.textContent).not.toContain('暂无建议');
    const types = [...document.querySelectorAll('[role="tab"]')].map(
      (tab) => tab.textContent,
    );
    expect(types).toContain('图文');
    expect(types).toContain('图片');
    expect(types).not.toContain('视频');
    expect(types).not.toContain('音频');
    button('编辑账号').click();
    await vi.waitFor(() =>
      expect(
        document.querySelector('#admin-account-record_profile_positioning'),
      ).toBeTruthy(),
    );
    const position = document.querySelector<HTMLTextAreaElement>(
      '#admin-account-record_profile_positioning',
    )!;
    position.value = '专注新手的学习账号';
    position.dispatchEvent(new Event('input', { bubbles: true }));
    await nextTick();
    expect(
      document.querySelector<HTMLInputElement>('#account-article-targetWords')
        ?.value,
    ).toBe('1200');
    api.save.mockResolvedValue({
      ...target,
      profile: {
        ...target.profile,
        profile: { ...target.profile!.profile, positioning: position.value },
      },
    });
    button('保存', document.querySelector('.ant-drawer')!).click();
    await vi.waitFor(() => expect(api.save).toHaveBeenCalled());
    expect(api.save.mock.lastCall?.[0].preferences.profile.positioning).toBe(
      '专注新手的学习账号',
    );
    expect(
      api.save.mock.lastCall?.[0].preferences.profile.contentDefaults,
    ).toEqual({});
  }, 15_000);

  it('allows reading without an edit button for read-only administrators', async () => {
    api.permissions.mockResolvedValue({
      permissions: [{ key: 'socialPlatform.account.read' }],
    });
    await mountDetail();
    expect(button('编辑账号')).toBeUndefined();
    expect(document.querySelector('.ant-drawer')).toBeNull();
  });
});
