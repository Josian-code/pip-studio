import type { RouteRecordRaw } from 'vue-router';

export default [
  {
    name: 'CreationAdmin',
    path: '/admin/creation',
    meta: { title: 'AI 创作', icon: 'lucide:pen-line', authority: ['admin'] },
    children: [
      {
        name: 'CreationPrompts',
        path: '/admin/creation/prompts',
        component: () => import('#/views/creation/prompts.vue'),
        meta: { title: '系统提示词', authority: ['admin'] },
      },
    ],
  },
  {
    name: 'SystemConfiguration',
    path: '/admin/system',
    meta: { title: '系统配置', icon: 'lucide:settings', authority: ['admin'] },
    children: [
      {
        name: 'CreationModels',
        path: '/admin/system/models',
        component: () => import('#/views/creation/providers.vue'),
        meta: { title: '模型厂商', authority: ['admin'] },
      },
      {
        name: 'CreationSystemDefaults',
        path: '/admin/system/settings',
        component: () => import('#/views/creation/models.vue'),
        meta: { title: '系统配置', authority: ['admin'] },
      },
    ],
  },
] satisfies RouteRecordRaw[];
