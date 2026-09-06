import { createApp, h, nextTick, type App } from 'vue';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import {
  createAdminChannel,
  previewAdminSource,
} from '#/features/inspiration/api';
import ChannelCreator from './channel-creator.vue';

vi.mock('#/features/inspiration/api', () => ({
  createAdminChannel: vi.fn(),
  previewAdminSource: vi.fn(),
  cancelAdminExecutionTask: vi.fn(),
  getAdminExecutionTask: vi.fn(),
  importAdminOpml: vi.fn(),
  previewAdminOpml: vi.fn(),
}));
vi.mock('./platform-picker.vue', () => ({ default: { render: () => null } }));
let app: App;
beforeEach(() => vi.resetAllMocks());
afterEach(() => {
  app?.unmount();
  document.body.innerHTML = '';
});
const button = (name: string) =>
  [...document.querySelectorAll('button')].find(
    (element) => element.textContent?.replaceAll(/\s/g, '') === name,
  )!;

async function mount() {
  const root = document.createElement('div');
  document.body.append(root);
  app = createApp({
    render: () => h(ChannelCreator, { open: true, initialPlatformId: 10 }),
  });
  app.mount(root);
  await vi.waitFor(() => expect(button('下一步')).toBeTruthy());
}

async function inputUrl(value: string) {
  const input = document.querySelector<HTMLInputElement>(
    '#admin-channel-source-url',
  )!;
  input.value = value;
  input.dispatchEvent(new Event('input', { bubbles: true }));
  await nextTick();
  await vi.waitFor(() => expect(button('下一步').disabled).toBe(false));
}

describe('channel creation drawer', () => {
  it('requires verified content before settings and creates the verified channel only', async () => {
    vi.mocked(previewAdminSource).mockResolvedValue({
      status: 'feed_ready',
      normalizedUrl: 'https://example.com/feed.xml',
      suggestedName: 'Example Feed',
      configJson: '{}',
      samples: [],
    } as Awaited<ReturnType<typeof previewAdminSource>>);
    await mount();
    expect(document.querySelector('.ant-modal')).toBeNull();
    expect(button('下一步').disabled).toBe(true);
    expect(button('创建')).toBeUndefined();
    await inputUrl('https://example.com/feed.xml');
    button('下一步').click();
    await vi.waitFor(() => expect(button('创建')).toBeTruthy());
    expect(createAdminChannel).not.toHaveBeenCalled();
    button('创建').click();
    await vi.waitFor(() =>
      expect(createAdminChannel).toHaveBeenCalledWith(
        expect.objectContaining({
          platformId: 10,
          channelName: 'Example Feed',
          sourceUrl: 'https://example.com/feed.xml',
          sourceKind: 'rss',
          hotlistEnabled: false,
          subscriptionEnabled: true,
        }),
      ),
    );
  });

  it('keeps a failed preview on the source step and invalidates previews on source change', async () => {
    vi.mocked(previewAdminSource).mockRejectedValueOnce(
      new Error('来源不可用'),
    );
    await mount();
    await inputUrl('https://example.com/failed');
    button('下一步').click();
    await vi.waitFor(() =>
      expect(document.body.textContent).toContain('来源不可用'),
    );
    expect(button('创建')).toBeUndefined();
    expect(createAdminChannel).not.toHaveBeenCalled();
    vi.mocked(previewAdminSource).mockResolvedValue({
      status: 'feed_ready',
      normalizedUrl: 'https://example.com/feed.xml',
      suggestedName: 'Feed',
      configJson: '{}',
      samples: [],
    } as Awaited<ReturnType<typeof previewAdminSource>>);
    button('下一步').click();
    await vi.waitFor(() => expect(button('创建')).toBeTruthy());
    button('修改来源').click();
    await nextTick();
    await inputUrl('https://example.com/another.xml');
    button('下一步').click();
    await vi.waitFor(() => expect(previewAdminSource).toHaveBeenCalledTimes(3));
    expect(createAdminChannel).not.toHaveBeenCalled();
  });

  it('does not restore a stale source after the URL changes during preview', async () => {
    let resolve!: (
      value: Awaited<ReturnType<typeof previewAdminSource>>,
    ) => void;
    vi.mocked(previewAdminSource).mockReturnValue(
      new Promise((done) => {
        resolve = done;
      }),
    );
    await mount();
    await inputUrl('https://example.com/old.xml');
    button('下一步').click();
    await vi.waitFor(() => expect(previewAdminSource).toHaveBeenCalledOnce());
    await inputUrl('https://example.com/new.xml');
    resolve({
      status: 'feed_ready',
      normalizedUrl: 'https://example.com/old.xml',
      suggestedName: 'Old',
      configJson: '{}',
      samples: [],
    });
    await nextTick();
    await nextTick();
    expect(
      document.querySelector<HTMLInputElement>('#admin-channel-source-url')
        ?.value,
    ).toBe('https://example.com/new.xml');
    expect(button('创建')).toBeUndefined();
  });
});
