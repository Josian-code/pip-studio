const TaskDetailPage = () => import("@/pages/tasks/detail/index.vue");
const TasksPage = () => import("@/pages/tasks/index.vue");

export const taskRoutes = [
  {
    path: "/operation/overview",
    name: "OperationOverview",
    component: () => import("@/pages/operation/overview/index.vue"),
  },
  {
    path: "/operation/analytics",
    name: "OperationAnalytics",
    component: () => import("@/pages/operation/analytics/index.vue"),
  },
  {
    path: "/tasks",
    name: "Tasks",
    component: TasksPage,
  },
  {
    path: "/tasks/detail",
    name: "TaskDetail",
    component: TaskDetailPage,
  },
];
