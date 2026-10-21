import type { Router } from "vue-router";

import { useShellStore } from "@/features/shell";
import { APP_TITLE, AUTH_EXPIRED_EVENT } from "@/shared/config";

const PORTAL_PATH = "/";
const HOME_PATH = "/dashboard";
let routerGuardsInstalled = false;
let authExpiredCleanup: (() => void) | null = null;

type AuthExpiredEventDetail = {
  message?: string | undefined;
  redirectTo?: string | undefined;
};

function routeTitle(value: unknown): string {
  return typeof value === "string" && value.trim() ? `${value.trim()} - ${APP_TITLE}` : APP_TITLE;
}

function needsAuthentication(meta: Record<string, unknown>): boolean {
  return meta["public"] !== true && meta["requiresAuth"] !== false;
}

function needsAdminRole(meta: Record<string, unknown>): boolean {
  return meta["requiresAdmin"] === true;
}

function sessionRole(session: { user?: Record<string, unknown> | null | undefined } | null | undefined): string {
  return String(session?.user?.["role"] || "").toLowerCase();
}

function isAdminSession(session: { user?: Record<string, unknown> | null | undefined } | null | undefined): boolean {
  return sessionRole(session) === "admin";
}

function homePathForSession(
  _session: { user?: Record<string, unknown> | null | undefined } | null | undefined
): string {
  return HOME_PATH;
}

function authExpiredDetail(event: Event): AuthExpiredEventDetail {
  return event instanceof CustomEvent && event.detail && typeof event.detail === "object"
    ? (event.detail as AuthExpiredEventDetail)
    : {};
}

function safeRoutePath(value: unknown): string {
  if (typeof value !== "string") return "";
  const path = value.trim();
  if (!path.startsWith("/") || path.startsWith("//")) return "";
  return path;
}

export function cleanupRouterGuards(): void {
  authExpiredCleanup?.();
  authExpiredCleanup = null;
  routerGuardsInstalled = false;
}

export function setupRouterGuards(router: Router): Router {
  if (routerGuardsInstalled) {
    return router;
  }
  routerGuardsInstalled = true;
  let initialSession: Promise<unknown> | null = null;

  router.beforeEach(async (to) => {
    const shellStore = useShellStore();
    const requiresAuth = needsAuthentication(to.meta);

    if (!requiresAuth) {
      if (to.meta.allowAuthenticated === true) {
        if (!shellStore.sessionReady && !initialSession) {
          // 公共门户先显示；恢复失败时由受保护页面重新验证会话。
          initialSession = shellStore
            .refreshSession()
            .catch(() => {})
            .finally(() => {
              initialSession = null;
            });
        }
        return true;
      }
      if (!shellStore.sessionReady && initialSession) await initialSession;
      if (!shellStore.sessionReady) {
        try {
          await shellStore.refreshSession();
        } catch {
          shellStore.markSessionReady();
        }
      }
      if (shellStore.session.authenticated) {
        return homePathForSession(shellStore.session);
      }
      return true;
    }

    if (!shellStore.sessionReady && initialSession) await initialSession;
    let session = shellStore.sessionReady ? shellStore.session : null;
    if (!session) {
      try {
        session = await shellStore.refreshSession();
      } catch {
        shellStore.markSessionReady();
        return { path: PORTAL_PATH, query: { redirect: to.fullPath } };
      }
    }

    if (!session?.authenticated) {
      return { path: PORTAL_PATH, query: { redirect: to.fullPath } };
    }

    if (needsAdminRole(to.meta) && !isAdminSession(session)) {
      return HOME_PATH;
    }

    const requiredPermission = typeof to.meta.permission === "string" ? to.meta.permission : "";
    if (requiredPermission && !session.permissions.includes(requiredPermission)) {
      return HOME_PATH;
    }

    return true;
  });

  router.afterEach((to) => {
    document.title = routeTitle(to.meta.title);
  });

  const handleAuthExpired = (event: Event) => {
    const shellStore = useShellStore();
    const detail = authExpiredDetail(event);
    const explicitRedirect = safeRoutePath(detail.redirectTo);
    const currentRoute = safeRoutePath(router.currentRoute?.value?.fullPath);
    const redirectTarget = explicitRedirect && explicitRedirect !== PORTAL_PATH ? explicitRedirect : currentRoute;
    shellStore.resetSession();
    if (redirectTarget && redirectTarget !== PORTAL_PATH) {
      void router.replace({ path: PORTAL_PATH, query: { redirect: redirectTarget } });
      return;
    }
    void router.replace(PORTAL_PATH);
  };
  window.addEventListener(AUTH_EXPIRED_EVENT, handleAuthExpired);
  authExpiredCleanup = () => window.removeEventListener(AUTH_EXPIRED_EVENT, handleAuthExpired);

  return router;
}
