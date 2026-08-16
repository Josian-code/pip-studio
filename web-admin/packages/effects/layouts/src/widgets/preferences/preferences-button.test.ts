import { createApp, defineComponent, h } from 'vue';

import { afterEach, describe, expect, it, vi } from 'vitest';

const openPreferences = vi.hoisted(() => vi.fn());

vi.mock('@vben/icons', () => ({
  Settings: defineComponent({
    name: 'SettingsIconStub',
    render: () => h('span'),
  }),
}));

vi.mock('@vben-core/shadcn-ui', () => ({
  VbenIconButton: defineComponent({
    inheritAttrs: false,
    name: 'VbenIconButtonStub',
    setup(_, { attrs, slots }) {
      return () => h('button', attrs, slots.default?.());
    },
  }),
}));

vi.mock('./preferences.vue', () => ({
  default: defineComponent({
    name: 'PreferencesStub',
    setup(_, { expose, slots }) {
      expose({ open: openPreferences });
      return () => h('div', slots.default?.());
    },
  }),
}));

import PreferencesButton from './preferences-button.vue';

const mountedApps: Array<ReturnType<typeof createApp>> = [];
const mountedHosts: HTMLElement[] = [];

afterEach(() => {
  mountedApps.splice(0).forEach((app) => app.unmount());
  mountedHosts.splice(0).forEach((host) => host.remove());
  openPreferences.mockClear();
});

describe('PreferencesButton', () => {
  it('opens the official preferences drawer when clicked', async () => {
    const host = document.createElement('div');
    document.body.appendChild(host);
    const app = createApp(PreferencesButton);
    app.mount(host);
    mountedApps.push(app);
    mountedHosts.push(host);

    host.querySelector('button')?.click();

    expect(openPreferences).toHaveBeenCalledTimes(1);
  });
});
