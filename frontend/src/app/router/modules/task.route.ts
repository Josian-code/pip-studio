const TaskDetailPage = () => import("@/pages/tasks/detail/index.vue");
const TasksPage = () => import("@/pages/tasks/index.vue");

export const taskRoutes = [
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
