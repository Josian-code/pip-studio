import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import type { Router } from "vue-router";

import { AUTH_EXPIRED_EVENT } from "@/shared/config";

import { cleanupRouterGuards, setupRouterGuards } from "./guards";

const shellStoreRef = vi.hoisted(() => ({
  current: null as {
    markSessionReady: ReturnType<typeof vi.fn>;
    refreshSession: ReturnType<typeof vi.fn>;
    resetSession: ReturnType<typeof vi.fn>;
    session: { authenticated: boolean; permissions: string[]; user?: Record<string, unknown> | null };
    sessionReady: boolean;
  } | null,
}));

vi.mock("@/features/shell", () => ({
  useShellStore: () => shellStoreRef.current,
}));

type BeforeEachGuard = Parameters<Router["beforeEach"]>[0];

function createRouterStub() {
  let beforeEachGuard: BeforeEachGuard | null = null;
  const router = {
    afterEach: vi.fn(),
    beforeEach: vi.fn((guard: BeforeEachGuard) => {
      beforeEachGuard = guard;
      return () => {};
    }),
    currentRoute: { value: { fullPath: "/" } },
    replace: vi.fn(),
  } as unknown as Router;

  return {
    router,
    guard: () => {
      if (!beforeEachGuard) {
        throw new Error("router guard was not installed");
      }
      return beforeEachGuard;
    },
  };
}

describe("router guards", () => {
  beforeEach(() => {
    cleanupRouterGuards();
    shellStoreRef.current = {
      markSessionReady: vi.fn(() => {
        if (shellStoreRef.current) {
          shellStoreRef.current.sessionReady = true;
        }
      }),
      refreshSession: vi.fn(async () => {
        if (!shellStoreRef.current) return null;
        shellStoreRef.current.session = {
          authenticated: true,
          permissions: [],
          user: { name: "creator" },
        };
        shellStoreRef.current.sessionReady = true;
        return shellStoreRef.current.session;
      }),
      resetSession: vi.fn(),
      session: { authenticated: false, permissions: [], user: null },
      sessionReady: false,
    };
  });

  afterEach(() => {
    cleanupRouterGuards();
    shellStoreRef.current = null;
  });

  it("hydrates session on public routes that allow authenticated users to stay", async () => {
    const { router, guard } = createRouterStub();
    setupRouterGuards(router);

    const beforeEachGuard = guard();
    const result = await beforeEachGuard.call(
      undefined,
      {
        fullPath: "/",
        meta: { allowAuthenticated: true, public: true },
        path: "/",
      } as Parameters<BeforeEachGuard>[0],
      {} as Parameters<BeforeEachGuard>[1],
      vi.fn() as Parameters<BeforeEachGuard>[2]
    );

    expect(result).toBe(true);
    expect(shellStoreRef.current?.refreshSession).toHaveBeenCalledTimes(1);
    expect(shellStoreRef.current?.session.authenticated).toBe(true);
  });

  it.each([true, false])(
    "shows the portal before a slow session resolves and gates protected routes (authenticated=%s)",
    async (authenticated) => {
      const store = shellStoreRef.current!;
      let finishSession!: () => void;
      store.refreshSession.mockImplementationOnce(
        () =>
          new Promise((resolve) => {
            finishSession = () => {
              store.session = { authenticated, permissions: [], user: authenticated ? { name: "creator" } : null };
              store.sessionReady = true;
              resolve(store.session);
            };
          })
      );
      const { router, guard } = createRouterStub();
      setupRouterGuards(router);
      const runGuard = (path: string, meta: Record<string, unknown>) =>
        guard().call(
          undefined,
          { fullPath: path, meta, path } as Parameters<BeforeEachGuard>[0],
          {} as Parameters<BeforeEachGuard>[1],
          vi.fn() as Parameters<BeforeEachGuard>[2]
        );

      expect(await runGuard("/", { allowAuthenticated: true, public: true })).toBe(true);
      expect(store.sessionReady).toBe(false);
      let protectedNavigationResolved = false;
      const protectedNavigation = Promise.resolve(runGuard("/tasks?view=mine", {})).then((result) => {
        protectedNavigationResolved = true;
        return result;
      });
      await Promise.resolve();
      expect(protectedNavigationResolved).toBe(false);
      expect(store.refreshSession).toHaveBeenCalledTimes(1);

      finishSession();
      expect(await protectedNavigation).toEqual(
        authenticated ? true : { path: "/", query: { redirect: "/tasks?view=mine" } }
      );
      expect(store.refreshSession).toHaveBeenCalledTimes(1);
    }
  );

  it("retries failed background hydration before allowing a protected route", async () => {
    const store = shellStoreRef.current!;
    let failSession!: (error: Error) => void;
    store.refreshSession
      .mockImplementationOnce(
        () =>
          new Promise((_resolve, reject) => {
            failSession = reject;
          })
      )
      .mockRejectedValueOnce(new Error("offline"));
    const { router, guard } = createRouterStub();
    setupRouterGuards(router);
    const runGuard = (path: string, meta: Record<string, unknown>) =>
      guard().call(
        undefined,
        { fullPath: path, meta, path } as Parameters<BeforeEachGuard>[0],
        {} as Parameters<BeforeEachGuard>[1],
        vi.fn() as Parameters<BeforeEachGuard>[2]
      );

    expect(await runGuard("/", { allowAuthenticated: true, public: true })).toBe(true);
    const protectedNavigation = runGuard("/tasks", {});
    failSession(new Error("offline"));

    expect(await protectedNavigation).toEqual({ path: "/", query: { redirect: "/tasks" } });
    expect(store.refreshSession).toHaveBeenCalledTimes(2);
    expect(store.markSessionReady).toHaveBeenCalledTimes(1);
  });

  it("redirects regular users away from admin routes", async () => {
    shellStoreRef.current = {
      markSessionReady: vi.fn(),
      refreshSession: vi.fn(),
      resetSession: vi.fn(),
      session: {
        authenticated: true,
        permissions: [],
        user: { name: "creator", role: "user" },
      },
      sessionReady: true,
    };
    const { router, guard } = createRouterStub();
    setupRouterGuards(router);

    const result = await guard().call(
      undefined,
      {
        fullPath: "/admin",
        meta: { requiresAdmin: true },
        path: "/admin",
      } as unknown as Parameters<BeforeEachGuard>[0],
      {} as Parameters<BeforeEachGuard>[1],
      vi.fn() as Parameters<BeforeEachGuard>[2]
    );

    expect(result).toBe("/dashboard");
  });

  it("allows global admin users to enter admin routes", async () => {
    shellStoreRef.current = {
      markSessionReady: vi.fn(),
      refreshSession: vi.fn(),
      resetSession: vi.fn(),
      session: {
        authenticated: true,
        permissions: [],
        user: { name: "admin", role: "admin" },
      },
      sessionReady: true,
    };
    const { router, guard } = createRouterStub();
    setupRouterGuards(router);

    const result = await guard().call(
      undefined,
      {
        fullPath: "/admin",
        meta: { requiresAdmin: true },
        path: "/admin",
      } as unknown as Parameters<BeforeEachGuard>[0],
      {} as Parameters<BeforeEachGuard>[1],
      vi.fn() as Parameters<BeforeEachGuard>[2]
    );

    expect(result).toBe(true);
  });

  it("keeps global admin users on the workspace while the management console is being rebuilt", async () => {
    shellStoreRef.current = {
      markSessionReady: vi.fn(),
      refreshSession: vi.fn(),
      resetSession: vi.fn(),
      session: {
        authenticated: true,
        permissions: [],
        user: { name: "admin", role: "admin" },
      },
      sessionReady: true,
    };
    const { router, guard } = createRouterStub();
    setupRouterGuards(router);

    const result = await guard().call(
      undefined,
      {
        fullPath: "/dashboard",
        meta: {},
        path: "/dashboard",
      } as unknown as Parameters<BeforeEachGuard>[0],
      {} as Parameters<BeforeEachGuard>[1],
      vi.fn() as Parameters<BeforeEachGuard>[2]
    );

    expect(result).toBe(true);
  });

  it("sends authenticated admin users from public entry to the workspace", async () => {
    shellStoreRef.current = {
      markSessionReady: vi.fn(),
      refreshSession: vi.fn(async () => {
        if (!shellStoreRef.current) return null;
        shellStoreRef.current.session = {
          authenticated: true,
          permissions: [],
          user: { name: "admin", role: "admin" },
        };
        shellStoreRef.current.sessionReady = true;
        return shellStoreRef.current.session;
      }),
      resetSession: vi.fn(),
      session: { authenticated: false, permissions: [], user: null },
      sessionReady: false,
    };
    const { router, guard } = createRouterStub();
    setupRouterGuards(router);

    const result = await guard().call(
      undefined,
      {
        fullPath: "/",
        meta: { public: true },
        path: "/",
      } as Parameters<BeforeEachGuard>[0],
      {} as Parameters<BeforeEachGuard>[1],
      vi.fn() as Parameters<BeforeEachGuard>[2]
    );

    expect(result).toBe("/dashboard");
  });

  it("preserves the current route when the session expires", () => {
    const { router } = createRouterStub();
    if (router.currentRoute) {
      router.currentRoute.value = { fullPath: "/admin/inspiration/news/channels" } as never;
    }
    setupRouterGuards(router);

    window.dispatchEvent(new CustomEvent(AUTH_EXPIRED_EVENT));

    expect(shellStoreRef.current?.resetSession).toHaveBeenCalledTimes(1);
    expect(router.replace).toHaveBeenCalledWith({
      path: "/",
      query: { redirect: "/admin/inspiration/news/channels" },
    });
  });
});
