import { createApp } from 'vue';
import { afterEach, describe, expect, it, vi } from 'vitest';
import {
  channelConditionQuery,
  useAdminChannelListRuntime,
} from './useAdminChannelListRuntime';

const { query, list, replace } = vi.hoisted(() => ({
  query: {
    keyword: 'rss',
    platformKey: 'news',
    status: 'paused',
    collectMode: 'html',
    manualRequired: 'true',
  },
  list: vi.fn(),
  replace: vi.fn(),
}));
vi.mock('vue-router', () => ({
  useRoute: () => ({ query }),
  useRouter: () => ({ replace }),
}));
vi.mock('../../api', () => ({ listAdminChannels: list }));
afterEach(() => vi.clearAllMocks());
describe('channel filters', () => {
  it('maps one visible condition and removes obsolete hidden filters from both API and URL', async () => {
    list.mockResolvedValue({ records: [], totalCount: 0 });
    let runtime!: ReturnType<typeof useAdminChannelListRuntime>;
    const app = createApp({
      setup() {
        runtime = useAdminChannelListRuntime();
        return () => null;
      },
    });
    app.mount(document.createElement('div'));
    try {
      await runtime.load();
      runtime.updateUrl();
      expect(list).toHaveBeenCalledWith({
        keyword: 'rss',
        platformKey: 'news',
        collectMode: 'html',
        issueStatus: 'display_paused',
        capability: '',
        limit: 10,
        offset: 0,
      });
      expect(replace).toHaveBeenCalledWith({
        query: {
          keyword: 'rss',
          platformKey: 'news',
          collectMode: 'html',
          condition: 'paused',
          limit: '10',
        },
      });
      expect(channelConditionQuery('normal')).toEqual({
        issueStatus: 'display_normal',
      });
      expect(channelConditionQuery('pending_it')).toEqual({});
      expect(channelConditionQuery('abnormal')).toEqual({
        issueStatus: 'display_abnormal',
      });
      expect(channelConditionQuery('')).toEqual({});
      for (const mode of ['rss', 'html', 'json', 'adapter']) {
        runtime.collectMode.value = mode;
        runtime.offset.value = 10;
        await runtime.load();
        runtime.updateUrl();
        expect(list).toHaveBeenLastCalledWith(expect.objectContaining({
          collectMode: mode, offset: 10,
        }));
        expect(replace).toHaveBeenLastCalledWith({
          query: expect.objectContaining({ collectMode: mode, offset: '10' }),
        });
      }
      runtime.collectMode.value = '';
      runtime.offset.value = 0;
      await runtime.load();
      runtime.updateUrl();
      expect(list.mock.lastCall?.[0]).not.toHaveProperty('collectMode');
      expect(replace.mock.lastCall?.[0].query).not.toHaveProperty('collectMode');
      expect(replace.mock.lastCall?.[0].query).not.toHaveProperty('offset');
    } finally {
      app.unmount();
    }
  });

  it('ignores unsupported channel types in saved links', () => {
    const previous = query.collectMode;
    query.collectMode = 'unknown';
    const app = createApp({
      setup() {
        expect(useAdminChannelListRuntime().collectMode.value).toBe('');
        return () => null;
      },
    });
    try {
      app.mount(document.createElement('div'));
    } finally {
      app.unmount();
      query.collectMode = previous;
    }
  });
});
