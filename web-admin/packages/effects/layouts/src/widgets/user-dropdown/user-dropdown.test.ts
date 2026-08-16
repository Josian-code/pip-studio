/* eslint-disable vue/one-component-per-file */

import { createApp, defineComponent, h, ref } from 'vue';

import { afterEach, describe, expect, it, vi } from 'vitest';

const openLockScreen = vi.hoisted(() => vi.fn());
const closeLockScreen = vi.hoisted(() => vi.fn());

vi.mock('@vben/hooks', () => ({
  useHoverToggle: () => [
    ref(false),
    {
      disable: vi.fn(),
      enable: vi.fn(),
    },
  ],
}));

vi.mock('@vben/icons', () => {
  const icon = (name: string) =>
    defineComponent({
      name,
      render: () => h('span'),
    });

  return {
    LockKeyhole: icon('LockKeyholeStub'),
    LogOut: icon('LogOutStub'),
    Settings: icon('SettingsStub'),
  };
});

vi.mock('@vben/locales', () => ({
  $t: (key: string) => key,
}));

vi.mock('@vben/preferences', () => ({
  preferences: {
    shortcutKeys: {
      enable: false,
    },
    widget: {
      lockScreen: true,
    },
  },
  usePreferences: () => ({
    globalLockScreenShortcutKey: ref(false),
    globalLogoutShortcutKey: ref(false),
    preferencesButtonPosition: ref({ userDropdown: false }),
  }),
}));

vi.mock('@vben/stores', () => ({
  useAccessStore: () => ({
    lockScreen: vi.fn(),
  }),
}));

vi.mock('@vben/utils', () => ({
  isWindowsOs: () => false,
}));

vi.mock('@vben-core/popup-ui', () => ({
  useVbenModal: (options?: { connectedComponent?: unknown }) => {
    const Modal = defineComponent({
      name: 'ModalStub',
      render: () => h('div'),
    });
    if (options?.connectedComponent) {
      return [
        Modal,
        {
          close: closeLockScreen,
          open: openLockScreen,
        },
      ];
    }
    return [Modal, { close: vi.fn(), open: vi.fn() }];
  },
}));

vi.mock('@vben-core/shadcn-ui', () => {
  const container = (name: string, tag = 'div') =>
    defineComponent({
      name,
      inheritAttrs: false,
      setup(_, { attrs, slots }) {
        return () => h(tag, attrs, slots.default?.());
      },
    });

  return {
    Badge: container('BadgeStub'),
    DropdownMenu: container('DropdownMenuStub'),
    DropdownMenuContent: container('DropdownMenuContentStub'),
    DropdownMenuItem: container('DropdownMenuItemStub', 'button'),
    DropdownMenuLabel: container('DropdownMenuLabelStub'),
    DropdownMenuSeparator: container('DropdownMenuSeparatorStub'),
    DropdownMenuShortcut: container('DropdownMenuShortcutStub'),
    DropdownMenuTrigger: container('DropdownMenuTriggerStub'),
    VbenAvatar: container('VbenAvatarStub'),
    VbenIcon: container('VbenIconStub'),
  };
});

vi.mock('@vueuse/core', () => ({
  useMagicKeys: () => ({}),
  whenever: vi.fn(),
}));

vi.mock('../lock-screen', () => ({
  LockScreenModal: defineComponent({
    name: 'LockScreenModalStub',
    render: () => h('div'),
  }),
}));

vi.mock('../preferences', () => ({
  Preferences: defineComponent({
    name: 'PreferencesStub',
    render: () => h('div'),
  }),
}));

import UserDropdown from './user-dropdown.vue';

const mountedApps: Array<ReturnType<typeof createApp>> = [];
const mountedHosts: HTMLElement[] = [];

afterEach(() => {
  mountedApps.splice(0).forEach((app) => app.unmount());
  mountedHosts.splice(0).forEach((host) => host.remove());
  openLockScreen.mockClear();
  closeLockScreen.mockClear();
});

function mountUserDropdown(showLockScreenMenu: boolean) {
  const host = document.createElement('div');
  document.body.append(host);
  const app = createApp(UserDropdown, {
    showLockScreenMenu,
    text: 'Admin',
  });
  const exposed = app.mount(host) as unknown as {
    openLockScreen: () => void;
  };
  mountedApps.push(app);
  mountedHosts.push(host);
  return { exposed, host };
}

describe('UserDropdown lock screen placement', () => {
  it('hides the lock item while keeping the official lock modal callable', () => {
    const { exposed, host } = mountUserDropdown(false);

    expect(host.textContent).not.toContain('ui.widgets.lockScreen.title');
    expect(host.textContent).toContain('common.logout');

    exposed.openLockScreen();
    expect(openLockScreen).toHaveBeenCalledTimes(1);
  });

  it('keeps the official lock item by default when enabled', () => {
    const { host } = mountUserDropdown(true);

    expect(host.textContent).toContain('ui.widgets.lockScreen.title');
  });
});
