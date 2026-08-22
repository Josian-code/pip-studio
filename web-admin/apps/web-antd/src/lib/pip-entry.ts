/**
 * 根据管理台入口基路径计算同源前台基路径。
 *
 * @param baseUrl Vite 管理台入口基路径，例如 /pip/admin/ 或 /pip/admin-dev/
 * @returns 前台入口基路径，例如 /pip/
 */
export function getPipFrontendBase(baseUrl: string) {
  return baseUrl.replace(/admin(?:-dev)?\/?$/, '');
}

/**
 * 将后端返回的前台相对静态资源地址转换为管理台可访问地址。
 *
 * @param value 资源地址，例如 assets/images/logo.png
 * @param baseUrl Vite 管理台入口基路径
 * @returns 管理台当前部署环境下的资源地址
 */
export function getPipAssetUrl(value: null | string | undefined, baseUrl: string) {
  const source = String(value || '').trim();
  if (!source || /^(?:[a-z]+:|\/)/i.test(source)) return source;
  return `${getPipFrontendBase(baseUrl)}${source.replace(/^\.\//, '')}`;
}
