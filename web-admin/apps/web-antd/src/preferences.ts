import { defineOverridesPreferences } from '@vben/preferences';

import { getPipFrontendBase } from '#/lib/pip-entry';

const logoSource = `${import.meta.env.VITE_BASE}pip-brand-icon.png`;
const frontendBase = getPipFrontendBase(import.meta.env.VITE_BASE);

/**
 * Pip Studio 只覆盖 Vben 官方提供的偏好扩展点，不改写布局组件和尺寸计算。
 */
export const overridesPreferences = defineOverridesPreferences({
  app: {
    accessMode: 'frontend',
    defaultAvatar: logoSource,
    defaultHomePath: '/admin/inspiration/news/overview',
    enableCheckUpdates: true,
    enablePreferences: true,
    enableRefreshToken: false,
    locale: 'zh-CN',
    name: import.meta.env.VITE_APP_TITLE,
    preferencesButtonPosition: 'header',
    timezone: 'Asia/Shanghai',
  },
  copyright: {
    companyName: 'Pip Studio',
    companySiteLink: `${frontendBase}#/ideas`,
    date: '2026',
    enable: true,
  },
  logo: {
    source: logoSource,
    sourceDark: logoSource,
  },
  theme: {
    mode: 'light',
    semiDarkHeader: false,
    semiDarkSidebar: false,
    semiDarkSidebarSub: false,
  },
  widget: {
    fullscreen: true,
    globalSearch: true,
    languageToggle: false,
    lockScreen: true,
    notification: true,
    refresh: false,
    sidebarToggle: true,
    themeToggle: true,
    timezone: false,
  },
});
