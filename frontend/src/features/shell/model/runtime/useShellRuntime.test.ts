import { reactive } from "vue";
import { createPinia, setActivePinia } from "pinia";
import { beforeEach, describe, expect, it, vi } from "vitest";
import type { RouteLocationNormalizedLoaded, Router } from "vue-router";

import { MORE_NAV_PATH } from "@/app/config/navigation";
import { logout } from "@/features/user";

import { useShellRuntime } from "./useShellRuntime";

vi.mock("@/features/user", () => ({
  logout: vi.fn(),
}));

const logoutMock = vi.mocked(logout);

describe("useShellRuntime", () => {
  beforeEach(() => {
    setActivePinia(createPinia());
    vi.clearAllMocks();
  });

  it("returns to portal after logout", async () => {
    logoutMock.mockResolvedValue({ ok: true });
    const route = reactive({
      fullPath: "/dashboard",
      meta: {},
      path: "/dashboard",
    }) as RouteLocationNormalizedLoaded;
    const router = {
      replace: vi.fn(),
    } as unknown as Router;
    const runtime = useShellRuntime({
      route,
      router,
    });

    runtime.handleUtilityMenu("logout");

    await vi.waitFor(() => expect(logoutMock).toHaveBeenCalledTimes(1));
    expect(router.replace).toHaveBeenCalledWith({ path: "/" });
  });

  it("hides the C-end shell chrome and alert refresh on admin routes", () => {
    const route = reactive({
      fullPath: "/admin/inspiration/news/overview",
      meta: {},
      path: "/admin/inspiration/news/overview",
    }) as RouteLocationNormalizedLoaded;
    const router = {
      push: vi.fn(),
    } as unknown as Router;
    const runtime = useShellRuntime({
      route,
      router,
    });

    expect(runtime.chromeHidden.value).toBe(true);
  });

  it("opens creation launcher from create nav instead of navigating directly", () => {
    const route = reactive({
      fullPath: "/dashboard",
      meta: {},
      path: "/dashboard",
    }) as RouteLocationNormalizedLoaded;
    const router = {
      push: vi.fn(),
    } as unknown as Router;
    const runtime = useShellRuntime({
      route,
      router,
    });

    runtime.handleNavClick("/articles/new");

    expect(runtime.creationLauncherOpen.value).toBe(true);
    expect(router.push).not.toHaveBeenCalled();
  });

  it("opens recent creations menu from home nav", () => {
    const route = reactive({
      fullPath: "/ideas",
      meta: {},
      path: "/ideas",
    }) as RouteLocationNormalizedLoaded;
    const router = {
      push: vi.fn(),
    } as unknown as Router;
    const runtime = useShellRuntime({
      route,
      router,
    });

    runtime.handleNavClick("/dashboard");

    expect(runtime.menuPanelOpen.value).toBe(true);
    expect(runtime.creationLauncherOpen.value).toBe(false);
    expect(router.push).toHaveBeenCalledWith("/dashboard");
  });

  it("opens favorite works menu from works nav", () => {
    const route = reactive({
      fullPath: "/ideas",
      meta: {},
      path: "/ideas",
    }) as RouteLocationNormalizedLoaded;
    const router = {
      push: vi.fn(),
    } as unknown as Router;
    const runtime = useShellRuntime({
      route,
      router,
    });

    runtime.handleNavClick("/drafts");

    expect(runtime.menuPanelOpen.value).toBe(true);
    expect(runtime.creationLauncherOpen.value).toBe(false);
    expect(router.push).toHaveBeenCalledWith("/drafts");
  });

  it("does not open the works menu for the AI reducer tool route", () => {
    const route = reactive({
      fullPath: "/drafts?tool=ai-reducer",
      meta: {},
      path: "/drafts",
    }) as RouteLocationNormalizedLoaded;
    const router = {
      push: vi.fn(),
    } as unknown as Router;
    const runtime = useShellRuntime({
      route,
      router,
    });

    expect(runtime.menuPanelOpen.value).toBe(false);
  });

  it("does not open the settings side menu on profile route", () => {
    const route = reactive({
      fullPath: "/settings?section=profile",
      meta: {},
      path: "/settings",
    }) as RouteLocationNormalizedLoaded;
    const router = {
      push: vi.fn(),
    } as unknown as Router;
    const runtime = useShellRuntime({
      route,
      router,
    });

    expect(runtime.menuPanelOpen.value).toBe(false);
  });

  it("does not open the settings side menu on model configuration routes", () => {
    const route = reactive({
      fullPath: "/settings?section=models&modelType=llm",
      meta: {},
      path: "/settings",
    }) as RouteLocationNormalizedLoaded;
    const router = {
      push: vi.fn(),
    } as unknown as Router;
    const runtime = useShellRuntime({
      route,
      router,
    });

    expect(runtime.menuPanelOpen.value).toBe(false);
  });

  it("keeps the settings side menu for account configuration routes", () => {
    const route = reactive({
      fullPath: "/settings?section=accounts",
      meta: {},
      path: "/settings",
    }) as RouteLocationNormalizedLoaded;
    const router = {
      push: vi.fn(),
    } as unknown as Router;
    const runtime = useShellRuntime({
      route,
      router,
    });

    expect(runtime.menuPanelOpen.value).toBe(true);
  });

  it("closes the settings side menu when navigating to my account from the panel", () => {
    const route = reactive({
      fullPath: "/settings?section=accounts",
      meta: {},
      path: "/settings",
    }) as RouteLocationNormalizedLoaded;
    const router = {
      push: vi.fn(),
    } as unknown as Router;
    const runtime = useShellRuntime({
      route,
      router,
    });

    expect(runtime.menuPanelOpen.value).toBe(true);

    runtime.handleNavClick("/settings?section=profile", "panel");

    expect(runtime.menuPanelOpen.value).toBe(false);
    expect(router.push).toHaveBeenCalledWith("/settings?section=profile");
  });

  it("toggles the current sidebar menu icon without navigating", () => {
    const route = reactive({
      fullPath: "/dashboard",
      meta: {},
      path: "/dashboard",
    }) as RouteLocationNormalizedLoaded;
    const router = {
      push: vi.fn(),
    } as unknown as Router;
    const runtime = useShellRuntime({
      route,
      router,
    });

    expect(runtime.menuPanelOpen.value).toBe(true);

    runtime.handleNavClick("/dashboard", "sidebar");

    expect(runtime.menuPanelOpen.value).toBe(false);
    expect(router.push).not.toHaveBeenCalled();

    runtime.handleNavClick("/dashboard", "sidebar");

    expect(runtime.menuPanelOpen.value).toBe(true);
    expect(router.push).not.toHaveBeenCalled();
  });

  it("keeps the more nav as a no-op placeholder", () => {
    const route = reactive({
      fullPath: "/dashboard",
      meta: {},
      path: "/dashboard",
    }) as RouteLocationNormalizedLoaded;
    const router = {
      push: vi.fn(),
    } as unknown as Router;
    const runtime = useShellRuntime({
      route,
      router,
    });

    expect(runtime.menuPanelOpen.value).toBe(true);

    runtime.handleNavClick(MORE_NAV_PATH, "sidebar");

    expect(runtime.menuPanelOpen.value).toBe(false);
    expect(runtime.creationLauncherOpen.value).toBe(false);
    expect(router.push).not.toHaveBeenCalled();
  });

  it("opens the account registration flow from add account utility action", () => {
    const route = reactive({
      fullPath: "/dashboard",
      meta: {},
      path: "/dashboard",
    }) as RouteLocationNormalizedLoaded;
    const router = {
      push: vi.fn(),
    } as unknown as Router;
    const notify = {
      error: vi.fn(),
      info: vi.fn(),
      success: vi.fn(),
    };
    const openAccountAdd = vi.fn();
    const runtime = useShellRuntime({
      route,
      router,
      notify,
      openAccountAdd,
    });

    runtime.handleUtilityMenu("account-add");

    expect(openAccountAdd).toHaveBeenCalledTimes(1);
    expect(notify.info).not.toHaveBeenCalled();
  });

  it("keeps the inspiration second-level menu open when route changes to ideas", async () => {
    const route = reactive({
      fullPath: "/dashboard",
      meta: {},
      path: "/dashboard",
    }) as RouteLocationNormalizedLoaded;
    const router = {
      push: vi.fn(),
    } as unknown as Router;
    const runtime = useShellRuntime({
      route,
      router,
    });

    runtime.toggleMenuPanel();
    runtime.handleNavClick("/articles/new");
    expect(runtime.menuPanelOpen.value).toBe(false);
    expect(runtime.creationLauncherOpen.value).toBe(true);

    route.fullPath = "/ideas";
    route.path = "/ideas";

    await vi.waitFor(() => expect(runtime.creationLauncherOpen.value).toBe(false));
    expect(runtime.menuPanelOpen.value).toBe(true);
  });
});
