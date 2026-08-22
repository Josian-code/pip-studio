import type { RouteRecordRaw } from 'vue-router';

const ADMIN_ROOT = '/admin/inspiration/news';

const routes: RouteRecordRaw[] = [
  {
    meta: {
      authority: ['admin'],
      icon: 'lucide:sparkles',
      order: -1,
      title: '灵感管理',
    },
    name: 'InspirationManagement',
    path: ADMIN_ROOT,
    redirect: `${ADMIN_ROOT}/overview`,
    children: [
      {
        component: () => import('#/views/inspiration/overview/index.vue'),
        meta: {
          affixTab: true,
          authority: ['admin'],
          icon: 'lucide:layout-dashboard',
          title: '运行总览',
        },
        name: 'InspirationOverview',
        path: 'overview',
      },
      {
        component: () => import('#/views/inspiration/hotspots/detail.vue'),
        meta: {
          activePath: `${ADMIN_ROOT}/overview`,
          authority: ['admin'],
          hideInMenu: true,
          title: '热点详情',
        },
        name: 'InspirationHotspotDetail',
        path: 'hotspots/:hotspotId',
      },
      {
        component: () => import('#/views/inspiration/platforms/index.vue'),
        meta: {
          authority: ['admin'],
          fullPathKey: false,
          icon: 'lucide:boxes',
          title: '平台管理',
        },
        name: 'InspirationPlatforms',
        path: 'platforms',
      },
      {
        component: () => import('#/views/inspiration/platforms/detail.vue'),
        meta: {
          activePath: `${ADMIN_ROOT}/platforms`,
          authority: ['admin'],
          hideInMenu: true,
          title: '平台详情',
        },
        name: 'InspirationPlatformDetail',
        path: 'platforms/:platformKey',
      },
      {
        component: () => import('#/views/inspiration/channels/index.vue'),
        meta: {
          authority: ['admin'],
          fullPathKey: false,
          icon: 'lucide:cable',
          title: '渠道管理',
        },
        name: 'InspirationChannels',
        path: 'channels',
      },
      {
        component: () => import('#/views/inspiration/channels/detail.vue'),
        meta: {
          activePath: `${ADMIN_ROOT}/channels`,
          authority: ['admin'],
          hideInMenu: true,
          title: '渠道详情',
        },
        name: 'InspirationChannelDetail',
        path: 'channels/:channelId',
      },
      {
        component: () => import('#/views/inspiration/channels/item-detail.vue'),
        meta: {
          activePath: `${ADMIN_ROOT}/channels`,
          authority: ['admin'],
          hideInMenu: true,
          title: '渠道内容详情',
        },
        name: 'InspirationChannelItemDetail',
        path: 'channels/:channelId/items/:itemId',
      },
      {
        component: () => import('#/views/inspiration/batches/detail.vue'),
        meta: {
          activePath: `${ADMIN_ROOT}/channels`,
          authority: ['admin'],
          hideInMenu: true,
          title: '批量治理任务',
        },
        name: 'InspirationBatchDetail',
        path: 'batches/:jobId',
      },
      {
        component: () => import('#/views/inspiration/runs/detail.vue'),
        meta: {
          activePath: `${ADMIN_ROOT}/channels`,
          authority: ['admin'],
          hideInMenu: true,
          title: '采集记录详情',
        },
        name: 'InspirationRunDetail',
        path: 'runs/:recordId',
      },
      {
        component: () => import('#/views/inspiration/settings/index.vue'),
        meta: {
          authority: ['admin'],
          icon: 'lucide:settings-2',
          title: '系统配置',
        },
        name: 'InspirationSettings',
        path: 'settings',
      },
    ],
  },
];

export default routes;
