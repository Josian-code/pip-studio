const PortalPage = () => import("@/pages/portal/index.vue");
const DashboardPage = () => import("@/pages/dashboard/index.vue");
const DraftsPage = () => import("@/pages/drafts/index.vue");
const IdeasPage = () => import("@/pages/ideas/index.vue");
const GeoPage = () => import("@/pages/geo/index.vue");

export const homeRoutes = [
  {
    path: "/",
    name: "Portal",
    component: PortalPage,
    meta: {
      public: true,
      bare: true,
      allowAuthenticated: true,
      title: "Pip Studio - AI 内容创作与个人 IP 运营助手",
    },
  },
  {
    path: "/dashboard",
    name: "Dashboard",
    component: DashboardPage,
  },
  {
    path: "/ideas",
    name: "Ideas",
    component: IdeasPage,
  },
  {
    path: "/ideas/discover",
    name: "IdeasDiscover",
    component: IdeasPage,
  },
  {
    path: "/drafts",
    name: "Drafts",
    component: DraftsPage,
  },
  {
    path: "/geo",
    name: "Geo",
    component: GeoPage,
  },
];
