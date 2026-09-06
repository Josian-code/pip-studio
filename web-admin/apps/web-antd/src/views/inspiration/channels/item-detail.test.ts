import type {
  AdminChannel,
  AdminChannelItem,
} from '#/features/inspiration/api';

import { computed, createApp, h, nextTick, ref } from 'vue';
import { afterEach, expect, it, vi } from 'vitest';

import { useAdminChannelItemDetailRuntime } from '#/features/inspiration/model/runtime/useAdminChannelItemDetailRuntime';
import ItemDetail from './item-detail.vue';

vi.mock(
  '#/features/inspiration/model/runtime/useAdminChannelItemDetailRuntime',
);
vi.mock('@vben/common-ui', async () => {
  const { defineComponent, h } = await import('vue');
  return {
    Page: defineComponent({
      setup:
        (_, { slots }) =>
        () =>
          h('main', [slots.title?.(), h('header', slots.extra?.()), slots.default?.()]),
    }),
  };
});
vi.mock('../hotspots/heat-trend.vue', async () => {
  const { h } = await import('vue');
  return {
    default: {
      render: () => h('section', { 'aria-label': '热度趋势' }, '热度趋势'),
    },
  };
});

let app: ReturnType<typeof createApp>;
afterEach(() => {
  app?.unmount();
  document.body.innerHTML = '';
  vi.clearAllMocks();
});

it('orders operator sections, groups source coverage and keeps source actions out of the body', async () => {
  const item = ref<AdminChannelItem>({
    channelId: 10,
    itemId: 11,
    hotspotId: 12,
    title: '热点内容',
    contentText: '已采集的正文',
    sourceUrl: 'https://example.com/article',
    channelCoverageCount: 2,
    platformCoverageCount: 1,
    rightsStatus: 'unknown',
    currentRawHeatText: 'unavailable',
    currentRawHeatValue: 0,
    metricJson: '{"internal_metric":"none"}',
    media: [
      {
        mediaKey: 'image-1',
        type: 'image',
        sourceUrl: 'https://example.com/image.png',
        pageUrl: 'https://example.com/media',
      },
    ],
  });
  const channel = ref({
    channelId: 10,
    platformName: '来源平台名称',
    channelName: '来源渠道名称',
    hotlistEnabled: true,
  } as AdminChannel);
  const originalUrl = ref(item.value.sourceUrl!);
  const openOriginal = vi.fn();
  vi.mocked(useAdminChannelItemDetailRuntime).mockReturnValue({
    item,
    channel,
    originalUrl: computed(() => originalUrl.value),
    openOriginal,
    channelId: computed(() => '10'),
    itemId: computed(() => '11'),
    error: ref(''),
    loading: ref(false),
    back: vi.fn(),
    load: vi.fn(async () => {}),
  });
  app = createApp({ render: () => h(ItemDetail) });
  app.mount(document.body.appendChild(document.createElement('div')));
  await nextTick();

  const sections = () => [
    ...document.querySelectorAll('.item-detail > section'),
  ];
  expect(sections().map((node) => node.getAttribute('aria-label'))).toEqual([
    '基础信息',
    '热度情况',
    '热度趋势',
    '正文内容',
  ]);
  const basic = sections()[0]!;
  expect(basic.textContent).toContain('来源平台名称');
  expect(basic.textContent).toContain('来源渠道名称');
  expect(basic.textContent).toContain('未确认授权');
  const originalButton = [...document.querySelectorAll('button')].filter(
    (node) => node.textContent?.includes('查看原文'),
  );
  expect(originalButton).toHaveLength(1);
  expect(basic.contains(originalButton[0]!)).toBe(false);
  expect(originalButton[0]!.closest('header')).not.toBeNull();
  expect(basic.textContent).toContain(item.value.sourceUrl);
  originalButton[0]!.click();
  expect(openOriginal).toHaveBeenCalledOnce();
  const coverage = sections()[1]!
    .querySelector('[aria-label="来源覆盖说明"]')!
    .closest('.ant-statistic')!.parentElement!;
  expect(coverage.textContent).toMatch(/2\s*个渠道/);
  expect(coverage.textContent).toMatch(/1\s*个平台/);
  const coverageValues = coverage.querySelector('.ant-statistic-content-value')!;
  expect(coverageValues.textContent).toMatch(/2\s*个渠道\s*1\s*个平台/);
  expect(sections()[1]!.textContent).toContain('来源未提供');
  const body = sections()[3]!;
  expect(body.textContent).toContain('已采集的正文');
  expect(body.querySelector('img')?.getAttribute('src')).toBe(
    item.value.media![0]!.sourceUrl,
  );
  expect(body.querySelector('a')).toBeNull();
  expect(document.body.textContent).not.toMatch(
    /原始数据|internal_metric|none|unknown/,
  );

  channel.value.hotlistEnabled = false;
  item.value = {
    ...item.value,
    hotspotId: null,
    contentText: null,
    media: [],
    sourceUrl: null,
  };
  originalUrl.value = '';
  await nextTick();
  expect(sections().map((node) => node.getAttribute('aria-label'))).toEqual([
    '基础信息',
    '正文内容',
  ]);
  expect(document.body.textContent).toContain('该内容未记录可预览正文或媒体');
  expect(document.body.textContent).not.toContain('查看原文');
});
