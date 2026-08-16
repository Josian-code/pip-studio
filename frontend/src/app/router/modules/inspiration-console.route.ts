import type { RouteRecordRaw } from "vue-router";

const InspirationNewsAdminRedirect = () => import("@/pages/admin-console-news/index.vue");

export const inspirationAdminRoutes: RouteRecordRaw[] = [
  {
    path: "/admin/inspiration/news/:pathMatch(.*)*",
    name: "InspirationNewsAdminRedirect",
    component: InspirationNewsAdminRedirect,
    meta: { requiresAdmin: true, title: "正在进入 Pip Studio 管理台" },
  },
];
