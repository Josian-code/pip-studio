const TemplateManagerPage = () => import("@/pages/materials/index.vue");

export const materialRoutes = [
  {
    path: "/materials",
    name: "Materials",
    component: TemplateManagerPage,
  },
];
