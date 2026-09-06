import { createApp, h, nextTick, reactive } from 'vue';
import { afterEach, expect, it, vi } from 'vitest';
import type { AdminProfile } from '#/features/inspiration/api';
import ConfigEditor from './config-editor.vue';

const profile: AdminProfile = {
  profileId: '1234567890123456789',
  configType: 'collection',
  title: '采集与自愈',
  fields: [
    {
      path: 'scheduledEnabled',
      group: '自动采集',
      label: '自动采集',
      type: 'boolean',
      defaultValue: true,
      min: 0,
      max: 0,
    },
    {
      path: 'adminBatchGovernance.maxTargets',
      group: '后台批量操作',
      label: '单次渠道上限',
      type: 'integer',
      defaultValue: 500,
      min: 1,
      max: 2000,
    },
  ],
  values: { scheduledEnabled: true, adminBatchGovernance: { maxTargets: 500 } },
};
let app: ReturnType<typeof createApp>;
afterEach(() => {
  app?.unmount();
  document.body.innerHTML = '';
});

it('saves a complete draft without a reason and leaves current values unchanged until saved', async () => {
  const submit = vi.fn();
  const props = reactive({
    open: true,
    profile,
    saving: false,
    error: '',
    onSubmit: submit,
  });
  const root = document.createElement('div');
  document.body.append(root);
  app = createApp({ render: () => h(ConfigEditor, props) });
  app.mount(root);
  await vi.waitFor(() =>
    expect(document.querySelector('[aria-label="自动采集"]')).not.toBeNull(),
  );
  expect(document.body.textContent).not.toContain('修改原因');
  document.querySelector<HTMLButtonElement>('[aria-label="自动采集"]')!.click();
  await nextTick();
  expect(profile.values.scheduledEnabled).toBe(true);
  [...document.querySelectorAll('button')]
    .find((button) => /^保\s*存$/.test(button.textContent?.trim() || ''))!
    .click();
  await vi.waitFor(() => expect(submit).toHaveBeenCalledOnce());
  expect(submit.mock.calls[0]![0]).toEqual({
    configType: 'collection',
    expectedProfileId: profile.profileId,
    values: {
      scheduledEnabled: false,
      adminBatchGovernance: { maxTargets: 500 },
    },
  });
});
