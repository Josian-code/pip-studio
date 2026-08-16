/**
 * 根据管理台入口基路径计算同源前台基路径。
 *
 * @param baseUrl Vite 管理台入口基路径，例如 /pip/admin/ 或 /pip/admin-dev/
 * @returns 前台入口基路径，例如 /pip/
 */
export function getPipFrontendBase(baseUrl: string) {
  return baseUrl.replace(/admin(?:-dev)?\/?$/, '');
}
