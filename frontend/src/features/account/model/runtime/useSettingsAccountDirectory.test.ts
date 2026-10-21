import { effectScope, nextTick, reactive } from "vue";
import { afterEach, describe, expect, it, vi } from "vitest";
import { useSettingsAccountDirectory } from "./useSettingsAccountDirectory";
import type { PlatformAccountSummary } from "../../api";

const api = vi.hoisted(() => ({ pagePlatformAccounts: vi.fn() }));
vi.mock("../../api", () => api);
const scopes: ReturnType<typeof effectScope>[] = [];
function scope() { const value = effectScope(); scopes.push(value); return value; }
function account(id: string): PlatformAccountSummary {
  return { id, workspaceId: "10", platformKey: "vendor.code", platformName: "代码平台", catalogAvailable: true,
    name: id, externalIdentityHint: "", authStatus: "unconfigured", active: false, topicPreview: [], topicCount: 0,
    audienceSummary: "", writingStyleSummary: "", configuredProfileDimensions: 0, profileDimensionCount: 3, defaultTheme: "" };
}
function deferred<T>() {
  let resolve!: (value: T) => void;
  const promise = new Promise<T>((complete) => { resolve = complete; });
  return { promise, resolve };
}
async function flush() { await Promise.resolve(); await Promise.resolve(); await nextTick(); }
function target() { return reactive({ workspaceId: "10", platformKey: "vendor.code", visible: true, revision: 0 }); }
afterEach(() => { scopes.forEach((value) => value.stop()); scopes.length = 0; vi.useRealTimers(); vi.resetAllMocks(); });

describe("设置页账号目录", () => {
  it("searches immediately on submit without repeating the debounced request", async () => {
    vi.useFakeTimers();
    api.pagePlatformAccounts.mockResolvedValue({ records: [account("one")], totalCount: 1 });
    const context = target();
    const runtime = scope().run(() => useSettingsAccountDirectory(() => context))!;
    await flush();
    runtime.query.value = "one";
    runtime.search();
    await flush();
    expect(api.pagePlatformAccounts).toHaveBeenLastCalledWith(expect.objectContaining({ query: "one", page: 1 }), expect.any(AbortSignal));
    await vi.advanceTimersByTimeAsync(300);
    expect(api.pagePlatformAccounts).toHaveBeenCalledTimes(2);
  });
  it("recognizes an empty workspace from the unfiltered page without another request", async () => {
    api.pagePlatformAccounts.mockResolvedValue({ records: [], totalCount: 0 });
    const context = { ...target(), platformKey: "all" };
    const runtime = scope().run(() => useSettingsAccountDirectory(() => context))!;
    expect(runtime.workspaceHasAccounts.value).toBeNull();
    await flush();
    expect(runtime.workspaceHasAccounts.value).toBe(false);
    expect(api.pagePlatformAccounts).toHaveBeenCalledTimes(1);
  });

  it.each([0, 8])("checks the whole workspace when a platform has no accounts (workspace count %i)", async (count) => {
    api.pagePlatformAccounts.mockResolvedValueOnce({ records: [], totalCount: 0 })
      .mockResolvedValueOnce({ records: count ? [account("another-platform")] : [], totalCount: count });
    const context = target();
    const runtime = scope().run(() => useSettingsAccountDirectory(() => context))!;
    await flush();
    expect(runtime.workspaceHasAccounts.value).toBe(count > 0);
    expect(runtime.totalCount.value).toBe(0);
    expect(runtime.records.value).toEqual([]);
    expect(api.pagePlatformAccounts).toHaveBeenLastCalledWith({ workspaceId: "10", page: 1, size: 1 }, expect.any(AbortSignal));
  });

  it("keeps account mode for an empty search and refreshes after the last account is removed", async () => {
    vi.useFakeTimers();
    api.pagePlatformAccounts.mockResolvedValueOnce({ records: [account("one")], totalCount: 1 })
      .mockResolvedValueOnce({ records: [], totalCount: 0 })
      .mockResolvedValueOnce({ records: [account("one")], totalCount: 1 });
    const context = reactive({ ...target(), platformKey: "all" });
    const runtime = scope().run(() => useSettingsAccountDirectory(() => context))!;
    await flush();
    runtime.query.value = "无匹配";
    expect(runtime.workspaceHasAccounts.value).toBe(true);
    await vi.advanceTimersByTimeAsync(300);
    expect(runtime.totalCount.value).toBe(0);
    expect(runtime.workspaceHasAccounts.value).toBe(true);
    api.pagePlatformAccounts.mockResolvedValue({ records: [], totalCount: 0 });
    context.revision++;
    await flush();
    expect(runtime.workspaceHasAccounts.value).toBe(false);
  });

  it("does not show onboarding when the workspace existence check fails", async () => {
    api.pagePlatformAccounts.mockResolvedValueOnce({ records: [], totalCount: 0 })
      .mockRejectedValueOnce(new Error("空间账号读取失败"));
    const runtime = scope().run(() => useSettingsAccountDirectory(() => target()))!;
    await flush();
    expect(runtime.workspaceHasAccounts.value).toBeNull();
    expect(runtime.error.value).toBe("空间账号读取失败");
    expect(runtime.loading.value).toBe(false);
  });

  it("ignores a late workspace existence check after switching workspace", async () => {
    const oldCount = deferred<{ records: PlatformAccountSummary[]; totalCount: number }>();
    api.pagePlatformAccounts.mockResolvedValueOnce({ records: [], totalCount: 0 })
      .mockReturnValueOnce(oldCount.promise)
      .mockResolvedValueOnce({ records: [account("new-space")], totalCount: 1 });
    const context = target();
    const runtime = scope().run(() => useSettingsAccountDirectory(() => context))!;
    await flush();
    const oldSignal = api.pagePlatformAccounts.mock.calls[1]![1] as AbortSignal;
    context.workspaceId = "20";
    await flush();
    expect(oldSignal.aborted).toBe(true);
    oldCount.resolve({ records: [], totalCount: 0 });
    await flush();
    expect(runtime.workspaceHasAccounts.value).toBe(true);
    expect(runtime.records.value[0]?.id).toBe("new-space");
  });

  it("sends filters to database paging and resets the page before a new search", async () => {
    vi.useFakeTimers();
    api.pagePlatformAccounts.mockResolvedValue({ records: [account("one")], totalCount: 100 });
    const context = target();
    const runtime = scope().run(() => useSettingsAccountDirectory(() => context))!;
    await flush(); runtime.goTo(3); await flush();
    runtime.filters.domain = "自定义领域";
    runtime.filters.audience = "开发者";
    runtime.filters.authStatus = "expired";
    expect(runtime.page.value).toBe(1);
    await vi.advanceTimersByTimeAsync(300);
    expect(api.pagePlatformAccounts).toHaveBeenLastCalledWith(expect.objectContaining({
      page: 1, domain: "自定义领域", audience: "开发者", authStatus: "expired",
    }), expect.any(AbortSignal));
    runtime.clearFilters(); await vi.advanceTimersByTimeAsync(300);
    expect(api.pagePlatformAccounts).toHaveBeenLastCalledWith(expect.objectContaining({
      domain: "", audience: "", authStatus: "",
    }), expect.any(AbortSignal));
  });
  it("clears old workspace records immediately and ignores a late old response", async () => {
    const old = deferred<{ records: PlatformAccountSummary[]; totalCount: number }>();
    const current = deferred<{ records: PlatformAccountSummary[]; totalCount: number }>();
    api.pagePlatformAccounts.mockResolvedValueOnce({ records: [account("loaded")], totalCount: 1 })
      .mockReturnValueOnce(old.promise).mockReturnValueOnce(current.promise);
    const context = target();
    const runtime = scope().run(() => useSettingsAccountDirectory(() => context))!;
    await flush(); expect(runtime.records.value[0]?.id).toBe("loaded");
    void runtime.load();
    const oldSignal = api.pagePlatformAccounts.mock.calls[1]![1] as AbortSignal;
    context.workspaceId = "20";
    expect(runtime.records.value).toEqual([]); expect(runtime.totalCount.value).toBe(0);
    expect(oldSignal.aborted).toBe(true);
    current.resolve({ records: [account("current")], totalCount: 1 }); await flush();
    old.resolve({ records: [account("old")], totalCount: 1 }); await flush();
    expect(runtime.records.value[0]?.id).toBe("current");
    expect(api.pagePlatformAccounts).toHaveBeenLastCalledWith(expect.objectContaining({ workspaceId: "20", platformKey: "vendor.code", size: 20 }), expect.any(AbortSignal));
  });

  it("invalidates an old search request before the debounce period elapses", async () => {
    vi.useFakeTimers();
    const old = deferred<{ records: PlatformAccountSummary[]; totalCount: number }>();
    api.pagePlatformAccounts.mockReturnValueOnce(old.promise)
      .mockResolvedValue({ records: [account("match")], totalCount: 1 });
    const context = target();
    const runtime = scope().run(() => useSettingsAccountDirectory(() => context))!;
    const oldSignal = api.pagePlatformAccounts.mock.calls[0]![1] as AbortSignal;
    runtime.query.value = "新的搜索";
    expect(oldSignal.aborted).toBe(true);
    expect(runtime.loading.value).toBe(true);
    old.resolve({ records: [account("stale")], totalCount: 4 }); await flush();
    expect(runtime.records.value).toEqual([]);
    await vi.advanceTimersByTimeAsync(300); await flush();
    expect(runtime.records.value[0]?.id).toBe("match");
    expect(api.pagePlatformAccounts).toHaveBeenLastCalledWith(expect.objectContaining({ query: "新的搜索", page: 1 }), expect.any(AbortSignal));
    runtime.query.value = "下一次";
    context.visible = false;
    await vi.advanceTimersByTimeAsync(300);
    expect(api.pagePlatformAccounts).toHaveBeenCalledTimes(2);
    expect(runtime.records.value).toEqual([]);
  });

  it("retries failures and does not restart reads after disposal", async () => {
    api.pagePlatformAccounts.mockRejectedValueOnce(new Error("列表读取失败"))
      .mockResolvedValue({ records: [account("restored")], totalCount: 1 });
    const owner = scope();
    const context = target();
    const runtime = owner.run(() => useSettingsAccountDirectory(() => context))!;
    await flush(); expect(runtime.error.value).toBe("列表读取失败");
    await runtime.load();
    expect(runtime.records.value[0]?.id).toBe("restored"); expect(runtime.error.value).toBe("");
    owner.stop(); await runtime.load();
    expect(api.pagePlatformAccounts).toHaveBeenCalledTimes(2);
  });

  it("jumps directly to the final available page when records are removed", async () => {
    api.pagePlatformAccounts.mockResolvedValueOnce({ records: [account("first")], totalCount: 100 })
      .mockResolvedValueOnce({ records: [], totalCount: 21 })
      .mockResolvedValueOnce({ records: [account("last")], totalCount: 21 });
    const context = target();
    const runtime = scope().run(() => useSettingsAccountDirectory(() => context))!;
    await flush(); runtime.goTo(5); await flush(); await flush();
    expect(runtime.page.value).toBe(2); expect(runtime.records.value[0]?.id).toBe("last");
    expect(api.pagePlatformAccounts).toHaveBeenCalledTimes(3);
    runtime.goTo(0); runtime.goTo(3);
    expect(api.pagePlatformAccounts).toHaveBeenCalledTimes(3);
  });
});
