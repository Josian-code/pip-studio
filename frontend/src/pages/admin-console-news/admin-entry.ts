type AdminConsoleEntryOptions = {
  adminDevBase?: string | undefined;
  appBase: string;
  development: boolean;
  routeFullPath: string;
};

function normalizePathBase(value: string | undefined, fallback: string): string {
  const rawValue = (value || fallback).trim() || fallback;
  if (/^https?:\/\//i.test(rawValue)) {
    throw new Error("管理台开发入口必须使用同源路径。");
  }
  if (rawValue === "/") return "/";
  return `/${rawValue.replace(/^\/+|\/+$/g, "")}/`;
}

function normalizeRouteFullPath(value: string): string {
  const routePath = value.trim();
  return routePath.startsWith("/") ? routePath : `/${routePath}`;
}

export function buildAdminConsoleEntry({
  adminDevBase,
  appBase,
  development,
  routeFullPath,
}: AdminConsoleEntryOptions): string {
  const normalizedAppBase = normalizePathBase(appBase, "/");
  const entryPath = development
    ? normalizePathBase(adminDevBase, `${normalizedAppBase}admin-dev/`)
    : `${normalizedAppBase}admin/index.html`;

  return `${entryPath}#${normalizeRouteFullPath(routeFullPath)}`;
}
