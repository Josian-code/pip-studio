// @vitest-environment jsdom
import { effectScope, nextTick, ref } from "vue";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { useAccountDirectoryActions } from "./useAccountDirectoryActions";
import type { PlatformAccountSummary } from "../../api";

const api = vi.hoisted(() => ({ identity: vi.fn(), defaults: vi.fn(), delete: vi.fn(), changed: vi.fn() }));
vi.mock("../../api", () => ({
  getPlatformAccountIdentity: api.identity, saveWorkspaceDefaultAccount: api.defaults, deletePlatformAccountRecord: api.delete,
}));
const account = { id: "7", workspaceId: "1", name: "我的账号", platformKey: "douyin", platformName: "抖音" } as PlatformAccountSummary;
function deferred<T>() { let resolve!: (value: T) => void; const promise = new Promise<T>((done) => { resolve = done; }); return { resolve, promise }; }

describe("explicit Workspace default account actions", () => {
  let scope: ReturnType<typeof effectScope>;
  let runtime: ReturnType<typeof useAccountDirectoryActions>;
  const workspaceId = ref("1"), canManage = ref(true);
  beforeEach(() => {
    vi.clearAllMocks(); workspaceId.value = "1"; canManage.value = true;
    api.identity.mockResolvedValue({ id: "7", workspaceId: "1", version: "9007199254740993", workspaceDefault: true });
    api.defaults.mockResolvedValue({}); api.delete.mockResolvedValue({});
    scope = effectScope();
    runtime = scope.run(() => useAccountDirectoryActions({ workspaceId: () => workspaceId.value, defaultAccountId: () => "9",
      canManage: () => canManage.value, onChanged: api.changed }))!;
  });
  afterEach(() => scope.stop());
  it("performs no default writes on reading or opening and sends the reviewed default CAS only after confirmation", async () => {
    runtime.openDefault(account);
    expect(api.defaults).not.toHaveBeenCalled();
    expect(api.delete).not.toHaveBeenCalled();
    await runtime.confirmDefault();
    expect(api.defaults).toHaveBeenCalledWith({ workspaceId: "1", accountId: "7", expectedDefaultAccountId: "9" });
    expect(api.changed).toHaveBeenCalledOnce();
  });
  it("clears a default explicitly and preserves the confirmation on a conflict", async () => {
    runtime.openDefault(null);
    api.defaults.mockRejectedValue(new Error("空间默认已修改，请重新核对"));
    expect(await runtime.confirmDefault()).toBe(false);
    expect(api.defaults).toHaveBeenCalledWith({ workspaceId: "1", accountId: null, expectedDefaultAccountId: "9" });
    expect(runtime.pendingDefault.value).not.toBeNull();
    expect(api.changed).not.toHaveBeenCalled();
  });
  it("deletes with a chosen replacement in the same request using string CAS", async () => {
    runtime.openDelete(account);
    await vi.waitFor(() => expect(runtime.pendingDelete.value?.identity).not.toBeNull());
    runtime.replacementDefaultAccountId.value = "11";
    await runtime.confirmDelete();
    expect(api.delete).toHaveBeenCalledWith({ workspaceId: "1", accountId: "7", expectedVersion: "9007199254740993", replacementDefaultAccountId: "11" });
    expect(api.defaults).not.toHaveBeenCalled();
  });
  it("uses null to clear the deleted default rather than auto-selecting another account", async () => {
    runtime.openDelete(account);
    await vi.waitFor(() => expect(runtime.pendingDelete.value?.identity).not.toBeNull());
    await runtime.confirmDelete();
    expect(api.delete.mock.calls[0]?.[0].replacementDefaultAccountId).toBeNull();
  });
  it("does not carry delete confirmation or callbacks into another workspace", async () => {
    runtime.openDelete(account);
    await vi.waitFor(() => expect(runtime.pendingDelete.value?.identity).not.toBeNull());
    const pending = deferred<unknown>();
    api.delete.mockReturnValue(pending.promise);
    const deleting = runtime.confirmDelete();
    workspaceId.value = "2";
    await vi.waitFor(() => expect(runtime.pendingDelete.value).toBeNull());
    pending.resolve({});
    expect(await deleting).toBe(false);
    expect(api.changed).not.toHaveBeenCalled();
  });
  it("blocks management actions when only account read is available", async () => {
    canManage.value = false;
    runtime.openDefault(account); runtime.openDelete(account);
    await runtime.confirmDefault(); await runtime.confirmDelete();
    expect(api.identity).not.toHaveBeenCalled(); expect(api.defaults).not.toHaveBeenCalled(); expect(api.delete).not.toHaveBeenCalled();
  });
  it("rejects a confirmation as soon as the workspace changes before the watcher runs", async () => {
    runtime.openDefault(account);
    workspaceId.value = "2";
    expect(await runtime.confirmDefault()).toBe(false);
    expect(api.defaults).not.toHaveBeenCalled();
    workspaceId.value = "1";
    await nextTick();
    runtime.openDelete(account);
    await vi.waitFor(() => expect(runtime.pendingDelete.value?.identity).not.toBeNull());
    workspaceId.value = "2";
    expect(await runtime.confirmDelete()).toBe(false);
    expect(api.delete).not.toHaveBeenCalled();
  });
  it("does not open a default or delete action for a row from a different workspace", () => {
    const other = { ...account, workspaceId: "2" };
    runtime.openDefault(other);
    runtime.openDelete(other);
    expect(runtime.pendingDefault.value).toBeNull();
    expect(runtime.pendingDelete.value).toBeNull();
    expect(api.identity).not.toHaveBeenCalled();
  });
});
