import { createApp, h, nextTick } from 'vue';
import { afterEach, describe, expect, it, vi } from 'vitest';
import type { AdminProfile } from '#/features/inspiration/api';
import PolicySettings from './policy-settings.vue';

const queueHeatBackfill = vi.hoisted(() => vi.fn().mockResolvedValue(3));
vi.mock('#/features/inspiration/api', () => ({ queueHeatBackfill }));

const field = {
  path: 'scheduledEnabled',
  group: '自动采集',
  label: '自动采集',
  description: '关闭后不再发起定时采集。',
  type: 'boolean' as const,
  defaultValue: true,
  min: 0,
  max: 0,
};
const profiles: AdminProfile[] = [
  {
    configType: 'collection',
    profileId: 1,
    title: '采集与自愈',
    summary: '不影响管理员手动操作。',
    fields: [
      field,
      {
        ...field,
        path: 'adminBatchGovernance.maxTargets',
        group: '后台批量操作',
        label: '单次渠道上限',
        type: 'integer',
        defaultValue: 500,
        min: 1,
        max: 2000,
      },
    ],
    values: {
      scheduledEnabled: true,
      adminBatchGovernance: { maxTargets: 500 },
    },
  },
  {
    configType: 'heat',
    profileId: 2,
    title: '热榜更新',
    fields: [
      {
        ...field,
        path: 'recalculationBatchSize',
        group: '热度更新',
        label: '每轮更新热点上限',
        type: 'integer',
        defaultValue: 500,
        min: 50,
        max: 2000,
      },
    ],
    values: { recalculationBatchSize: 500 },
  },
];
let app: ReturnType<typeof createApp> | undefined;
afterEach(() => {
  app?.unmount();
  document.body.innerHTML = '';
});

describe('policy settings navigation', () => {
  it('shows batch fields without collapsing and edits only the selected current profile', async () => {
    const root = document.createElement('div');
    document.body.append(root);
    const onEdit = vi.fn();
    app = createApp({
      render: () => h(PolicySettings, { profiles, loading: false, onEdit }),
    });
    app.mount(root);
    await nextTick();

    expect(root.querySelector('table')).toBeNull();
    expect(root.textContent).not.toContain('修改记录');
    expect(root.textContent).not.toContain('每轮更新热点上限');
    expect(root.textContent).toContain('单次渠道上限');
    expect(root.querySelector('.ant-collapse, details')).toBeNull();
    const help = root.querySelector<HTMLButtonElement>(
      '[aria-label="自动采集说明"]',
    )!;
    expect(help).toBeTruthy();
    help.click();
    await vi.waitFor(() =>
      expect(document.body.textContent).toContain(field.description),
    );

    const heat = [
      ...root.querySelectorAll<HTMLButtonElement>('nav button'),
    ].find((button) => button.textContent === '热榜更新')!;
    heat.click();
    await nextTick();
    expect(root.textContent).toContain('每轮更新热点上限');
    expect(root.textContent).not.toContain('单次渠道上限');
    [...root.querySelectorAll('button')].find((button) => button.textContent === '重算近七天热度')!.click();
    await vi.waitFor(() => expect(queueHeatBackfill).toHaveBeenCalledOnce());
    root
      .querySelector<HTMLButtonElement>('[aria-label="编辑热榜更新"]')!
      .click();
    expect(onEdit).toHaveBeenCalledWith(profiles[1]);
  });
});
