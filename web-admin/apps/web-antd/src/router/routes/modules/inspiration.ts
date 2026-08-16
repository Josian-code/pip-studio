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
        meta: {
          authority: ['admin'],
          icon: 'lucide:layout-dashboard',
          title: '运行总览',
        },
        name: 'InspirationOverviewSection',
        path: `${ADMIN_ROOT}/overview`,
        children: [
          {
            component: () => import('#/views/inspiration/overview/index.vue'),
            meta: {
              affixTab: true,
              authority: ['admin'],
              hideInBreadcrumb: true,
              hideInMenu: true,
              title: '运行总览',
            },
            name: 'InspirationOverview',
            path: '',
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
            path: `${ADMIN_ROOT}/hotspots/:hotspotId`,
          },
        ],
      },
      {
        meta: {
          authority: ['admin'],
          icon: 'lucide:boxes',
          title: '平台管理',
        },
        name: 'InspirationPlatformsSection',
        path: `${ADMIN_ROOT}/platforms`,
        children: [
          {
            component: () => import('#/views/inspiration/platforms/index.vue'),
            meta: {
              authority: ['admin'],
              hideInBreadcrumb: true,
              hideInMenu: true,
              title: '平台管理',
            },
            name: 'InspirationPlatforms',
            path: '',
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
            path: ':platformKey',
          },
        ],
      },
      {
        meta: {
          authority: ['admin'],
          icon: 'lucide:cable',
          title: '渠道管理',
        },
        name: 'InspirationChannelsSection',
        path: `${ADMIN_ROOT}/channels`,
        children: [
          {
            component: () => import('#/views/inspiration/channels/index.vue'),
            meta: {
              authority: ['admin'],
              hideInBreadcrumb: true,
              hideInMenu: true,
              title: '渠道管理',
            },
            name: 'InspirationChannels',
            path: '',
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
            path: ':channelId',
          },
          {
            component: () =>
              import('#/views/inspiration/channels/item-detail.vue'),
            meta: {
              activePath: `${ADMIN_ROOT}/channels`,
              authority: ['admin'],
              hideInMenu: true,
              title: '渠道内容详情',
            },
            name: 'InspirationChannelItemDetail',
            path: ':channelId/items/:itemId',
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
            path: `${ADMIN_ROOT}/batches/:jobId`,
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
            path: `${ADMIN_ROOT}/runs/:recordId`,
          },
        ],
      },
      {
        component: () => import('#/views/inspiration/settings/index.vue'),
        meta: {
          authority: ['admin'],
          icon: 'lucide:settings-2',
          title: '系统配置',
        },
        name: 'InspirationSettings',
        path: `${ADMIN_ROOT}/settings`,
      },
    ],
  },
];

export default routes;
