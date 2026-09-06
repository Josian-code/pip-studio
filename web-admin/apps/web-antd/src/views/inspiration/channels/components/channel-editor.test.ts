import type { App } from 'vue';
import type { AdminChannel } from '#/features/inspiration/api';

import { createApp, h, nextTick, ref, shallowRef } from 'vue';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { getAdminChannelConfigSchema } from '#/features/inspiration/api';

import ChannelEditor from './channel-editor.vue';

vi.mock('#/features/inspiration/api', () => ({
  getAdminChannelConfigSchema: vi.fn(async () => ({
    fields: [],
    templateSchema: {},
  })),
}));
vi.mock('./platform-picker.vue', () => ({ default: { render: () => null } }));
let app: App | undefined;

afterEach(() => {
  app?.unmount();
  app = undefined;
  document.body.innerHTML = '';
  vi.clearAllMocks();
});

function channel(overrides: Partial<AdminChannel> = {}): AdminChannel {
  return {
    channelId: 10,
    channelName: 'Feed',
    channelKey: 'feed',
    sourceScope: 'system',
    sourceKind: 'rss',
    entryType: 'executable_channel',
    collectMode: 'rss',
    adapterCode: 'generic_rss',
    collectPolicy: 'always',
    subscriptionEnabled: true,
    hotlistEnabled: false,
    followable: true,
    version: 1,
    ...overrides,
  } as AdminChannel;
}

async function mountEditor(initial: AdminChannel) {
  const current = shallowRef(initial);
  const onSubmit = vi.fn();
  const root = document.createElement('div');
  document.body.append(root);
  app = createApp({
    setup: () => () =>
      h(ChannelEditor, { open: true, channel: current.value, onSubmit }),
  });
  app.mount(root);
  await vi.waitFor(() =>
    expect(document.querySelector('[role="dialog"]')).toBeTruthy(),
  );
  await nextTick();
  return { current, onSubmit };
}

function submitButton() {
  return [...document.querySelectorAll('button')].find(
    (button) => button.textContent?.replaceAll(/\s/g, '') === '保存',
  )!;
}

function operationSwitch(label: string): HTMLButtonElement {
  const item = [...document.querySelectorAll('.ant-form-item')].find(
    (element) =>
      element.querySelector('.ant-form-item-label')?.textContent?.trim() ===
      label,
  );
  return item?.querySelector('[role="switch"]') as HTMLButtonElement;
}

function capabilityOption(label: string) {
  return [...document.querySelectorAll('.ant-segmented-item')]
    .find((element) => element.textContent?.trim() === label)!
    .querySelector<HTMLInputElement>('input')!;
}

describe('channel editor followability', () => {
  it.each([
    ['active', ['启用', '暂停', '停用']],
    ['candidate', ['暂停', '停用']],
    ['restricted', ['停用']],
    ['disabled', ['停用']],
  ] as const)(
    'only offers permitted operational choices for %s',
    async (lifecycleStatus, labels) => {
      await mountEditor(
        channel({
          lifecycleStatus,
          configStatus: 'ready',
          complianceStatus: 'allowed',
        }),
      );
      const item = [...document.querySelectorAll('.ant-form-item')].find(
        (element) =>
          element.querySelector('.ant-form-item-label')?.textContent?.trim() ===
          '启停设置',
      )!;
      item
        .querySelector('.ant-select-selector')!
        .dispatchEvent(new MouseEvent('mousedown', { bubbles: true }));
      await vi.waitFor(() =>
        expect(document.querySelector('.ant-select-dropdown')).toBeTruthy(),
      );
      expect(
        [
          ...document.querySelectorAll(
            '.ant-select-dropdown .ant-select-item-option:not(.ant-select-item-option-disabled)',
          ),
        ].map(
          (option) =>
            option.querySelector('.ant-select-item-option-content')
              ?.textContent,
        ),
      ).toEqual(labels);
    },
  );

  it('opens after the list selects a channel', async () => {
    const current = shallowRef<AdminChannel | null>(null);
    const open = ref(false);
    const root = document.createElement('div');
    document.body.append(root);
    app = createApp({
      setup: () => () =>
        h(ChannelEditor, { open: open.value, channel: current.value }),
    });
    app.mount(root);

    current.value = channel();
    open.value = true;

    await vi.waitFor(() =>
      expect(document.querySelector('[role="dialog"]')).toBeTruthy(),
    );
  });

  it('opens an identity-specific drawer and does not resubmit the current source URL', async () => {
    vi.mocked(getAdminChannelConfigSchema).mockResolvedValueOnce({
      schemaVersion: 'test',
      sourceKind: 'rss',
      collectMode: 'rss',
      entryType: 'executable_channel',
      fields: [],
      sourceUrlSummary: 'https://example.com/feed.xml',
      templateSchema: {},
    });
    const { onSubmit } = await mountEditor(channel());
    expect(document.querySelector('.ant-modal')).toBeNull();
    expect(operationSwitch('用于热榜')).toBeFalsy();
    expect(document.querySelector('[aria-label="更新方式说明"]')).toBeTruthy();
    const source = [
      ...document.querySelectorAll<HTMLInputElement>('input'),
    ].find((input) => input.value === 'https://example.com/feed.xml');
    expect(source).toBeTruthy();
    const submit = submitButton();
    await vi.waitFor(() => expect(submit.disabled).toBe(false));
    expect(capabilityOption('订阅渠道').checked).toBe(true);
    expect(capabilityOption('热榜渠道').disabled).toBe(false);
    expect(capabilityOption('双能力渠道').disabled).toBe(false);
    expect(
      capabilityOption('订阅渠道').closest('section')?.querySelector('h3')
        ?.textContent,
    ).toBe('前台展示与更新');
    submit.click();
    await vi.waitFor(() => expect(onSubmit).toHaveBeenCalled());
    expect(onSubmit.mock.calls[0]?.[0]).not.toHaveProperty('sourceUrl');
    expect(onSubmit.mock.calls[0]?.[0]).not.toHaveProperty('reason');
    expect(document.body.textContent).not.toContain('变更原因');
  });

  it('preserves typed defaults, examples and route metadata while editing template labels', async () => {
    vi.mocked(getAdminChannelConfigSchema).mockResolvedValueOnce({
      schemaVersion: 'test',
      sourceKind: 'rss',
      collectMode: 'rss',
      entryType: 'route_template',
      fields: [],
      templateSchema: {
        type: 'object',
        required: [],
        routeParameterKeys: ['limit'],
        properties: {
          limit: {
            type: 'number',
            title: '数量',
            default: 20,
            example: 10,
            transport: 'routeParams',
          },
        },
      },
    });
    const { onSubmit } = await mountEditor(
      channel({
        entryType: 'route_template',
        collectPolicy: 'manual',
        lifecycleStatus: 'paused',
        followable: false,
      }),
    );
    await vi.waitFor(() =>
      expect(
        [...document.querySelectorAll('input')].some(
          (input) => input.value === '数量',
        ),
      ).toBe(true),
    );
    expect(operationSwitch('允许新订阅')).toBeFalsy();
    const title = [...document.querySelectorAll('input')].find(
      (input) => input.value === '数量',
    )!;
    title.value = '返回数量';
    title.dispatchEvent(new Event('input', { bubbles: true }));
    await nextTick();
    const submit = submitButton();
    submit.click();
    await vi.waitFor(() => expect(onSubmit).toHaveBeenCalled());
    const schema = JSON.parse(onSubmit.mock.calls[0]?.[0].templateSchemaJson);
    expect(schema.properties.limit).toMatchObject({
      title: '返回数量',
      default: 20,
      example: 10,
      transport: 'routeParams',
    });
    expect(schema.routeParameterKeys).toEqual(['limit']);
  });

  it('preserves a hotlist-only follow switch when opening another channel and submitting', async () => {
    const { current, onSubmit } = await mountEditor(channel());
    current.value = channel({
      channelId: 11,
      subscriptionEnabled: false,
      hotlistEnabled: true,
    });
    await nextTick();

    const follow = operationSwitch('允许新收藏');
    expect(follow.disabled).toBe(false);
    expect(follow.getAttribute('aria-checked')).toBe('true');
    const submit = submitButton();
    await vi.waitFor(() => expect(submit.disabled).toBe(false));
    submit.click();
    await vi.waitFor(() =>
      expect(onSubmit).toHaveBeenCalledWith(
        expect.objectContaining({
          channelId: 11,
          hotlistEnabled: true,
          subscriptionEnabled: false,
          followable: true,
        }),
      ),
    );
  });

  it.each(['rss', 'json', 'html'])(
    'allows %s channels to change all three purposes without clearing relationships or publishing hidden catalogs',
    async (sourceKind) => {
      const { onSubmit } = await mountEditor(
        channel({
          sourceKind,
          hotlistEnabled: false,
          hotlistCatalogVisible: false,
          subscriptionCatalogVisible: true,
        }),
      );
      const submit = submitButton();
      await vi.waitFor(() => expect(submit.disabled).toBe(false));
      expect(capabilityOption('订阅渠道').checked).toBe(true);
      expect(capabilityOption('双能力渠道').closest('details')).toBeNull();
      for (const [label, hotlistEnabled, subscriptionEnabled, followLabel] of [
        ['热榜渠道', true, false, '允许新收藏'],
        ['订阅渠道', false, true, '允许新订阅'],
        ['双能力渠道', true, true, '允许新订阅与收藏'],
      ] as const) {
        capabilityOption(label).click();
        await nextTick();
        expect(operationSwitch(followLabel).getAttribute('aria-checked')).toBe(
          'true',
        );
        submit.click();
        await vi.waitFor(() =>
          expect(onSubmit).toHaveBeenCalledWith(
            expect.objectContaining({
              channelId: 10,
              hotlistEnabled,
              subscriptionEnabled,
              followable: true,
              collectPolicy: 'always',
            }),
          ),
        );
        onSubmit.mockClear();
      }
      expect(operationSwitch('热榜目录显示').getAttribute('aria-checked')).toBe(
        'false',
      );
      expect(operationSwitch('订阅目录显示').getAttribute('aria-checked')).toBe(
        'false',
      );
      expect(operationSwitch('用于热榜')).toBeFalsy();
      expect(operationSwitch('用于订阅')).toBeFalsy();
    },
  );
});
