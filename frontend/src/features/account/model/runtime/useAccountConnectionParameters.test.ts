// @vitest-environment jsdom
import { effectScope, ref } from "vue";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { useAccountConnectionParameters } from "./useAccountConnectionParameters";

const api = vi.hoisted(() => ({
  read: vi.fn(), prepare: vi.fn(), execute: vi.fn(), recover: vi.fn(),
  command: vi.fn(), confirm: vi.fn(), cancel: vi.fn(), changed: vi.fn(), storage: new Map<string, string>(),
}));
vi.mock("../../api", () => ({
  getAccountConnectionParameters: api.read, prepareAccountConnectionParameters: api.prepare,
  executeAccountConnectionParameters: api.execute, recoverAccountConnectionParameters: api.recover,
}));
vi.mock("@/features/execution/command", () => ({
  buildCommandIdempotencyKey: () => "account:parameter-key",
  getCommandDetail: api.command, confirmCommand: api.confirm, cancelCommand: api.cancel,
}));
vi.mock("@/shared/lib/storage", () => ({
  scopedStudioStorageKey: (_name: string, query: { workspaceId: string; accountId: string }) => `${query.workspaceId}:${query.accountId}`,
  getStudioSessionStorageItem: (key: string) => api.storage.get(key) ?? null,
  setStudioSessionStorageItem: (key: string, value: string) => api.storage.set(key, value),
  removeStudioSessionStorageItem: (key: string) => api.storage.delete(key),
}));
const fields = [
  { key: "clientKey", label: "Client Key", required: true, secret: false, inputType: "text", maxLength: 255 },
  { key: "clientSecret", label: "Client Secret", required: true, secret: true, inputType: "password", maxLength: 4096 },
];
const snapshot = (workspaceId = "1") => ({
  workspaceId, accountId: "7", accountVersion: "9007199254740993", identityVersion: 2, authVersion: 3,
  credentialVersion: "9007199254740995", platformVersion: "9007199254740997", selectedMethodKey: "app",
  values: { clientKey: "client-7" }, secretConfigured: { clientSecret: true },
  methods: [{ key: "app", type: "appCredentials", displayName: "应用凭据", description: "已配置但连接尚未接入",
    connectionSupported: false, fields }],
});
const confirmation = (workspaceId = "1") => ({
  workspaceId, accountId: "7", commandId: "11", status: "awaitingConfirmation", confirmationExpiresAt: "2026-10-10T00:00:00Z",
  methodKey: "app", methodName: "应用凭据", values: { clientKey: "client-7" }, fields,
});
const detail = (status = "awaitingConfirmation", workspaceId = "1") => ({
  command: { workspaceId, activePlatformAccountId: "7", commandId: "11", status },
});
function deferred<T>() {
  let resolve!: (value: T) => void;
  const promise = new Promise<T>((done) => { resolve = done; });
  return { promise, resolve };
}

describe("平台元数据连接参数受控保存", () => {
  let scope: ReturnType<typeof effectScope>;
  let runtime: ReturnType<typeof useAccountConnectionParameters>;
  const target = ref({ workspaceId: "1", accountId: "7" });
  beforeEach(async () => {
    vi.resetAllMocks();
    api.storage.clear();
    target.value = { workspaceId: "1", accountId: "7" };
    api.read.mockImplementation((query) => Promise.resolve(snapshot(query.workspaceId)));
    api.prepare.mockResolvedValue(confirmation());
    api.recover.mockResolvedValue({ observed: true, parameters: confirmation() });
    api.command.mockResolvedValue(detail());
    api.execute.mockResolvedValue(snapshot());
    api.cancel.mockResolvedValue(detail("canceled"));
    scope = effectScope();
    runtime = scope.run(() => useAccountConnectionParameters({
      target: () => target.value, disabled: () => false, onChanged: api.changed,
    }))!;
    await vi.waitFor(() => expect(runtime.state.value?.accountId).toBe("7"));
  });
  afterEach(() => scope.stop());

  it("当前页一次保存，密钥只进入执行请求并在结束后清空", async () => {
    runtime.secrets.value = { clientSecret: "inline-secret" };
    expect(runtime.dirty.value).toBe(true);
    expect(await runtime.save()).toBe(true);
    expect(api.prepare).toHaveBeenCalledOnce();
    expect(JSON.stringify(api.prepare.mock.calls)).not.toContain("inline-secret");
    expect(JSON.stringify(api.confirm.mock.calls)).not.toContain("inline-secret");
    expect(api.execute).toHaveBeenCalledWith({ workspaceId: "1", commandId: "11", secretValues: { clientSecret: "inline-secret" } });
    expect(runtime.secrets.value).toEqual({});
    expect(api.storage.size).toBe(0);
  });
  it("必填密钥缺失时不创建保存意图", async () => {
    api.read.mockResolvedValue({ ...snapshot(), secretConfigured: {} });
    await runtime.reload();
    expect(await runtime.save()).toBe(false);
    expect(runtime.actionError.value).toContain("Client Secret");
    expect(api.prepare).not.toHaveBeenCalled();
  });
  it("准备时切换空间不继续确认或发送旧密钥", async () => {
    const prepared = deferred<ReturnType<typeof confirmation>>();
    api.prepare.mockReturnValueOnce(prepared.promise);
    runtime.secrets.value = { clientSecret: "old-workspace-secret" };
    const saving = runtime.save();
    target.value = { workspaceId: "2", accountId: "7" };
    prepared.resolve(confirmation());
    expect(await saving).toBe(false);
    expect(api.confirm).not.toHaveBeenCalled();
    expect(api.execute).not.toHaveBeenCalled();
    expect(runtime.secrets.value).toEqual({});
  });
  it("未知准备结果恢复原操作，已完成时直接返回成功而不重复执行", async () => {
    api.prepare.mockRejectedValueOnce(new Error("timeout"));
    runtime.secrets.value = { clientSecret: "temporary" };
    expect(await runtime.save()).toBe(false);
    api.command.mockResolvedValue(detail("succeeded"));
    expect(await runtime.save()).toBe(true);
    expect(api.prepare).toHaveBeenCalledOnce();
    expect(api.confirm).not.toHaveBeenCalled();
    expect(api.execute).not.toHaveBeenCalled();
    expect(runtime.secrets.value).toEqual({});
  });

  it("保存尚未部署连接参数时保留CAS字符串，秘密不进准备请求或恢复存储", async () => {
    runtime.values.value = { clientKey: "client-7", clientSecret: "must-not-prepare", unexpected: "ignore" };
    await runtime.begin();
    expect(api.prepare).toHaveBeenCalledWith(expect.objectContaining({
      expectedAccountVersion: "9007199254740993", expectedCredentialVersion: "9007199254740995",
      expectedPlatformVersion: "9007199254740997", values: { clientKey: "client-7" },
    }));
    runtime.secrets.value = { clientSecret: "only-at-execute", unexpected: "ignore" };
    expect(api.storage.get("1:7")).not.toContain("only-at-execute");
    expect(api.storage.get("1:7")).not.toContain("clientKey");
    await runtime.submit();
    expect(api.confirm).toHaveBeenCalledWith({ workspaceId: "1", commandId: "11", decision: "confirmed", decisionJson: "{}" });
    expect(api.execute).toHaveBeenCalledWith({ workspaceId: "1", commandId: "11", secretValues: { clientSecret: "only-at-execute" } });
    expect(runtime.secrets.value).toEqual({});
    expect(api.storage.has("1:7")).toBe(false);
    expect(api.changed).toHaveBeenCalledOnce();
  });
  it("同一方式留空秘密会保留已有配置，不提交掩码或空字段", async () => {
    await runtime.begin();
    await runtime.submit();
    expect(api.execute.mock.calls[0]?.[0].secretValues).toEqual({});
  });
  it("新方式的必填秘密在确认前核验", async () => {
    api.prepare.mockResolvedValue({ ...confirmation(), methodKey: "new-method" });
    await runtime.begin();
    await runtime.submit();
    expect(runtime.actionError.value).toContain("Client Secret");
    expect(api.confirm).not.toHaveBeenCalled();
    expect(api.execute).not.toHaveBeenCalled();
  });
  it("切换连接方式仅继承已保存的普通外部账号ID，清空其他字段和秘密", async () => {
    api.read.mockResolvedValue({
      ...snapshot(),
      values: { clientKey: "client-7", externalAccountId: "bound-7" },
      methods: [
        ...snapshot().methods,
        { key: "qr", type: "qrcode", displayName: "扫码连接", description: "", connectionSupported: false,
          fields: [{ key: "externalAccountId", label: "外部账号ID", required: false, secret: false, inputType: "text", maxLength: 255 }] },
      ],
    });
    await runtime.reload();
    runtime.values.value = { clientKey: "unfinished-client", externalAccountId: "unfinished-id" };
    runtime.secrets.value = { clientSecret: "temporary" };
    runtime.selectMethod("qr");
    expect(runtime.values.value).toEqual({ externalAccountId: "bound-7" });
    expect(runtime.secrets.value).toEqual({});
    runtime.selectMethod("app");
    expect(runtime.values.value).toEqual({ clientKey: "client-7", externalAccountId: "bound-7" });
  });
  it.each([
    { name: "未声明外部账号ID", nextFields: [] },
    { name: "将外部账号ID声明为秘密", nextFields: [
      { key: "externalAccountId", label: "外部账号ID", required: false, secret: true, inputType: "password", maxLength: 255 },
    ] },
  ])("新连接方式$name时不继承已有外部账号ID", async ({ nextFields }) => {
    api.read.mockResolvedValue({
      ...snapshot(),
      values: { clientKey: "client-7", externalAccountId: "bound-7" },
      methods: [
        ...snapshot().methods,
        { key: "next", type: "qrcode", displayName: "其他方式", description: "", connectionSupported: false, fields: nextFields },
      ],
    });
    await runtime.reload();
    runtime.secrets.value = { clientSecret: "temporary" };
    runtime.selectMethod("next");
    expect(runtime.values.value).toEqual({});
    expect(runtime.secrets.value).toEqual({});
  });
  it("切换Workspace清空秘密，迟到确认不再执行原目标", async () => {
    const confirmed = deferred<void>();
    api.confirm.mockReturnValueOnce(confirmed.promise);
    await runtime.begin();
    runtime.secrets.value = { clientSecret: "temporary" };
    const submitting = runtime.submit();
    await vi.waitFor(() => expect(api.confirm).toHaveBeenCalledOnce());
    target.value = { workspaceId: "2", accountId: "7" };
    await vi.waitFor(() => expect(runtime.state.value?.workspaceId).toBe("2"));
    expect(runtime.secrets.value).toEqual({});
    confirmed.resolve();
    await submitting;
    expect(api.execute).not.toHaveBeenCalled();
    expect(api.changed).not.toHaveBeenCalled();
  });
  it("执行响应丢失后恢复同一Command，已完成操作不重复执行", async () => {
    api.execute.mockRejectedValueOnce(new Error("a-secret-in-transport-error"));
    await runtime.begin();
    runtime.secrets.value = { clientSecret: "temporary" };
    await runtime.submit();
    expect(runtime.actionError.value).not.toContain("a-secret");
    expect(runtime.secrets.value).toEqual({});
    runtime.close();
    api.command.mockResolvedValue(detail("succeeded"));
    await runtime.begin();
    expect(api.prepare).toHaveBeenCalledOnce();
    expect(api.execute).toHaveBeenCalledOnce();
    expect(runtime.recovery.value).toBeNull();
    expect(runtime.confirmationOpen.value).toBe(false);
  });
  it("approved执行明确失败仍保留定位，服务端failed经只读核对后才允许新意图", async () => {
    runtime.values.value["clientKey"] = "unfinished-client";
    api.execute.mockRejectedValueOnce(Object.assign(new Error("account-cas-changed"), { status: 200, code: 13010 }));
    await runtime.begin();
    runtime.secrets.value = { clientSecret: "temporary" };
    await runtime.submit();
    expect(runtime.recovery.value?.commandId).toBe("11");
    expect(api.prepare).toHaveBeenCalledOnce();
    api.recover.mockResolvedValue({ observed: true, parameters: { ...confirmation(), status: "failed" } });
    api.command.mockResolvedValue(detail("failed"));
    api.read.mockResolvedValue({ ...snapshot(), accountVersion: "9007199254741000", values: { clientKey: "current-client" } });
    await runtime.recoverOperation();
    expect(runtime.recovery.value).toBeNull();
    expect(runtime.values.value["clientKey"]).toBe("unfinished-client");
    expect(runtime.state.value?.values["clientKey"]).toBe("current-client");
    expect(runtime.dirty.value).toBe(true);
    expect(runtime.error.value).toContain("原配置操作失败");
    expect(api.execute).toHaveBeenCalledOnce();
    await runtime.begin();
    expect(api.prepare).toHaveBeenCalledTimes(2);
    expect(api.prepare.mock.calls[1]?.[0].expectedAccountVersion).toBe("9007199254741000");
  });
  it("尚未明确观察到的恢复数据不作为原意图终态", async () => {
    await runtime.begin();
    runtime.close();
    api.recover.mockResolvedValue({ observed: false, parameters: { ...confirmation(), status: "failed" } });
    await runtime.recoverOperation();
    expect(runtime.recovery.value?.commandId).toBe("11");
    expect(runtime.error.value).toContain("尚未观察到");
    expect(api.command).not.toHaveBeenCalled();
  });
  it("目标不符时不确认或执行，关闭弹框清空秘密", async () => {
    await runtime.begin();
    runtime.secrets.value = { clientSecret: "temporary" };
    api.command.mockResolvedValue(detail("awaitingConfirmation", "2"));
    await runtime.submit();
    expect(api.confirm).not.toHaveBeenCalled();
    expect(api.execute).not.toHaveBeenCalled();
    expect(runtime.secrets.value).toEqual({});
    runtime.secrets.value = { clientSecret: "another" };
    runtime.close();
    expect(runtime.secrets.value).toEqual({});
    expect(runtime.recovery.value?.commandId).toBe("11");
  });
  it("刷新连接版本保留正在编辑的非秘密参数", async () => {
    runtime.values.value["clientKey"] = "unfinished-client";
    api.read.mockResolvedValue({ ...snapshot(), authVersion: 9 });
    await runtime.reload(true);
    expect(runtime.state.value?.authVersion).toBe(9);
    expect(runtime.values.value["clientKey"]).toBe("unfinished-client");
    expect(runtime.dirty.value).toBe(true);
  });
  it("放弃本次普通修改恢复当前配置并清除临时秘密", async () => {
    runtime.values.value["clientKey"] = "unfinished-client";
    runtime.secrets.value["clientSecret"] = "temporary";
    expect(runtime.dirty.value).toBe(true);
    runtime.discard();
    expect(runtime.values.value["clientKey"]).toBe("client-7");
    expect(runtime.secrets.value).toEqual({});
    expect(runtime.dirty.value).toBe(false);
  });
  it("明确准备校验拒绝允许重读后重试，网络不确定结果仍保留原定位", async () => {
    api.prepare.mockRejectedValueOnce(Object.assign(new Error("账号版本已更新"), { status: 200, code: 13010 }));
    await runtime.begin();
    expect(runtime.error.value).toBe("账号版本已更新");
    expect(runtime.recovery.value).toBeNull();
    expect(api.storage.has("1:7")).toBe(false);
    api.prepare.mockRejectedValueOnce(new TypeError("Failed to fetch"));
    await runtime.begin();
    expect(runtime.recovery.value?.idempotencyKey).toBe("account:parameter-key");
    await runtime.begin();
    expect(api.prepare).toHaveBeenCalledTimes(2);
    expect(api.recover).toHaveBeenCalledOnce();
  });
  it("定义更新按旧快照显示，明确采用后普通值变秘密不复制，新增必填重新输入", async () => {
    const adoptedMethod = snapshot().methods[0]!;
    const newFields = [
      { ...fields[0]!, secret: true, inputType: "password" },
      fields[1]!,
      { key: "region", label: "地区", inputType: "text", required: true, secret: false, maxLength: 128 },
    ];
    api.read.mockResolvedValue({ ...snapshot(), connectionConfigVersion: "8", adoptedConnectionConfigVersion: "7",
      definitionChanged: true, definitionHash: "current-method-hash", adoptedDefinitionHash: "old-method-hash", adoptedMethod,
      methods: [{ ...adoptedMethod, fields: newFields }] });
    await runtime.reload();
    expect(runtime.method.value?.fields[0]?.secret).toBe(false);
    expect(runtime.values.value["clientKey"]).toBe("client-7");
    expect(runtime.canPrepare.value).toBe(false);
    await runtime.begin();
    expect(api.prepare).not.toHaveBeenCalled();
    runtime.adoptCurrentDefinition();
    expect(runtime.values.value).toEqual({ region: "" });
    expect(runtime.secrets.value).toEqual({});
    expect(runtime.dirty.value).toBe(true);
    runtime.values.value["region"] = "CN";
    api.prepare.mockResolvedValue({ ...confirmation(), fields: newFields, values: { region: "CN" } });
    await runtime.begin();
    expect(api.prepare.mock.calls[0]?.[0]).toMatchObject({
      adoptDefinitionChanges: true, expectedMethodDefinitionHash: "current-method-hash", values: { region: "CN" },
    });
    await runtime.submit();
    expect(runtime.actionError.value).toContain("Client Key");
    expect(api.confirm).not.toHaveBeenCalled();
    expect(api.execute).not.toHaveBeenCalled();
  });
  it("历史定义未知时明确采用会清空普通参数，历史秘密不能按当前定义隐式保留", async () => {
    api.read.mockResolvedValue({ ...snapshot(), definitionChanged: true, adoptedMethod: null,
      definitionHash: "current-method-hash", adoptedDefinitionHash: null });
    await runtime.reload();
    expect(runtime.needsDefinitionAdoption.value).toBe(true);
    expect(runtime.method.value).toBeNull();
    expect(runtime.canPrepare.value).toBe(false);
    await runtime.begin();
    expect(api.prepare).not.toHaveBeenCalled();
    runtime.adoptCurrentDefinition();
    expect(runtime.values.value).toEqual({ clientKey: "" });
    expect(runtime.secrets.value).toEqual({});
    expect(runtime.isSecretConfigured("clientSecret")).toBe(false);
    expect(runtime.canPrepare.value).toBe(false);
    runtime.values.value["clientKey"] = "new-client";
    await runtime.begin();
    expect(api.prepare).toHaveBeenCalledWith(expect.objectContaining({
      adoptDefinitionChanges: true, expectedMethodDefinitionHash: "current-method-hash", values: { clientKey: "new-client" },
    }));
    expect(runtime.isSecretConfigured("clientSecret")).toBe(false);
    await runtime.submit();
    expect(runtime.actionError.value).toContain("Client Secret");
    expect(api.confirm).not.toHaveBeenCalled();
    expect(api.execute).not.toHaveBeenCalled();
  });
  it("系统应用参数不会参与前台必填、准备或确认中的秘密保留", async () => {
    const system = { key: "systemSecret", label: "系统应用 Secret", inputType: "password", required: true,
      secret: true, maxLength: 4096, valueOwner: "systemApplication" };
    api.read.mockResolvedValue({ ...snapshot(), methods: [{ ...snapshot().methods[0]!, fields: [...fields, system] }] });
    await runtime.reload();
    expect(runtime.method.value?.fields.some((field) => field.key === "systemSecret")).toBe(false);
    expect(runtime.canPrepare.value).toBe(true);
    runtime.values.value["systemSecret"] = "must-not-submit";
    await runtime.begin();
    expect(api.prepare.mock.calls[0]?.[0].values).toEqual({ clientKey: "client-7" });
  });
});
