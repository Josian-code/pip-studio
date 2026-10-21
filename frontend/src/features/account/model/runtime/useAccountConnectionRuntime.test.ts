// @vitest-environment jsdom
import { effectScope, ref } from "vue";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { useAccountConnectionRuntime } from "./useAccountConnectionRuntime";
import type { AccountConnectionProductDescription } from "../../api";

const productDescription: AccountConnectionProductDescription = {
  displayName: "实际部署的账号凭据", description: "检查此账号的凭据。",
  identityLabel: "账号身份", secretLabel: "访问凭据", supportedOperations: ["verify", "refresh", "disconnect"],
  verificationMeaning: "凭据检查通过不表示已经取得投稿权限。", disconnectMeaning: "仅在本系统断开连接。",
};

const mocks = vi.hoisted(() => ({
  state: vi.fn(), options: vi.fn(), prepare: vi.fn(), execute: vi.fn(), recover: vi.fn(),
  command: vi.fn(), confirm: vi.fn(), cancel: vi.fn(), job: vi.fn(),
  storage: new Map<string, string>(),
  poll: undefined as (() => Promise<void>) | undefined,
}));
vi.mock("@vueuse/core", () => ({
  useTimeoutPoll: (poll: () => Promise<void>) => {
    mocks.poll = poll;
    return { pause: vi.fn(), resume: vi.fn() };
  },
}));
vi.mock("@/shared/lib/storage", () => ({
  scopedStudioStorageKey: () => "original-connection",
  getStudioSessionStorageItem: (key: string) => mocks.storage.get(key) || null,
  setStudioSessionStorageItem: (key: string, value: string) => mocks.storage.set(key, value),
  removeStudioSessionStorageItem: (key: string) => mocks.storage.delete(key),
}));
vi.mock("@/features/execution", () => ({ getJobDetail: mocks.job }));
vi.mock("@/features/execution/command", () => ({
  buildCommandIdempotencyKey: () => "account:original-key",
  getCommandDetail: mocks.command, confirmCommand: mocks.confirm, cancelCommand: mocks.cancel,
}));
vi.mock("../../api", () => ({
  getAccountConnectionState: mocks.state, getAccountConnectionOptions: mocks.options,
  prepareAccountConnection: mocks.prepare, executeAccountConnection: mocks.execute,
  recoverAccountConnection: mocks.recover,
  recoverAccountCredential: vi.fn(), prepareAccountCredential: vi.fn(), executeAccountCredential: vi.fn(),
  prepareCredentialMaintenance: vi.fn(), executeCredentialMaintenance: vi.fn(),
}));

describe("original account connection intent", () => {
  let scope: ReturnType<typeof effectScope>;
  let runtime: ReturnType<typeof useAccountConnectionRuntime>;
  const parametersManaged = ref(false);
  const query = { workspaceId: "1", accountId: "2" };
  const action = { commandId: "3", accountId: "2", operation: "verify", status: "awaitingConfirmation", jobId: null, target: null };

  beforeEach(async () => {
    vi.clearAllMocks();
    parametersManaged.value = false;
    mocks.storage.clear();
    mocks.state.mockResolvedValue({
      account: { id: "2", workspaceId: "1", platformKey: "wechat_mp", externalAccountId: "fixture",
        identityVersion: 1, authVersion: 1, credentialConfigured: true, authStatus: "configured" },
      credential: { credentialVersion: "1", canReadEncrypted: true },
      connectionSupported: true, manualSecretSupported: true, bindingSelectionRequired: false,
      productDescription,
    });
    mocks.options.mockResolvedValue({ records: [], totalCount: 0 });
    mocks.prepare.mockResolvedValue(action);
    mocks.command.mockResolvedValue({ command: { commandId: "3", status: "awaitingConfirmation" }, jobs: [] });
    mocks.recover.mockResolvedValue({ observed: true, connection: action });
    mocks.cancel.mockResolvedValue({ command: { commandId: "3", status: "canceled" } });
    scope = effectScope();
    runtime = scope.run(() => useAccountConnectionRuntime({ target: () => query, disabled: () => false,
      reportedIdentity: () => "fixture", parametersManaged: () => parametersManaged.value }))!;
    await runtime.reload();
  });
  afterEach(() => scope.stop());

  it("uses deployed product metadata even when the strategy key contains misleading words", async () => {
    mocks.options.mockResolvedValue({ records: [{ sceneKey: "fixture.article", sceneName: "技术文章草稿", ruleBundleId: "7", ruleHash: "hash",
      connectionStrategyKey: "oauth_client_token", protocolKey: "fixture", bindingHash: "binding",
      manualSecretSupported: true, available: true, blockers: [], productDescription }], totalCount: 1 });
    await runtime.loadOptions(true);
    expect(runtime.optionGroups.value).toEqual([{ value: "fixture.article", label: `${productDescription.displayName} · 技术文章草稿` }]);
    runtime.selectedSceneKey.value = "fixture.article";
    expect(runtime.productDescription.value?.identityLabel).toBe("账号身份");
    expect(runtime.productDescription.value?.secretLabel).toBe("访问凭据");
    expect(runtime.canProbe.value).toBe(true);
  });

  it("does not infer authorization actions for a platform without a deployed strategy", async () => {
    mocks.state.mockResolvedValue({ account: { platformKey: "fixture", externalAccountId: "fixture", authStatus: "unconfigured",
      credentialConfigured: false }, credential: { canReadEncrypted: false }, connectionSupported: false,
      manualSecretSupported: false, bindingSelectionRequired: true, productDescription: null });
    await runtime.reload();
    expect(runtime.connectionAvailable.value).toBe(false);
    expect(runtime.selectionNeeded.value).toBe(false);
    expect(runtime.canReplace.value).toBe(false);
    expect(runtime.canProbe.value).toBe(false);
    await runtime.begin("verify");
    expect(mocks.prepare).not.toHaveBeenCalled();
  });

  it("refuses an undeclared operation while keeping the actual verify action available", async () => {
    mocks.state.mockResolvedValue({ account: { externalAccountId: "fixture", authStatus: "configured", credentialConfigured: true },
      credential: { canReadEncrypted: true }, connectionSupported: true, manualSecretSupported: true,
      bindingSelectionRequired: false, verifiedAt: "2026-10-08T01:00:00Z",
      productDescription: { ...productDescription, supportedOperations: ["verify"] } });
    await runtime.reload();
    expect(runtime.probeOperation.value).toBe("verify");
    await runtime.begin("refresh");
    expect(mocks.prepare).not.toHaveBeenCalled();
  });

  it("does not show an empty selection or fall back around an unavailable configured binding", async () => {
    mocks.options.mockResolvedValue({ records: [{ sceneKey: "fixture.article", sceneName: "技术文章草稿", protocolKey: "fixture",
      available: false, productDescription: null, blockers: ["protocol_binding_invalid"] }], totalCount: 1 });
    await runtime.loadOptions(true);
    expect(runtime.selectionNeeded.value).toBe(true);
    expect(runtime.showSelection.value).toBe(false);
    expect(runtime.canProbe.value).toBe(false);
    expect(runtime.canReplace.value).toBe(false);
  });
  it("checks the saved method without asking an ordinary user to choose a scene again", async () => {
    parametersManaged.value = true;
    mocks.options.mockResolvedValue({ records: [
      { sceneKey: "fixture.article", sceneName: "技术文章", ruleBundleId: "7", ruleHash: "hash-a",
        protocolKey: "fixture", bindingHash: "a", available: true, productDescription },
      { sceneKey: "fixture.image", sceneName: "图片", ruleBundleId: "8", ruleHash: "hash-b",
        protocolKey: "fixture", bindingHash: "b", available: true, productDescription },
    ], totalCount: 2 });
    await runtime.reload();
    expect(runtime.selectionNeeded.value).toBe(false);
    expect(runtime.showSelection.value).toBe(false);
    expect(runtime.canProbe.value).toBe(true);
    await runtime.begin("verify");
    expect(mocks.prepare.mock.calls[0]?.[0]).toMatchObject({ workspaceId: "1", accountId: "2", operation: "verify" });
    expect(mocks.prepare.mock.calls[0]?.[0]).not.toHaveProperty("sceneKey");
    expect(mocks.prepare.mock.calls[0]?.[0]).not.toHaveProperty("ruleBundleId");
  });
  it("does not substitute another available scene for an unsupported saved method", async () => {
    parametersManaged.value = true;
    mocks.state.mockResolvedValue({ account: { externalAccountId: "fixture", authStatus: "configured", credentialConfigured: true },
      credential: { canReadEncrypted: true }, connectionSupported: false, bindingSelectionRequired: true, productDescription: null });
    mocks.options.mockResolvedValue({ records: [{ sceneKey: "another.article", available: true, productDescription, bindingHash: "other" }], totalCount: 1 });
    await runtime.reload();
    expect(runtime.connectionAvailable.value).toBe(false);
    expect(runtime.canProbe.value).toBe(false);
    await runtime.begin("verify");
    expect(mocks.prepare).not.toHaveBeenCalled();
  });

  it("closing confirmation retains the original key and reopens without preparing another command", async () => {
    await runtime.begin("verify");
    runtime.secret.value = "transient-secret";
    runtime.close();
    expect(runtime.confirmationOpen.value).toBe(false);
    expect(runtime.secret.value).toBe("");
    expect(mocks.storage.get("original-connection")).not.toContain("transient-secret");
    expect(runtime.recovery.value?.commandId).toBe("3");
    await runtime.begin("verify");
    expect(runtime.confirmationOpen.value).toBe(true);
    expect(mocks.prepare).toHaveBeenCalledOnce();
    expect(mocks.execute).not.toHaveBeenCalled();
  });

  it("only a server-confirmed rejection clears the pending intent", async () => {
    await runtime.begin("verify");
    await runtime.reject();
    expect(mocks.cancel).toHaveBeenCalledWith({ workspaceId: "1", commandId: "3" });
    expect(runtime.recovery.value).toBeNull();
    expect(mocks.storage.has("original-connection")).toBe(false);
    expect(mocks.execute).not.toHaveBeenCalled();
  });

  it("an unknown prepare response never becomes a new intent when recovery has not observed it", async () => {
    mocks.prepare.mockRejectedValueOnce(new Error("response lost"));
    mocks.recover.mockResolvedValue({ observed: false, connection: null });
    await runtime.begin("verify");
    await runtime.begin("verify");
    expect(mocks.prepare).toHaveBeenCalledOnce();
    expect(runtime.recovery.value?.idempotencyKey).toBe("account:original-key");
    expect(mocks.execute).not.toHaveBeenCalled();
  });

  it("a queued job retains durable location until its own terminal fact has been read", async () => {
    mocks.execute.mockResolvedValue({ ...action, jobId: "4", status: "queued" });
    await runtime.begin("verify");
    await runtime.submit();
    expect(runtime.recovery.value?.jobId).toBe("4");
    expect(mocks.storage.get("original-connection")).toContain('"jobId":"4"');
    mocks.job.mockResolvedValue({ job: { jobId: "4", commandId: "3", workspaceId: "1", accountId: "2", status: "completed" } });
    await mocks.poll?.();
    expect(runtime.recovery.value).toBeNull();
    expect(runtime.job.value?.status).toBe("completed");
    expect(mocks.execute).toHaveBeenCalledOnce();
  });

  it("recovery follows an existing job without confirming or executing again", async () => {
    await runtime.begin("verify");
    runtime.close();
    mocks.command.mockResolvedValue({ command: { commandId: "3", status: "approved" },
      jobs: [{ jobId: "4", commandId: "3", workspaceId: "1", accountId: "2", status: "running" }] });
    await runtime.recoverOperation();
    expect(runtime.job.value?.jobId).toBe("4");
    expect(runtime.recovery.value?.jobId).toBe("4");
    expect(mocks.confirm).not.toHaveBeenCalled();
    expect(mocks.execute).not.toHaveBeenCalled();
  });

  it.each([
    { commandId: "different-command", jobId: "4" },
    { commandId: "3", jobId: "different-job" },
    { commandId: "3", jobId: "4", workspaceId: "different-workspace" },
  ])("does not settle the original intent using another job identity: %o", async (identity) => {
    mocks.execute.mockResolvedValue({ ...action, jobId: "4", status: "queued" });
    await runtime.begin("verify");
    await runtime.submit();
    mocks.job.mockResolvedValue({ job: Object.assign({ commandId: "3", jobId: "4", workspaceId: "1",
      accountId: "2", status: "completed" }, identity) });
    const reads = mocks.state.mock.calls.length;
    await mocks.poll?.();
    expect(runtime.recovery.value?.jobId).toBe("4");
    expect(runtime.job.value?.status).toBe("queued");
    expect(runtime.trackingPaused.value).toBe(true);
    expect(mocks.state).toHaveBeenCalledTimes(reads);
    expect(mocks.execute).toHaveBeenCalledOnce();
  });
});
