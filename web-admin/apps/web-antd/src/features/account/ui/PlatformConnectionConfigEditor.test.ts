import type { App } from 'vue';
import type { PlatformConnectionConfig } from '../api/social-platform.api';

import { afterEach, describe, expect, it, vi } from 'vitest';
import { createApp, h, nextTick, ref } from 'vue';

import { createPlatformConnectionMethod, upgradePlatformConnectionConfig } from '../lib/platform-connection-config';
import PlatformConnectionConfigEditor from './PlatformConnectionConfigEditor.vue';

vi.mock('../api/social-platform.api', () => ({
  listAccountConnectionStrategies: vi.fn(async () => []),
}));

let app: App | undefined;
afterEach(() => {
  app?.unmount();
  document.body.innerHTML = '';
});

async function mountEditor(disabled = false, initial?: PlatformConnectionConfig) {
  const value = ref<PlatformConnectionConfig>(initial || {
    schemaVersion: 1,
    methods: (['oauth', 'qrcode', 'localSession'] as const).map(createPlatformConnectionMethod),
  });
  const update = vi.fn((next: PlatformConnectionConfig) => { value.value = next; });
  app = createApp({ render: () => h(PlatformConnectionConfigEditor, {
    value: value.value, disabled, 'onUpdate:value': update,
  }) });
  app.mount(document.body.appendChild(document.createElement('div')));
  await nextTick();
  return { value, update };
}

function tabs() { return [...document.querySelectorAll<HTMLElement>('.ant-tabs-tab')]; }
function button(text: string, root: ParentNode = document) {
  return [...root.querySelectorAll<HTMLButtonElement>('button')].find((item) => item.textContent?.replaceAll(/\s/g, '') === text)!;
}
async function requestDelete(index: number) {
  const remove = tabs()[index]!.querySelector<HTMLButtonElement>('.ant-tabs-tab-remove')!;
  expect(remove.querySelector('.lucide-trash2, .lucide-trash-2')).toBeTruthy();
  remove.click();
  await vi.waitFor(() => expect(document.querySelector('.ant-modal-confirm')).toBeTruthy());
}
async function resolveDelete(action: '取消' | '删除') {
  button(action, document.querySelector('.ant-modal-confirm')!).click();
  await vi.waitFor(() => expect(document.querySelector('.ant-modal-confirm')).toBeNull());
  await nextTick();
}
async function closeTab(index: number) {
  await requestDelete(index);
  await resolveDelete('删除');
}
describe('connection method editor', () => {
  it('requires confirmation and cancels without changing methods or focus', async () => {
    const { value, update } = await mountEditor();
    const before = JSON.parse(JSON.stringify(value.value.methods));
    await requestDelete(1);
    expect(value.value.methods).toEqual(before);
    expect(document.querySelector('.ant-modal-confirm')?.textContent).toContain('已有账号及其凭据不会被删除');
    await resolveDelete('取消');
    expect(value.value.methods).toEqual(before);
    expect(update).not.toHaveBeenCalled();
    expect(tabs()[0]!.classList.contains('ant-tabs-tab-active')).toBe(true);
  });

  it('deletes an inactive method without changing the active editor', async () => {
    const { value } = await mountEditor();
    expect(document.body.textContent).not.toContain('删除此方式');
    await closeTab(1);
    expect(value.value.methods.map((method) => method.type)).toEqual(['oauth', 'localSession']);
    expect(tabs()[0]!.classList.contains('ant-tabs-tab-active')).toBe(true);
    expect(document.querySelector<HTMLInputElement>('input.ant-input')?.value).toBe(value.value.methods[0]!.displayName);
  });

  it('selects a remaining method when deleting the active tab and handles deleting the last tab', async () => {
    const { value, update } = await mountEditor();
    tabs()[1]!.querySelector<HTMLElement>('[role="tab"]')!.click();
    await nextTick();
    await closeTab(1);
    expect(tabs()[0]!.classList.contains('ant-tabs-tab-active')).toBe(true);
    await closeTab(0);
    expect(document.querySelector<HTMLInputElement>('input.ant-input')?.value).toBe(value.value.methods[0]!.displayName);
    await closeTab(0);
    expect(value.value.methods).toEqual([]);
    expect(update).toHaveBeenCalledTimes(3);
    expect(tabs()).toHaveLength(0);
    expect(document.body.textContent).toContain('尚未设置对接方式');
  });

  it('offers no delete control or mutation in read-only mode', async () => {
    const { update } = await mountEditor(true);
    expect(tabs()).toHaveLength(3);
    expect(document.querySelector('.ant-tabs-tab-remove')).toBeNull();
    expect(button('添加接入方式')).toBeUndefined();
    expect(document.querySelectorAll('.ant-select-disabled')).toHaveLength(4);
    expect(button('技术设置')).toBeUndefined();
    expect(update).not.toHaveBeenCalled();
  });

  it('adds multiple methods of the same type with independent keys and parameters', async () => {
    const { value } = await mountEditor();
    for (let index = 0; index < 2; index++) {
      button('添加接入方式').click();
      await vi.waitFor(() => expect(document.querySelector('.ant-dropdown:not(.ant-dropdown-hidden)')).toBeTruthy());
      const item = [...document.querySelectorAll<HTMLElement>('.ant-dropdown:not(.ant-dropdown-hidden) [role="menuitem"]')]
        .find((element) => element.textContent?.trim() === '填写 AppID / Secret')!;
      item.click();
      await nextTick();
    }
    const added = value.value.methods.slice(3);
    expect(added.map((method) => method.key)).toEqual(['appCredentials', 'appCredentials_1']);
    expect(added[0]!.fields).toHaveLength(2);
    added[0]!.fields[0]!.label = '独立参数';
    expect(added[1]!.fields[0]!.label).not.toBe('独立参数');
  });

  it('shows rules, parameters and instructions in order without changing saved metadata', async () => {
    const initial = upgradePlatformConnectionConfig({ schemaVersion: 1, methods: [createPlatformConnectionMethod('appCredentials')] });
    initial.methods[0]!.strategyKey = 'existing_connector';
    initial.methods[0]!.fields[0]!.valueOwner = 'systemApplication';
    const { value, update } = await mountEditor(false, initial);
    expect([...document.querySelectorAll('h4')].map((heading) => heading.textContent?.trim())).toEqual([
      '1. 对接规则', '2. 参数配置', '3. 用户指引',
    ]);
    const rules = document.querySelector('section[aria-label="对接规则"]')!;
    expect(rules.querySelector('[aria-label="连接器"]')).toBeTruthy();
    expect(rules.querySelector('[aria-label="授权协议"]')).toBeTruthy();
    expect(rules.querySelector('[aria-label="登录交互"]')).toBeTruthy();
    expect(rules.querySelector('[aria-label="运行环境"]')).toBeTruthy();
    const parameters = document.querySelector('section[aria-label="参数配置"]')!;
    expect(parameters.textContent).toContain('后台维护');
    expect(parameters.querySelector('[aria-label="应用 ID / AppKey由谁提供"]')).toBeTruthy();
    expect(button('预览用户表单', document.querySelector('section[aria-label="用户操作指引"]')!)).toBeTruthy();
    expect(button('技术设置')).toBeUndefined();
    expect(document.querySelector('.ant-drawer')).toBeNull();
    expect(value.value).toEqual(initial);
    expect(update).not.toHaveBeenCalled();
  });

  it('upgrades metadata only after a rule edit and preserves method and field identity', async () => {
    const initial = { schemaVersion: 1 as const, methods: [createPlatformConnectionMethod('appCredentials'), createPlatformConnectionMethod('oauth')] };
    initial.methods[0]!.guide = { steps: ['保留指引'] };
    const { value, update } = await mountEditor(false, initial);
    const tabId = tabs()[0]!.querySelector('[role="tab"]')!.id;
    const rules = document.querySelector('section[aria-label="对接规则"]')!;
    expect(update).not.toHaveBeenCalled();
    const environment = [...rules.querySelectorAll<HTMLLabelElement>('.ant-checkbox-wrapper')].find((item) => item.textContent?.includes('本地 Worker'))!;
    environment.querySelector<HTMLInputElement>('input')!.click();
    await nextTick();
    expect(value.value.schemaVersion).toBe(2);
    expect(value.value.methods[0]).toMatchObject({ executionModes: ['serverApi', 'localWorker'], guide: { steps: ['保留指引'] } });
    expect(value.value.methods[0]!.fields.every((field) => field.valueOwner === 'account')).toBe(true);
    expect(value.value.methods[1]).toMatchObject({ key: 'oauth', authProtocol: 'oauth2', interaction: 'redirect' });
    expect(tabs()[0]!.querySelector('[role="tab"]')!.id).toBe(tabId);
    expect(document.querySelector('section[aria-label="对接规则"]')).toBe(rules);
  });
  it('keeps inputs responsive and preserves independent values when switching methods', async () => {
    const { value } = await mountEditor();
    const name = document.querySelector<HTMLInputElement>('input.ant-input')!;
    name.value = '主站 OAuth 授权';
    name.dispatchEvent(new Event('input', { bubbles: true }));
    await nextTick();
    const guide = document.querySelector<HTMLTextAreaElement>('textarea')!;
    guide.value = '登录主站\n确认授权';
    guide.dispatchEvent(new Event('input', { bubbles: true }));
    await nextTick();
    expect(value.value.methods[0]).toMatchObject({ displayName: '主站 OAuth 授权', guide: { steps: ['登录主站', '确认授权'] } });
    expect(value.value.schemaVersion).toBe(1);
    tabs()[1]!.querySelector<HTMLElement>('[role="tab"]')!.click();
    await nextTick();
    expect(document.querySelector<HTMLInputElement>('input.ant-input')!.value).toBe('扫码登录');
    expect(document.querySelector<HTMLTextAreaElement>('textarea')!.value).toBe('');
    tabs()[0]!.querySelector<HTMLElement>('[role="tab"]')!.click();
    await nextTick();
    expect(document.querySelector<HTMLInputElement>('input.ant-input')!.value).toBe('主站 OAuth 授权');
    expect(document.querySelector<HTMLTextAreaElement>('textarea')!.value).toBe('登录主站\n确认授权');
  });

});
