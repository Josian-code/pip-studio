import type { RouteRecordRaw } from 'vue-router';

const routes: RouteRecordRaw[] = [
  {
    meta: {
      authority: ['socialPlatform.read', 'socialPlatform.account.read'],
      icon: 'lucide:send',
      title: '社交媒体',
    },
    name: 'SocialMediaManagement',
    path: '/admin/social-media',
    children: [
      {
        component: () => import('#/views/social-platform/index.vue'),
        meta: {
          authority: ['socialPlatform.read'],
          icon: 'lucide:globe',
          title: '社交平台管理',
        },
        name: 'SocialPlatformManagement',
        path: '/admin/social-platform',
      },
      {
        component: () => import('#/views/social-platform/accounts.vue'),
        meta: {
          authority: ['socialPlatform.account.read'],
          icon: 'lucide:users-round',
          title: '社交账号管理',
        },
        name: 'SocialPlatformAccounts',
        path: '/admin/social-platform/accounts',
      },
      {
        component: () => import('#/views/social-platform/account-detail.vue'),
        meta: {
          activePath: '/admin/social-platform/accounts',
          authority: ['socialPlatform.account.read'],
          hideInMenu: true,
          title: '账号详情',
        },
        name: 'SocialPlatformAccountDetail',
        path: '/admin/social-platform/accounts/:workspaceId/:accountId',
      },
      {
        component: () => import('#/views/social-platform/detail.vue'),
        meta: { activePath: '/admin/social-platform', authority: ['socialPlatform.read'], hideInMenu: true, title: '平台详情' },
        name: 'SocialPlatformDetail',
        path: '/admin/social-platform/detail/:platformKey',
      },
      {
        component: () => import('#/views/social-platform/scene.vue'),
        meta: {
          activePath: '/admin/social-platform',
          authority: ['socialPlatform.read'],
          hideInMenu: true,
          title: '场景规则',
        },
        name: 'SocialPlatformScene',
        path: '/admin/social-platform/scene/:sceneKey',
      },
    ],
  },
];

export default routes;
