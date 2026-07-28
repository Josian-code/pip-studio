import { aiRoutes } from "./modules/ai.route";
import { adminRoutes } from "./modules/admin.route";
import { creationRoutes } from "./modules/creation.route";
import { homeRoutes } from "./modules/home.route";
import { materialRoutes } from "./modules/material.route";
import { settingsRoutes } from "./modules/settings.route";
import { taskRoutes } from "./modules/task.route";

export const routes = [
  ...homeRoutes,
  ...creationRoutes,
  ...taskRoutes,
  ...materialRoutes,
  ...aiRoutes,
  ...settingsRoutes,
  ...adminRoutes,
  {
    path: "/:pathMatch(.*)*",
    redirect: "/dashboard",
  },
];
