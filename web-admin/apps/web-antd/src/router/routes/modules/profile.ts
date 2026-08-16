import type { RouteRecordRaw } from 'vue-router';

const routes: RouteRecordRaw[] = [
  {
    component: () => import('#/views/_core/profile/index.vue'),
    meta: {
      authority: ['admin'],
      hideInMenu: true,
      icon: 'lucide:user',
      title: '个人中心',
    },
    name: 'Profile',
    path: '/profile',
  },
];

export default routes;
