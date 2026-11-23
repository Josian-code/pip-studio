import type { App } from 'vue';

import { createApp, h, nextTick, reactive } from 'vue';
import { Form } from 'ant-design-vue';
import { afterEach, describe, expect, it, vi } from 'vitest';

import { accountProfileDraft } from '../lib/account-preferences-form';
import AccountPreferencesPanel from './AccountPreferencesPanel.vue';
import {
  ACCOUNT_PROFILE_HELP,
  ACCOUNT_PROFILE_OPTIONS,
  ACCOUNT_PROFILE_LANGUAGE_OPTIONS,
} from '../config/account-preferences.constant';
import {
  ACCOUNT_PROFILE_OPTIONS as userOptions,
  ACCOUNT_PROFILE_LANGUAGE_OPTIONS as userLanguages,
} from '../../../../../../../frontend/src/features/account/config/account-profile-options';

vi.mock('#/features/publish', () => ({
  ACCOUNT_PUBLISH_CONTENT_LABELS: { article: '图文', image: '图片' },
}));

vi.mock('../api/platform-account-admin.api', () => ({
  getAdminAccountContentDomains: vi.fn(async () => [{ key: 'tech', label: '科技', enabled: true }]),
}));

let app: App | undefined;
afterEach(() => {
  app?.unmount();
  document.body.innerHTML = '';
});

async function mountPanel(editable = true) {
  const profile = reactive(accountProfileDraft());
  profile.domain = '传统木工修复';
  profile.writingStyle = '先讲现场问题，再给可复现的步骤';
  profile.mediaPreferences.text = { structure: '先说明适用边界，再展开论据' };
  app = createApp({
    render: () =>
      h(Form, { model: { profile }, name: 'profile-test' }, () =>
        h(AccountPreferencesPanel, {
          profile,
          editable,
          types: ['article', 'image'],
        }),
      ),
  });
  app.mount(document.body.appendChild(document.createElement('div')));
  await nextTick();
  return profile;
}

function input(id: string) {
  return document.getElementById(id) as HTMLInputElement;
}
async function choose(id: string, label: string) {
  const field = input(id);
  field.focus();
  field.value = label;
  field.dispatchEvent(new Event('input', { bubbles: true }));
  await nextTick();
  field
    .closest('.ant-select')!
    .querySelector('.ant-select-selector')!
    .dispatchEvent(new MouseEvent('mousedown', { bubbles: true }));
  await vi.waitFor(() =>
    expect(
      [
        ...document.querySelectorAll<HTMLElement>(
          '.ant-select-dropdown:not(.ant-select-dropdown-hidden) .ant-select-item-option-content',
        ),
      ].some((option) => option.textContent === label),
    ).toBe(true),
  );
  const option = [
    ...document.querySelectorAll<HTMLElement>(
      '.ant-select-dropdown:not(.ant-select-dropdown-hidden) .ant-select-item-option-content',
    ),
  ].find((item) => item.textContent === label)!;
  option.click();
  await nextTick();
}

describe('account profile suggestions', () => {
  it('keeps cross-platform suggestions aligned with the user editor', () => {
    expect(ACCOUNT_PROFILE_OPTIONS).toEqual(userOptions);
    expect(ACCOUNT_PROFILE_LANGUAGE_OPTIONS).toEqual(userLanguages);
  });
  it('shows field-specific guidance and only platform tabs without a type selector', async () => {
    await mountPanel();
    const help = document.querySelector<HTMLButtonElement>(
      'button[aria-label="账号定位填写说明"]',
    )!;
    help.focus();
    help.click();
    expect(document.activeElement).toBe(help);
    await vi.waitFor(() =>
      expect(document.querySelector('.ant-tooltip-inner')?.textContent).toBe(
        ACCOUNT_PROFILE_HELP.positioning,
      ),
    );
    expect(document.querySelectorAll('button[aria-label$="填写说明"]')).toHaveLength(1);
    expect(document.querySelector('input[type="checkbox"]')).toBeNull();
    expect([...document.querySelectorAll('[role="tab"]')].map((tab) => tab.textContent)).toEqual([
      '图文',
      '图片',
    ]);
    expect(document.body.textContent).not.toContain('常用形式');
  });

  it('preserves free text and supports choosing, replacing and clearing a suggested value', async () => {
    const profile = await mountPanel();
    expect(document.body.textContent).not.toContain('跟随平台');
    expect(input('profile-test_profile_domain').value).toBe('传统木工修复');
    expect(profile.writingStyle).toBe('先讲现场问题，再给可复现的步骤');
    await choose('profile-test_profile_domain', '科技');
    expect(profile.domain).toBe('科技');
    const field = input('profile-test_profile_domain');
    field.value = '开源硬件与创客教育';
    field.dispatchEvent(new Event('input', { bubbles: true }));
    await nextTick();
    expect(profile.domain).toBe('开源硬件与创客教育');
    field
      .closest('.ant-select')!
      .querySelector('.ant-select-clear')!
      .dispatchEvent(new MouseEvent('mousedown', { bubbles: true }));
    await nextTick();
    expect(profile.domain).toBe('');
    expect(profile.contentDefaults).toEqual({});
    expect(profile.constraints.mustPreserve).toEqual([]);
    expect(profile.constraints.avoidTerms).toEqual([]);
  });

  it('keeps multi-value topics as arrays and media expressions as strings', async () => {
    const profile = await mountPanel();
    await choose('profile-test_profile_topics', 'AI工具应用');
    await choose('profile-test_profile_topics', '家庭烘焙');
    expect(profile.topics).toEqual(['AI工具应用', '家庭烘焙']);
    const field = input('profile-test_profile_topics');
    field.value = '自定义维修栏目';
    field.dispatchEvent(new Event('input', { bubbles: true }));
    await nextTick();
    field.dispatchEvent(
      new KeyboardEvent('keydown', {
        key: 'Enter',
        keyCode: 13,
        bubbles: true,
      }),
    );
    await nextTick();
    expect(profile.topics).toContain('自定义维修栏目');
    const writing = document.querySelector<HTMLTextAreaElement>('[aria-label="自定义写法或大纲"]')!;
    expect(writing.value).toBe('先讲现场问题，再给可复现的步骤；先说明适用边界，再展开论据');
    writing.value = '先给判断，再解释步骤';
    writing.dispatchEvent(new Event('input', { bubbles: true }));
    await nextTick();
    expect(profile.writingStyle).toBe('先给判断，再解释步骤');
    expect(profile.mediaPreferences.text?.structure).toBeNull();
  });

  it('keeps read-only details free of editable dropdowns', async () => {
    await mountPanel(false);
    expect(document.body.textContent).toContain('传统木工修复');
    expect(document.body.textContent).not.toContain('跟随平台');
    expect(document.querySelector('input, textarea')).toBeNull();
  });
});
