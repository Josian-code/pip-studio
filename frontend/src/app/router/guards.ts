import type { Router } from "vue-router";

import { useShellStore } from "@/features/shell";
import { APP_TITLE, AUTH_EXPIRED_EVENT } from "@/shared/config";

const PORTAL_PATH = "/";
const HOME_PATH = "/dashboard";
const ADMIN_HOME_PATH = "/admin";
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

function homePathForSession(session: { user?: Record<string, unknown> | null | undefined } | null | undefined): string {
  return isAdminSession(session) ? ADMIN_HOME_PATH : HOME_PATH;
}

function authExpiredDetail(event: Event): AuthExpiredEventDetail {
  return event instanceof CustomEvent && event.detail && typeof event.detail === "object"
    ? (event.detail as AuthExpiredEventDetail)
    : {};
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

  router.beforeEach(async (to) => {
    const shellStore = useShellStore();
    const requiresAuth = needsAuthentication(to.meta);

    if (!requiresAuth) {
      if (!shellStore.sessionReady) {
        try {
          await shellStore.refreshSession();
        } catch {
          shellStore.markSessionReady();
        }
      }
      if (to.meta.allowAuthenticated === true) {
        return true;
      }
      if (shellStore.session.authenticated) {
        return homePathForSession(shellStore.session);
      }
      return true;
    }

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

    if (isAdminSession(session) && to.path === HOME_PATH) {
      return ADMIN_HOME_PATH;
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
    shellStore.resetSession();
    router.replace(detail.redirectTo || PORTAL_PATH);
  };
  window.addEventListener(AUTH_EXPIRED_EVENT, handleAuthExpired);
  authExpiredCleanup = () => window.removeEventListener(AUTH_EXPIRED_EVENT, handleAuthExpired);

  return router;
}
