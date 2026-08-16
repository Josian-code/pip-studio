import "vue-router";

declare module "vue-router" {
  interface RouteMeta {
    /** 是否允许未登录访问。 */
    public?: boolean | undefined;
    /** 是否隐藏默认工作台壳层。 */
    bare?: boolean | undefined;
    /** 是否需要登录，默认除 public 外都需要。 */
    requiresAuth?: boolean | undefined;
    /** 是否仅允许管理员访问。 */
    requiresAdmin?: boolean | undefined;
    /** 是否不出现在 Vben 菜单和标签菜单中。 */
    hideInMenu?: boolean | undefined;
    /** 公开页是否允许已登录用户停留。 */
    allowAuthenticated?: boolean | undefined;
    /** 路由标题，用于浏览器标题。 */
    title?: string | undefined;
    /** 访问该路由需要的权限码。 */
    permission?: string | undefined;
    /** keep-alive 缓存 key。 */
    keepAliveKey?: string | undefined;
    /** 创作入口需要保留组件实例。 */
    creatorKeepAlive?: boolean | undefined;
  }
}
