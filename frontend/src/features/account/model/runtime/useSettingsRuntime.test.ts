import { createApp, defineComponent, nextTick, reactive } from "vue";
import { createPinia } from "pinia";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import type { RouteLocationNormalizedLoaded } from "vue-router";

import { useAccountDirectoryStore } from "../state/account-directory.store";
import { settingsRouteLoadKey, useSettingsRuntime } from "./useSettingsRuntime";
import type { SettingsPayload } from "../../api";

const context = vi.hoisted(() => ({
  route: null as { path: string; fullPath: string; query: Record<string, string> } | null,
  replace: vi.fn(), refreshSession: vi.fn(),
  success: vi.fn(), error: vi.fn(), warning: vi.fn(),
  settings: vi.fn(), detail: vi.fn(), profile: vi.fn(), delete: vi.fn(), platforms: vi.fn(),
}));
vi.mock("vue-router", () => ({
  useRoute: () => context.route,
  useRouter: () => ({ replace: context.replace }),
}));
vi.mock("../../api", () => ({
  getSettings: context.settings,
  getPlatformAccountDetail: context.detail,
  getAccountProfileSnapshot: context.profile,
  deletePlatformAccount: context.delete,
}));
vi.mock("@/features/user", () => ({ updateProfile: vi.fn() }));
vi.mock("../../api/account-directory.api", () => ({
  pageWorkspacePlatforms: context.platforms,
}));

function deferred<T>() {
  let resolve!: (value: T) => void;
  let reject!: (cause: unknown) => void;
  const promise = new Promise<T>((done, fail) => { resolve = done; reject = fail; });
  return { promise, resolve, reject };
}

function settingsPayload(): SettingsPayload {
  return { session: { activeWorkspaceId: "10" }, user: { username: "当前用户" } };
}

function settingsRoute(query: Record<string, string>): Pick<RouteLocationNormalizedLoaded, "path" | "query"> {
  return {
    path: "/settings",
    query,
  };
}

describe("settingsRouteLoadKey", () => {
  it("does not reload settings data when only the model type changes", () => {
    expect(settingsRouteLoadKey(settingsRoute({ section: "models", modelType: "llm" }))).toBe(
      settingsRouteLoadKey(settingsRoute({ section: "models", modelType: "image" }))
    );
  });

  it("does not reload settings data for page-only query state", () => {
    expect(settingsRouteLoadKey(settingsRoute({ section: "accounts", platform: "all" }))).toBe(
      settingsRouteLoadKey(settingsRoute({ section: "models", configTab: "video" }))
    );
  });

  it.each([
    [{ section: "accounts" }, { section: "accounts", accountId: "12" }],
    [{ section: "accounts" }, { section: "accounts", mode: "new" }],
  ])("reloads settings data for backend query changes", (left, right) => {
    expect(settingsRouteLoadKey(settingsRoute(left))).not.toBe(
      settingsRouteLoadKey(settingsRoute(right))
    );
  });
});

describe("设置页账号删除的目标隔离", () => {
  let pinia: ReturnType<typeof createPinia>;
  const apps: ReturnType<typeof createApp>[] = [];

  async function mountRuntime() {
    let runtime!: ReturnType<typeof useSettingsRuntime>;
    const app = createApp(defineComponent({
      setup() {
        runtime = useSettingsRuntime({
          refreshShellSession: context.refreshSession,
          notify: { success: context.success, error: context.error, warning: context.warning },
        });
        return () => null;
      },
    })).use(pinia);
    apps.push(app);
    app.mount(document.createElement("div"));
    await vi.waitFor(() => expect(runtime.state.loading).toBe(false));
    return {
      runtime,
      unmount: () => {
        apps.splice(apps.indexOf(app), 1);
        app.unmount();
      },
    };
  }

  beforeEach(() => {
    vi.resetAllMocks();
    pinia = createPinia();
    context.route = reactive({ path: "/settings", fullPath: "/settings?section=accounts", query: { section: "accounts" } });
    context.settings.mockImplementation(() => Promise.resolve(settingsPayload()));
    context.detail.mockImplementation((query) => {
      const accountId = query.accountId || "7";
      return Promise.resolve({
        account: { id: accountId, name: `账号${accountId}`, platformKey: "douyin" },
        selectedAccountId: accountId,
      });
    });
    context.profile.mockImplementation((query) => Promise.resolve({
      workspaceId: query.workspaceId, accountId: query.accountId, identityVersion: 1, profileVersion: 1, schemaVersion: 3,
      profile: { positioning: "", constraints: {} },
    }));
    context.platforms.mockResolvedValue({
      records: [{ platformKey: "douyin", name: "抖音", catalogAvailable: true, status: "active", allowAddAccount: true }],
      totalCount: 1,
    });
    context.delete.mockResolvedValue({});
  });
  afterEach(() => { apps.splice(0).forEach((app) => app.unmount()); });

  it("原目标有效时删除真实账号、重读当前设置并刷新目录后返回账号列表", async () => {
    const { runtime } = await mountRuntime();
    context.detail.mockResolvedValue({
      account: { id: "8", name: "剩余账号", platformKey: "douyin" }, selectedAccountId: "8",
    });
    await runtime.deleteAccount("7");
    expect(context.delete).toHaveBeenCalledWith("7", "10");
    expect(runtime.state.payload?.selectedAccount?.id).toBe("8");
    expect(runtime.accountListRevision.value).toBe(1);
    expect(useAccountDirectoryStore(pinia).revision).toBe(1);
    expect(context.refreshSession).toHaveBeenCalledTimes(2);
    expect(context.success).toHaveBeenCalledWith("账号已删除");
    expect(context.replace).toHaveBeenCalledWith({ path: "/settings", query: { section: "accounts" } });
    expect(runtime.deletingAccountId.value).toBeNull();
  });

  it("等待删除时打开另一账号，迟到成功只刷新目录并保留新账号和草稿", async () => {
    const { runtime } = await mountRuntime();
    const deletion = deferred<object>();
    context.delete.mockReturnValueOnce(deletion.promise);
    const deleting = runtime.deleteAccount("7");
    context.route!.query = { section: "accounts", accountId: "8" };
    context.route!.fullPath = "/settings?section=accounts&accountId=8";
    await vi.waitFor(() => expect(runtime.accountForm.accountId).toBe("8"));
    await vi.waitFor(() => expect(runtime.editorPlatformLoading.value).toBe(false));
    runtime.accountForm.name = "新账号未保存的名称";
    const reads = context.settings.mock.calls.length;
    expect(context.platforms).toHaveBeenCalledOnce();
    deletion.resolve({});
    await deleting;
    expect(context.settings).toHaveBeenCalledTimes(reads);
    expect(runtime.state.payload?.selectedAccount?.id).toBe("8");
    expect(runtime.accountForm.name).toBe("新账号未保存的名称");
    expect(runtime.accountListRevision.value).toBe(1);
    expect(context.platforms).toHaveBeenCalledOnce();
    expect(runtime.editorPlatformLoading.value).toBe(false);
    expect(context.refreshSession).toHaveBeenCalledTimes(3);
    expect(context.success).not.toHaveBeenCalled();
    expect(context.replace).not.toHaveBeenCalled();
  });

  it("等待删除时切换设置页区域，不因共享后端加载key相同而跳回账号页", async () => {
    const { runtime } = await mountRuntime();
    const deletion = deferred<object>();
    context.delete.mockReturnValueOnce(deletion.promise);
    const deleting = runtime.deleteAccount("7");
    context.route!.query = { section: "models" };
    context.route!.fullPath = "/settings?section=models";
    await nextTick();
    deletion.resolve({});
    await deleting;
    expect(runtime.activeTab.value).toBe("models");
    expect(context.settings).toHaveBeenCalledOnce();
    expect(runtime.accountListRevision.value).toBe(1);
    expect(context.success).not.toHaveBeenCalled();
    expect(context.replace).not.toHaveBeenCalled();
  });

  it("删除后的设置刷新仍在等待时切换区域，不再覆盖新页面的表单或导航", async () => {
    const { runtime } = await mountRuntime();
    const refreshed = deferred<SettingsPayload>();
    context.settings.mockReturnValueOnce(refreshed.promise);
    const deleting = runtime.deleteAccount("7");
    await vi.waitFor(() => expect(context.settings).toHaveBeenCalledTimes(2));
    context.route!.query = { section: "models" };
    context.route!.fullPath = "/settings?section=models";
    await nextTick();
    runtime.identityForm.name = "新页面未保存的资料";
    refreshed.resolve({ ...settingsPayload(), user: { username: "旧请求的用户资料" } });
    await deleting;
    expect(runtime.identityForm.name).toBe("新页面未保存的资料");
    expect(context.refreshSession).toHaveBeenCalledTimes(2);
    expect(context.success).not.toHaveBeenCalled();
    expect(context.replace).not.toHaveBeenCalled();
  });

  it("旧runtime销毁后迟到成功仍失效刷新已重新打开的目录，不回写新runtime", async () => {
    const original = await mountRuntime();
    const deletion = deferred<object>();
    context.delete.mockReturnValueOnce(deletion.promise);
    const deleting = original.runtime.deleteAccount("7");
    original.unmount();
    const current = await mountRuntime();
    current.runtime.accountForm.name = "重新打开后的草稿";
    const reads = context.settings.mock.calls.length;
    deletion.resolve({});
    await deleting;
    expect(context.settings).toHaveBeenCalledTimes(reads);
    expect(current.runtime.accountForm.name).toBe("重新打开后的草稿");
    expect(current.runtime.accountListRevision.value).toBe(1);
    expect(context.refreshSession).toHaveBeenCalledTimes(3);
    expect(context.success).not.toHaveBeenCalled();
    expect(context.replace).not.toHaveBeenCalled();
  });

  it("同一路由切换空间后，旧删除使用原空间且不能刷新表单或导航", async () => {
    const { runtime } = await mountRuntime();
    const deletion = deferred<object>();
    context.delete.mockReturnValueOnce(deletion.promise);
    const deleting = runtime.deleteAccount("7");
    runtime.state.payload = { session: { activeWorkspaceId: "20" } };
    runtime.accountForm.name = "新空间的草稿";
    deletion.resolve({});
    await deleting;
    expect(context.delete).toHaveBeenCalledWith("7", "10");
    expect(runtime.workspaceId.value).toBe("20");
    expect(runtime.accountForm.name).toBe("新空间的草稿");
    expect(context.settings).toHaveBeenCalledOnce();
    expect(context.refreshSession).toHaveBeenCalledTimes(2);
    expect(context.success).not.toHaveBeenCalled();
    expect(context.replace).not.toHaveBeenCalled();
  });

  it("删除后的壳层刷新仍在等待时打开新账号，不重读旧表单或跳回列表", async () => {
    const { runtime } = await mountRuntime();
    const session = deferred<void>();
    context.refreshSession.mockReturnValueOnce(session.promise);
    const deleting = runtime.deleteAccount("7");
    await vi.waitFor(() => expect(context.refreshSession).toHaveBeenCalledTimes(2));
    context.route!.query = { section: "accounts", accountId: "8" };
    context.route!.fullPath = "/settings?section=accounts&accountId=8";
    await vi.waitFor(() => expect(runtime.accountForm.accountId).toBe("8"));
    runtime.accountForm.name = "壳层等待期间的新账号草稿";
    const reads = context.settings.mock.calls.length;
    session.resolve();
    await deleting;
    expect(context.settings).toHaveBeenCalledTimes(reads);
    expect(runtime.accountForm.name).toBe("壳层等待期间的新账号草稿");
    expect(context.refreshSession).toHaveBeenCalledTimes(3);
    expect(context.success).not.toHaveBeenCalled();
    expect(context.replace).not.toHaveBeenCalled();
  });

  it("删除失败不刷新目录，离开原目标后不显示旧操作的错误", async () => {
    const { runtime } = await mountRuntime();
    const deletion = deferred<object>();
    context.delete.mockReturnValueOnce(deletion.promise);
    const deleting = runtime.deleteAccount("7");
    context.route!.path = "/ideas";
    context.route!.fullPath = "/ideas";
    deletion.reject(new Error("旧目标删除失败"));
    await deleting;
    expect(runtime.accountListRevision.value).toBe(0);
    expect(context.error).not.toHaveBeenCalled();
    expect(context.replace).not.toHaveBeenCalled();
  });
});
