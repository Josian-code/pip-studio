const SettingsPage = () => import("@/pages/settings/index.vue");

export const settingsRoutes = [
  {
    path: "/settings",
    name: "Settings",
    component: SettingsPage,
  },
];
