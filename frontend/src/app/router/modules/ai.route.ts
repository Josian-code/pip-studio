const AiToolsPage = () => import("@/pages/ai-tools/index.vue");

export const aiRoutes = [
  {
    path: "/ai-tools",
    name: "AiTools",
    component: AiToolsPage,
  },
];
