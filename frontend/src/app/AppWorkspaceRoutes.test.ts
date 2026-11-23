import { createApp, nextTick, type App } from "vue";
import { createPinia, setActivePinia } from "pinia";
import { createMemoryHistory, createRouter, type RouteRecordRaw, type Router } from "vue-router";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

import { cleanupRouterGuards, setupRouterGuards } from "./router/guards";
import { cleanupRouterChunkRecovery, setupRouterChunkRecovery } from "./router/chunkRecovery";

type MountedApp = {
  app: App;
  host: HTMLDivElement;
  router: Router;
  runtimeErrors: unknown[];
};

const authenticatedSession = {
  activePlatformAccount: null,
  activeWorkspace: { id: 1, name: "测试工作区", status: "active" },
  activeWorkspaceId: 1,
  authenticated: true,
  permissions: [],
  platformAccounts: [],
  user: { id: 1, name: "测试用户", role: "member" },
  workspaces: [{ id: 1, name: "测试工作区", status: "active" }],
};

function responseData(data: unknown) {
  return new Response(
    JSON.stringify({
      code: 200,
      data,
      message: "ok",
    }),
    {
      headers: { "Content-Type": "application/json" },
      status: 200,
    }
  );
}

function apiPayload(url: string) {
  if (url.includes("/user/session")) return authenticatedSession;
  if (url.includes("/operation/dashboard/alerts")) return { count: 0, items: [] };
  if (url.includes("/content/item/drafts")) {
    return {
      drafts: [],
      session: { activeWorkspaceId: 1 },
    };
  }
  if (url.includes("/content/library/workspace")) {
    return {
      favoriteWorkKeys: [],
      folderOrderIds: [],
      folders: [],
      workFolderMap: {},
      workOrderKeys: [],
    };
  }
  if (url.includes("/settings/payload")) {
    return {
      accounts: [],
      personas: [],
      session: { activeWorkspaceId: 1 },
      themes: [],
      user: { id: 1, name: "测试用户", username: "tester" },
    };
  }
  if (url.includes("/account/list")) return { accounts: [] };
  if (url.includes("/account/detail")) return {};
  if (url.includes("/ai/modelProfile/list")) {
    return {
      activeImageProfileId: "",
      activeLlmProfileId: "",
      executorLlmProfileId: "",
      imageProfiles: [],
      llmProfiles: [],
      strategyLlmProfileId: "",
    };
  }
  if (url.includes("/execution/job/list")) return { tasks: [] };
  return {};
}

describe("workspace route rendering", () => {
  beforeEach(() => {
    vi.stubGlobal(
      "fetch",
      vi.fn(async (input: RequestInfo | URL) => responseData(apiPayload(String(input))))
    );
    vi.stubGlobal(
      "matchMedia",
      vi.fn(() => ({
        addEventListener: vi.fn(),
        matches: true,
        media: "(prefers-reduced-motion: reduce)",
        onchange: null,
        removeEventListener: vi.fn(),
      }))
    );
  });

  afterEach(() => {
    cleanupRouterChunkRecovery();
    cleanupRouterGuards();
    document.body.innerHTML = "";
    vi.unstubAllGlobals();
    vi.restoreAllMocks();
  });

  it("keeps primary workspaces mounted while navigating through menu routes", async () => {
    const mounted = await mountApp("/drafts");

    try {
      await expectWorkspace(mounted, ".works-panel-vue", "作品");
      await navigateAndExpect(mounted, "/settings?section=accounts", ".settings-account-manager", "账号管理");
      await navigateAndExpect(mounted, "/settings?section=profile", ".account-profile-page", "我的账户");
      await navigateAndExpect(mounted, "/settings?section=models", ".settings-model-config-layout", "文本模型");
      await navigateAndExpect(mounted, "/tasks", ".page-panel", "任务列表");

      expect(mounted.runtimeErrors).toEqual([]);
    } finally {
      mounted.app.unmount();
    }
  }, 30_000);
});

async function mountApp(path: string): Promise<MountedApp> {
  const host = document.createElement("div");
  host.id = "app";
  document.body.appendChild(host);

  const pinia = createPinia();
  const [{ default: AppRoot }, { routes }] = await Promise.all([import("@/App.vue"), import("@/app/router/routes")]);
  const router = createRouter({
    history: createMemoryHistory(),
    routes: routes as RouteRecordRaw[],
  });
  setActivePinia(pinia);
  setupRouterGuards(router);
  setupRouterChunkRecovery(router);
  await router.push(path);
  await router.isReady();

  const runtimeErrors: unknown[] = [];
  const app = createApp(AppRoot);
  app.config.errorHandler = (error) => {
    runtimeErrors.push(error);
  };
  app.use(pinia);
  app.use(router);
  app.mount(host);
  await flushUi();

  return {
    app,
    host,
    router,
    runtimeErrors,
  };
}

async function navigateAndExpect(mounted: MountedApp, path: string, selector: string, expectedText: string) {
  await mounted.router.push(path);
  await flushUi();
  await expectWorkspace(mounted, selector, expectedText);
}

async function expectWorkspace(mounted: MountedApp, selector: string, expectedText: string) {
  await vi.waitFor(() => {
    if (mounted.runtimeErrors.length) {
      throw mounted.runtimeErrors[0];
    }
    expect(
      mounted.host.querySelector(".studio-content template"),
      `${mounted.router.currentRoute.value.fullPath} rendered content inside a hidden native template element`
    ).toBeNull();
    expect(
      mounted.host.querySelector(selector),
      `${mounted.router.currentRoute.value.fullPath} did not render ${selector}: ${mounted.host.innerHTML.slice(0, 1200)}`
    ).not.toBeNull();
    expect(
      mounted.host.textContent,
      `${mounted.router.currentRoute.value.fullPath} did not contain ${expectedText}`
    ).toContain(expectedText);
  }, { timeout: 10_000 });
  expect(mounted.runtimeErrors).toEqual([]);
}

async function flushUi() {
  await Promise.resolve();
  await nextTick();
  await Promise.resolve();
  await nextTick();
}
