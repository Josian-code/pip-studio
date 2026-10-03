import type { RouteRecordRaw } from 'vue-router';

const routes: RouteRecordRaw[] = [
  {
    component: () => import('#/views/social-platform/index.vue'),
    meta: {
      authority: ['admin'],
      icon: 'lucide:send',
      title: '社交媒体',
    },
    name: 'SocialPlatformManagement',
    path: '/admin/social-platform',
  },
  {
    component: () => import('#/views/social-platform/scene.vue'),
    meta: {
      activePath: '/admin/social-platform',
      authority: ['admin'],
      hideInMenu: true,
      title: '场景规则',
    },
    name: 'SocialPlatformScene',
    path: '/admin/social-platform/scene/:sceneKey',
  },
];

export default routes;
