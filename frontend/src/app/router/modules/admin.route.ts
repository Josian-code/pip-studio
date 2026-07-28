const AdminPage = () => import("@/pages/admin/index.vue");

export const adminRoutes = [
  {
    path: "/admin",
    redirect: "/admin/inspiration/news",
  },
  {
    path: "/admin/inspiration/news",
    name: "AdminInspirationNews",
    component: AdminPage,
    meta: {
      requiresAdmin: true,
      title: "资讯选题",
    },
  },
  {
    path: "/admin/inspiration/news/platforms/:platformKey",
    name: "AdminInspirationNewsPlatformDetail",
    component: AdminPage,
    meta: {
      requiresAdmin: true,
      title: "资讯平台详情",
    },
  },
];
