import { effectScope, nextTick, reactive } from "vue";
import { afterEach, describe, expect, it, vi } from "vitest";
import { useAccountPlatformPicker } from "./useAccountPlatformPicker";
import { useWorkspacePlatformContext } from "./useWorkspacePlatformContext";
import { accountPlatformKey, platformAccountAddBlocker, platformDirectoryEntry } from "../../lib/platformDirectory";
import type { WorkspacePlatformSummary } from "../../api/account-directory.api";

const api = vi.hoisted(() => ({ pageWorkspacePlatforms: vi.fn(), pagePlatformAccounts: vi.fn() }));
vi.mock("../../api/account-directory.api", () => api);

function platform(platformKey: string, fields: Partial<WorkspacePlatformSummary> = {}): WorkspacePlatformSummary {
  return { platformKey, name: `名称 ${platformKey}`, catalogAvailable: true, status: "active", accountCount: 3,
    allowAddAccount: true, allowPrepare: false, allowSubmit: false, ...fields };
}
function deferred<T>() {
  let resolve!: (value: T) => void;
  const promise = new Promise<T>((complete) => { resolve = complete; });
  return { promise, resolve };
}
async function flush() { await Promise.resolve(); await Promise.resolve(); await nextTick(); }
const scopes: ReturnType<typeof effectScope>[] = [];
function scope() { const value = effectScope(); scopes.push(value); return value; }
afterEach(() => { scopes.forEach((value) => value.stop()); scopes.length = 0; vi.useRealTimers(); vi.resetAllMocks(); });

describe("统一平台目录", () => {
  it("appends scroll batches, preserves existing entries after failure, and retries the same page", async () => {
    api.pageWorkspacePlatforms.mockResolvedValueOnce({ records: [platform("first")], totalCount: 41 })
      .mockRejectedValueOnce(new Error("网络暂不可用"))
      .mockResolvedValueOnce({ records: [platform("first"), platform("second")], totalCount: 41 })
      .mockResolvedValueOnce({ records: [platform("last")], totalCount: 41 });
    const runtime = scope().run(() => useAccountPlatformPicker(() => ({ workspaceId: "10", visible: true, onlyMine: false })))!;
    await flush();
    await runtime.loadMore();
    expect(runtime.page.value).toBe(1);
    expect(runtime.records.value.map((item) => item.platformKey)).toEqual(["first"]);
    expect(runtime.error.value).toBe("网络暂不可用");
    await runtime.loadMore();
    expect(api.pageWorkspacePlatforms).toHaveBeenLastCalledWith(expect.objectContaining({ page: 2 }), expect.any(AbortSignal));
    expect(runtime.records.value.map((item) => item.platformKey)).toEqual(["first", "second"]);
    expect(runtime.error.value).toBe("");
    await runtime.loadMore();
    expect(runtime.records.value.map((item) => item.platformKey)).toEqual(["first", "second", "last"]);
    expect(runtime.hasMore.value).toBe(false);
  });

  it("loads server-only platforms in physical pages without depending on the brand list", async () => {
    api.pageWorkspacePlatforms.mockResolvedValueOnce({ records: [platform("new_platform")], totalCount: 41 })
      .mockResolvedValueOnce({ records: [platform("page_two")], totalCount: 41 });
    const runtime = scope().run(() => useAccountPlatformPicker(() => ({ workspaceId: "10", visible: true, onlyMine: false, status: "active" })))!;
    await flush();
    expect(api.pageWorkspacePlatforms).toHaveBeenCalledWith(expect.objectContaining({ workspaceId: "10", onlyMine: false, status: "active", size: 20, page: 1 }), expect.any(AbortSignal));
    expect(runtime.records.value[0]?.platformKey).toBe("new_platform");
    expect(platformDirectoryEntry(runtime.records.value[0]!).label).toBe("名称 new_platform");
    runtime.goTo(2); await flush();
    expect(runtime.records.value[0]?.platformKey).toBe("page_two");
    expect(api.pageWorkspacePlatforms).toHaveBeenCalledTimes(2);
  });

  it("keeps disabled and missing catalog entries for existing accounts and uses a bounded count query", async () => {
    api.pageWorkspacePlatforms.mockResolvedValue({ records: [platform("disabled", { status: "disabled" }), platform("legacy", { catalogAvailable: false, status: null })], totalCount: 2 });
    api.pagePlatformAccounts.mockResolvedValue({ records: [], totalCount: 9999 });
    const runtime = scope().run(() => useAccountPlatformPicker(() => ({ workspaceId: "10", visible: true, onlyMine: true, includeAccountCount: true })))!;
    await flush();
    expect(runtime.records.value.map((value) => value.platformKey)).toEqual(["disabled", "legacy"]);
    expect(runtime.accountCount.value).toBe(9999);
    expect(api.pagePlatformAccounts).toHaveBeenCalledWith({ workspaceId: "10", page: 1, size: 1 }, expect.any(AbortSignal));
    expect(platformAccountAddBlocker(runtime.records.value[0]!)).toContain("已停用");
    expect(platformAccountAddBlocker(runtime.records.value[1]!)).toContain("目录暂不可用");
  });

  it("keeps a successful directory available when its optional count query fails", async () => {
    api.pageWorkspacePlatforms.mockResolvedValue({ records: [platform("new_platform")], totalCount: 1 });
    api.pagePlatformAccounts.mockRejectedValue(new Error("总数暂不可用"));
    const runtime = scope().run(() => useAccountPlatformPicker(() => ({ workspaceId: "10", visible: true, onlyMine: true, includeAccountCount: true })))!;
    await flush();
    expect(runtime.records.value[0]?.platformKey).toBe("new_platform");
    expect(runtime.accountCount.value).toBeNull();
    expect(runtime.error.value).toBe("");
  });

  it("does not wait for a slow count query before rendering the directory", async () => {
    const count = deferred<{ records: never[]; totalCount: number }>();
    api.pageWorkspacePlatforms.mockResolvedValue({ records: [platform("current")], totalCount: 1 });
    api.pagePlatformAccounts.mockReturnValue(count.promise);
    const runtime = scope().run(() => useAccountPlatformPicker(() => ({ workspaceId: "10", visible: true, onlyMine: true, includeAccountCount: true })))!;
    await flush();
    expect(runtime.records.value[0]?.platformKey).toBe("current");
    expect(runtime.loading.value).toBe(false);
    count.resolve({ records: [], totalCount: 400 }); await flush();
    expect(runtime.accountCount.value).toBe(400);
  });

  it("cancels old workspace reads and ignores responses even if the transport does not honor abort", async () => {
    const first = deferred<{ records: WorkspacePlatformSummary[]; totalCount: number }>();
    const second = deferred<{ records: WorkspacePlatformSummary[]; totalCount: number }>();
    api.pageWorkspacePlatforms.mockReturnValueOnce(first.promise).mockReturnValueOnce(second.promise);
    const target = reactive({ workspaceId: "10", visible: true, onlyMine: false });
    const runtime = scope().run(() => useAccountPlatformPicker(() => target))!;
    const firstSignal = api.pageWorkspacePlatforms.mock.calls[0]![1] as AbortSignal;
    target.workspaceId = "20";
    expect(firstSignal.aborted).toBe(true);
    second.resolve({ records: [platform("current")], totalCount: 1 }); await flush();
    first.resolve({ records: [platform("old")], totalCount: 1 }); await flush();
    expect(runtime.records.value[0]?.platformKey).toBe("current");
    expect(runtime.loading.value).toBe(false);
  });

  it("searches the server after debounce and cancels its request on close", async () => {
    vi.useFakeTimers();
    api.pageWorkspacePlatforms.mockResolvedValue({ records: [], totalCount: 0 });
    const target = reactive({ workspaceId: "10", visible: true, onlyMine: false });
    const runtime = scope().run(() => useAccountPlatformPicker(() => target))!;
    await flush();
    runtime.query.value = "new";
    expect(runtime.loading.value).toBe(true);
    expect(api.pageWorkspacePlatforms).toHaveBeenCalledTimes(1);
    await vi.advanceTimersByTimeAsync(300);
    expect(api.pageWorkspacePlatforms).toHaveBeenLastCalledWith(expect.objectContaining({ query: "new", page: 1 }), expect.any(AbortSignal));
    const signal = api.pageWorkspacePlatforms.mock.calls[1]![1] as AbortSignal;
    target.visible = false;
    expect(signal.aborted).toBe(true);
    expect(runtime.records.value).toEqual([]);
  });
});

describe("平台精确上下文", () => {
  it("resolves the exact current platform and rejects an unrelated result", async () => {
    api.pageWorkspacePlatforms.mockResolvedValue({ records: [platform("similar_name")], totalCount: 1 });
    const runtime = scope().run(() => useWorkspacePlatformContext(() => ({ workspaceId: "10", platformKey: "target", visible: true })))!;
    await flush();
    expect(api.pageWorkspacePlatforms).toHaveBeenCalledWith({ workspaceId: "10", platformKey: "target", onlyMine: false, page: 1, size: 1 }, expect.any(AbortSignal));
    expect(runtime.platform.value).toBeNull();
  });

  it("clears the old name immediately and prevents stale labels after switching targets", async () => {
    const first = deferred<{ records: WorkspacePlatformSummary[]; totalCount: number }>();
    const second = deferred<{ records: WorkspacePlatformSummary[]; totalCount: number }>();
    api.pageWorkspacePlatforms.mockReturnValueOnce(first.promise).mockReturnValueOnce(second.promise);
    const target = reactive({ workspaceId: "10", platformKey: "first", visible: true });
    const runtime = scope().run(() => useWorkspacePlatformContext(() => target))!;
    const firstSignal = api.pageWorkspacePlatforms.mock.calls[0]![1] as AbortSignal;
    target.platformKey = "second";
    expect(runtime.platform.value).toBeNull(); expect(firstSignal.aborted).toBe(true);
    second.resolve({ records: [platform("second", { name: "新平台" })], totalCount: 1 }); await flush();
    first.resolve({ records: [platform("first", { name: "旧平台" })], totalCount: 1 }); await flush();
    expect(runtime.platform.value?.name).toBe("新平台");
  });

  it("can retry a failed name lookup without changing its exact target", async () => {
    api.pageWorkspacePlatforms.mockRejectedValueOnce(new Error("读取目录失败"))
      .mockResolvedValue({ records: [platform("target", { name: "恢复的平台名称" })], totalCount: 1 });
    const target = reactive({ workspaceId: "10", platformKey: "target", visible: true, revision: 0 });
    const runtime = scope().run(() => useWorkspacePlatformContext(() => target))!;
    await flush(); expect(runtime.error.value).toBe("读取目录失败");
    await runtime.load();
    expect(runtime.platform.value?.name).toBe("恢复的平台名称");
    expect(runtime.error.value).toBe("");
    target.revision += 1; await flush();
    expect(api.pageWorkspacePlatforms).toHaveBeenCalledTimes(3);
    expect(api.pageWorkspacePlatforms).toHaveBeenLastCalledWith(expect.objectContaining({ workspaceId: "10", platformKey: "target", size: 1 }), expect.any(AbortSignal));
  });

  it("converts existing WeChat route aliases without rewriting other platform keys", () => {
    expect(accountPlatformKey("wechat-official")).toBe("wechat_mp");
    expect(accountPlatformKey("vendor.protocol")).toBe("vendor.protocol");
  });
});
