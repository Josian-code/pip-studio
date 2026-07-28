type WorkspaceViewRoute = {
  fullPath: string;
  name?: string | symbol | null | undefined;
  params?: Record<string, unknown> | undefined;
  path: string;
};

/**
 * 生成工作区页面实例 key。query 和 hash 属于页内状态，不应触发整个页面重建。
 */
export function workspaceViewKey(route: WorkspaceViewRoute): string {
  const routeIdentity = route.name === null || route.name === undefined
    ? route.path
    : String(route.name);
  const params = Object.entries(route.params || {})
    .sort(([left], [right]) => left.localeCompare(right))
    .map(([key, value]) => [
      key,
      Array.isArray(value) ? value.map((item) => String(item)) : String(value ?? ""),
    ]);
  return JSON.stringify([routeIdentity, params]);
}
