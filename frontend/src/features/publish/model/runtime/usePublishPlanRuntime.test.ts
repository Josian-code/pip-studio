import { createApp, defineComponent, h, nextTick, ref, type App } from "vue";
import { createPinia } from "pinia";
import { createMemoryHistory, createRouter, type Router } from "vue-router";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { usePublishPlanRuntime } from "./usePublishPlanRuntime";
import { usePublishEntryStore } from "../state/publish-entry.store";
import type { PublishPlan, PublishPlanTarget } from "../../api/publish-plan.api";

const api = vi.hoisted(() => ({
  getPlatformAccountIdentity: vi.fn(), pageWorkspacePlatforms: vi.fn(), pagePlatformAccounts: vi.fn(),
  getContentRevision: vi.fn(), getPublishCapability: vi.fn(), recommendPublishAccounts: vi.fn(),
  getRecommendationFeedbackCount: vi.fn(), preparePublishPlan: vi.fn(), preparePublishPackage: vi.fn(),
  getPublishPlan: vi.fn(), reviewPublishPackage: vi.fn(), readImmutableImage: vi.fn(),
  confirmPublishPlan: vi.fn(), repreparePublishPackage: vi.fn(), getCurrentPublishPackage: vi.fn(),
  getPublishPlanResult: vi.fn(), getPublishHandoffArtifact: vi.fn(), acknowledgePublishHandoff: vi.fn(),
  recoverPublishPackage: vi.fn(), packageRequestHash: vi.fn(),
}));
vi.mock("@/features/account", () => api);
vi.mock("@/features/content/creation", () => api);
vi.mock("@/features/material", () => api);
vi.mock("@/features/execution/command", () => ({}));
const taskFeed = ref({ revision: "first", visible: false, denied: false, changed: vi.fn() });
vi.mock("@/features/execution/task", () => ({ useTaskFeedStore: () => taskFeed.value }));
vi.mock("@/shared/lib/notification", () => ({ appMessage: { success: vi.fn() } }));
vi.mock("../../api/publish-capability.api", () => api);
vi.mock("../../api/publish-plan.api", () => api);
vi.mock("../../lib/packageRequestHash", () => api);

const makeAccount = (id: string, platformKey: string) => ({
  id, platformKey, workspaceId: "7", name: "账号" + id, platformName: platformKey,
  identityVersion: 1, audienceSummary: "", catalogAvailable: true,
});
const records = [makeAccount("11", "telegram"), makeAccount("12", "xiaohongshu"), makeAccount("13", "telegram")];
function capability(accountId: string) {
  const account = records.find((item) => item.id === accountId)!;
  const handoff = account.platformKey === "xiaohongshu";
  const deliveryAction = handoff ? "handoff" : "submit";
  const prepare = { status: "conditional", blockedReasons: [], conditions: [{ code: "contentValidationPending" }] };
  const scene = { name: account.platformKey, contentType: "image", presentationSubtype: "imageGallery",
    deliveryMode: handoff ? "clientHandoff" : "serverApi", deliveryAction,
    sceneKey: account.platformKey + ".image." + deliveryAction, sceneVersion: "0",
    canPrepare: false, canSubmit: false, prepare,
    adapter: { preparationIntegrated: true, submissionIntegrated: true },
    submit: { ...prepare, conditions: [...prepare.conditions, { code: "packageConfirmationRequired" }] } };
  return { workspaceId: "7", platformKey: account.platformKey, accountId, identityVersion: 1, directoryBlockers: [],
    content: { contentBodyId: "21", contentType: "image" }, totalCount: 1, records: [scene] };
}
function target(accountId: string): PublishPlanTarget {
  const value = capability(accountId);
  return { targetId: "t" + accountId, version: "0", accountId, accountName: accountId, identityVersion: 1,
    platformKey: value.platformKey, platformName: value.platformKey, publishPackageId: null, observedClaim: null,
    ...value.records[0]! };
}
function frozen(account: string | null, scene: string | null) {
  return { workspaceId: "7", contentBodyId: "21", bodyHash: "frozen", status: "frozen",
    creationAccountId: account, creationSceneKey: scene,
    document: { contentType: "image", presentationSubtype: "imageGallery", media: [{ assetId: "91" }] } };
}
const picture = { assetId: "91", position: 0, role: "images", width: 100, height: 120, contentType: "image/png" };

describe("发布计划中的作品与账号", () => {
  let app: App;
  let router: Router;
  let runtime: ReturnType<typeof usePublishPlanRuntime>;
  let plan: PublishPlan;
  const session = ref({ activeWorkspaceId: "7", permissions: ["publish.write"], authenticated: true });
  const imageUrl = vi.fn(() => "blob:fixture");
  const release = vi.fn();
  const deliveries = new Map<string, string>();

  beforeEach(() => {
    session.value = { activeWorkspaceId: "7", permissions: ["publish.write"], authenticated: true };
    taskFeed.value = { revision: "first", visible: false, denied: false, changed: vi.fn() };
    deliveries.clear();
    vi.resetAllMocks();
    vi.stubGlobal("Image", class { naturalWidth = 100; naturalHeight = 120; decode = () => Promise.resolve(); });
    vi.stubGlobal("URL", class extends URL { static override createObjectURL = imageUrl; static override revokeObjectURL = release; });
    api.getPlatformAccountIdentity.mockImplementation(({ accountId }) => records.find((item) => item.id === accountId));
    api.pageWorkspacePlatforms.mockResolvedValue({ records: [], totalCount: 0 });
    api.pagePlatformAccounts.mockResolvedValue({ records, totalCount: records.length });
    api.getPublishCapability.mockImplementation(({ accountId }) => capability(accountId));
    api.recommendPublishAccounts.mockResolvedValue({ records: [], scan: null });
    api.getRecommendationFeedbackCount.mockResolvedValue(0);
    api.readImmutableImage.mockResolvedValue(new Blob(["fixture"], { type: "image/png" }));
    api.packageRequestHash.mockResolvedValue("a".repeat(64));
    api.preparePublishPlan.mockImplementation(({ targets, requestId }: { targets: { accountId: string }[]; requestId: string }) => {
      plan = { workspaceId: "7", planId: "31", status: "preparing", version: "0", contentBodyId: "21", bodyHash: "frozen",
        contentItemId: "20", requestId, distributionIdentity: "frozen", targets: targets.map((item) => target(item.accountId)) };
      return structuredClone(plan);
    });
    api.getPublishPlan.mockImplementation(() => structuredClone(plan));
    function write({ planTargetId, packageRequestId }: { planTargetId: string; packageRequestId: string }) {
      const item = plan.targets.find((row) => row.targetId === planTargetId)!;
      item.publishPackageId = "p" + planTargetId;
      item.version = String(Number(item.version) + 1);
      const packageVersionId = item.targetId + "-" + item.version;
      deliveries.set(planTargetId, packageVersionId);
      return { ...item, packageRequestId, planTargetId, packageVersionId, requestHash: "a".repeat(64) };
    }
    api.preparePublishPackage.mockImplementation(write);
    api.repreparePublishPackage.mockImplementation(write);
    api.getCurrentPublishPackage.mockImplementation(({ planTargetId }) => ({
      ...plan.targets.find((item) => item.targetId === planTargetId), planTargetId, packageVersionId: deliveries.get(planTargetId),
    }));
    api.reviewPublishPackage.mockImplementation(({ planTargetId, packageVersionId }) => ({
      ...plan.targets.find((item) => item.targetId === planTargetId), status: "ready", planTargetId, packageVersionId,
      payloadHash: "hash-" + packageVersionId, fieldsAccepted: true, missingRequiredFields: [], images: [picture],
      fields: [{ key: "title", value: "原稿" }, { key: "content", value: "配文" }],
      editableFields: [{ key: "title" }, { key: "content" }],
    }));
    api.confirmPublishPlan.mockImplementation(() => {
      plan.status = "running";
      return { planId: plan.planId, jobs: plan.targets.map((item) => ({ targetId: item.targetId, jobId: "45", jobStatus: "pending" })) };
    });
    api.getPublishPlanResult.mockImplementation(() => ({ planId: plan.planId, targets: plan.targets.map((item) => ({ ...item, resultStatus: "pending" })) }));
  });
  afterEach(() => {
    app?.unmount();
    vi.unstubAllGlobals();
    vi.restoreAllMocks();
  });
  async function mount(original: Pick<ReturnType<typeof frozen>, "workspaceId" | "contentBodyId" | "bodyHash" | "creationAccountId" | "creationSceneKey"> & { document: object } = frozen(null, null), fromCreation = true, query = {}) {
    const pinia = createPinia();
    router = createRouter({ history: createMemoryHistory(), routes: [{ path: "/publish/plan", component: { render: () => null } }] });
    await router.push({ path: "/publish/plan", query: { bodyId: "21", workspaceId: "7", ...query } });
    api.getContentRevision.mockResolvedValue(original);
    if (fromCreation) usePublishEntryStore(pinia).begin(original);
    app = createApp(defineComponent({ setup() { runtime = usePublishPlanRuntime(); return () => h("div"); } }));
    app.use(pinia).use(router).provide("shellSession", session).mount(document.createElement("div"));
    await vi.waitFor(() => {
      expect(runtime.loading.value || runtime.busy.value || runtime.directory.accountLoading.value).toBe(false);
    });
  }
  function submittedPlan() {
    plan = { workspaceId: "7", planId: "31", status: "running", version: "1", contentBodyId: "21",
      bodyHash: "frozen", contentItemId: "20", requestId: "request", distributionIdentity: "frozen",
      targets: [target("11"), target("12")] };
  }

  it("任务链接定位原计划第二个账号，缺失目标时不展示第一个账号", async () => {
    submittedPlan();
    await mount(frozen(null, null), false, { planId: "31", targetId: "t12" });
    expect(runtime.activeTarget.value?.accountId).toBe("12");
    await router.replace({ path: "/publish/plan", query: { workspaceId: "7", planId: "31", targetId: "missing" } });
    await vi.waitFor(() => expect(runtime.error.value).toContain("原发布目标不存在"));
    expect(runtime.activeTarget.value).toBeNull();
    expect(runtime.plan.value).toBeNull();
    expect(api.confirmPublishPlan).not.toHaveBeenCalled();
  });

  it("任务结果更新等待核对表单关闭，不提交、不覆盖证据，拒绝错位回执", async () => {
    submittedPlan();
    await mount(frozen(null,null), false, { planId:"31", targetId:"t11" });
    expect(runtime.result.value?.targets[0]?.resultStatus).toBe("pending");
    runtime.reconciliationOpen.value = true;
    runtime.reconciliationNote.value = "已查平台记录，尚未确认";
    taskFeed.value.visible = true;
    taskFeed.value.revision = "next";
    await nextTick();
    expect(api.getPublishPlanResult).toHaveBeenCalledTimes(1);
    api.getPublishPlanResult.mockResolvedValueOnce({ planId: "31",
      targets:plan.targets.map((row) => ({...row,resultStatus:"underReview"})) });
    runtime.reconciliationOpen.value = false;
    await vi.waitFor(() => expect(runtime.result.value?.targets[0]?.resultStatus).toBe("underReview"));
    expect(runtime.reconciliationNote.value).toBe("已查平台记录，尚未确认");
    api.getPublishPlanResult.mockResolvedValueOnce({ planId: "31",
      targets:plan.targets.map((row) => ({...row,accountId:"unexpected",resultStatus:"public"})) });
    taskFeed.value.revision = "conflicting";
    await vi.waitFor(() => expect(runtime.resultRefreshError.value).toContain("更新中断"));
    expect(runtime.result.value?.targets[0]?.resultStatus).toBe("underReview");
    expect(api.confirmPublishPlan).not.toHaveBeenCalled();
  });

  async function chooseBoth() {
    await runtime.chooseAccount(records[0]!, true);
    await runtime.chooseAccount(records[1]!, true);
    expect(runtime.selectedTargets.value).toHaveLength(2);
  }

  function articleChannel(content = "首段\n\n再见🌱") {
    const article = { ...frozen("11", "telegram.article.submit"), document: { schemaVersion: 1, contentType: "article",
      presentationSubtype: "richArticle", media: [], markdown: content } };
    const original = capability("11");
    const scene = { ...original.records[0]!, sceneKey: "telegram.article.submit", contentType: "article",
      presentationSubtype: "richArticle", adapter: { ...original.records[0]!.adapter, adapterKey: "telegram_article_adapter" } };
    api.getPublishCapability.mockResolvedValue({ ...original, records: [scene], content: { contentType: "article", contentBodyId: "21" } });
    const prepare = api.preparePublishPlan.getMockImplementation()!;
    api.preparePublishPlan.mockImplementation((input) => {
      prepare(input);
      Object.assign(plan.targets[0]!, scene);
      return structuredClone(plan);
    });
    const review = api.reviewPublishPackage.getMockImplementation()!;
    api.reviewPublishPackage.mockImplementation((input) => ({
      ...review(input), images: [], fields: [{ key: "title", value: "标题" }, { key: "content", value: content }],
    }));
    return article;
  }

  it("平台字段限制按码点计数，超限不截断，单个目标改好后再更新预览", async () => {
    const review = api.reviewPublishPackage.getMockImplementation()!;
    api.reviewPublishPackage.mockImplementation((input) => ({ ...review(input),
      editableFields: [{ key: "title", maxLength: 20 }, { key: "content", maxLength: 1000 }],
    }));
    await mount(frozen("12", "xiaohongshu.image.handoff"));
    runtime.editableValues.value["title"] = "🌱".repeat(21);
    expect(runtime.fieldLengths.value["title"]).toBe(21);
    expect(runtime.canReprepareCurrent.value).toBe(false);
    await runtime.repreparePackage();
    expect(api.repreparePublishPackage).not.toHaveBeenCalled();
    expect(runtime.editableValues.value["title"]).toBe("🌱".repeat(21));
    runtime.editableValues.value["title"] = "🌱".repeat(20);
    expect(runtime.canReprepareCurrent.value).toBe(true);
    expect(runtime.readyToConfirm.value).toBe(false);
  });

  it("频道文字以冻结字段原文预览，字符数按码点计算，确认前不发送", async () => {
    await mount(articleChannel());
    expect(runtime.error.value).toBe("");
    expect(runtime.telegramText.value).toBe("标题\n\n首段\n\n再见🌱");
    expect(runtime.telegramLength.value).toBe(11);
    expect(runtime.previewDoc.value).toBe("");
    expect(runtime.readyToConfirm.value).toBe(true);
    await runtime.confirm();
    expect(api.confirmPublishPlan).not.toHaveBeenCalled();
    runtime.openConfirmation();
    await runtime.confirm();
    expect(api.confirmPublishPlan).toHaveBeenCalledOnce();
  });

  it("正文和标题合并超长时要求修改，冻结预览必须随新包更新才可确认", async () => {
    await mount(articleChannel("🍁".repeat(4093)));
    expect(runtime.telegramLength.value).toBe(4097);
    expect(runtime.readyToConfirm.value).toBe(false);
    runtime.editableValues.value["content"] = "🍁".repeat(4092);
    expect(runtime.telegramLength.value).toBe(4096);
    expect(runtime.canReprepareCurrent.value).toBe(true);
    expect(runtime.readyToConfirm.value).toBe(false);
    expect(api.confirmPublishPlan).not.toHaveBeenCalled();
  });

  it.each([true, false])("原请求在服务端已落库，刷新或手工恢复只读取最新目标版本，刷新=%s", async (reload) => {
    const save = api.preparePublishPackage.getMockImplementation()!;
    api.preparePublishPackage.mockImplementationOnce((input) => {
      const version = save(input);
      const result = { ...version, versionNo: 1, requestType: "prepare", status: "ready", payloadHash: "hash-t11-1" };
      api.recoverPublishPackage.mockResolvedValue({ ...result, version: result, current: true, observed: true,
        expectedTargetVersion: "0", expectedCurrentVersionId: null, packageVersionNo: 1 });
      api.getCurrentPublishPackage.mockResolvedValue(result);
      throw new Error("响应丢失");
    });
    await mount(frozen("11", "telegram.image.submit"));
    expect(runtime.packageRecoveryAvailable.value).toBe(true);
    expect(runtime.activeTarget.value?.version).toBe("0");
    api.recoverPublishPackage.mockResolvedValueOnce({ observed: true, current: true, version: {}, planTargetId: "错误目标" });
    await runtime.recoverPackageRequest();
    expect(runtime.uncertain.value).not.toBe("");
    expect(router.currentRoute.value.query["packageRequestId"]).toBeTruthy();
    expect(api.reviewPublishPackage).not.toHaveBeenCalled();
    if (reload) await runtime.load();
    else await runtime.recoverPackageRequest();
    expect(runtime.error.value).toBe("");
    expect(runtime.uncertain.value).toBe("");
    expect(router.currentRoute.value.query["packageRequestId"]).toBeUndefined();
    expect(runtime.activeTarget.value?.version).toBe("1");
    expect(runtime.readyToConfirm.value).toBe(true);
    runtime.openConfirmation();
    await runtime.confirm();
    expect(api.preparePublishPackage).toHaveBeenCalledOnce();
    expect(api.confirmPublishPlan).toHaveBeenCalledWith(expect.objectContaining({
      targets: [expect.objectContaining({ targetId: "t11", expectedTargetVersion: "1", packageVersionId: "t11-1" })],
    }));
  });

  it.each(["telegram.image.submit", null])("指定账号从定稿交接只准备一次，场景为 %s", async (scene) => {
    await mount(frozen("11", scene));
    expect(runtime.error.value).toBe("");
    expect(api.preparePublishPlan).toHaveBeenCalledOnce();
    expect(api.preparePublishPackage).toHaveBeenCalledOnce();
    expect(runtime.readyToConfirm.value).toBe(true);
    expect(api.confirmPublishPlan).not.toHaveBeenCalled();
    runtime.openConfirmation();
    expect(runtime.confirmOpen.value).toBe(true);
    await runtime.confirm();
    expect(api.confirmPublishPlan).toHaveBeenCalledOnce();
    expect(runtime.plan.value?.status).toBe("running");
    await runtime.load();
    expect(api.preparePublishPlan).toHaveBeenCalledOnce();
    expect(api.confirmPublishPlan).toHaveBeenCalledOnce();
  });

  it("直接访问定稿链接只读，权限变化后也不能自动准备", async () => {
    await mount(frozen("11", "telegram.image.submit"), false);
    expect(runtime.selectedTargets.value[0]?.account.id).toBe("11");
    session.value.permissions = [];
    await nextTick();
    await runtime.preparePlan();
    expect(api.preparePublishPlan).not.toHaveBeenCalled();
  });

  it("普通账号目录关闭时，精确联调入口只加载指定资格，不自动写入", async () => {
    await mount(frozen(null, null), false, { testGrantId: "41", grantAccountId: "12", grantSceneKey: "xiaohongshu.image.handoff" });
    expect(api.pagePlatformAccounts).not.toHaveBeenCalled();
    expect(api.getPublishCapability).toHaveBeenCalledWith(expect.objectContaining({
      testGrantId: "41", sceneKey: "xiaohongshu.image.handoff", accountId: "12",
    }), undefined);
    expect(runtime.selectedTargets.value).toHaveLength(1);
    expect(api.preparePublishPlan).not.toHaveBeenCalled();
  });

  it("通用定稿替换同平台账号，各自核对后才能统一确认，修改一份只重审这一份", async () => {
    await mount();
    expect(api.preparePublishPlan).not.toHaveBeenCalled();
    await chooseBoth();
    await runtime.chooseAccount(records[2]!, true);
    expect(runtime.selectedTargets.value.map((item) => item.account.id)).toEqual(["12", "13"]);
    await runtime.preparePlan();
    expect(runtime.error.value).toBe("");
    expect(api.preparePublishPackage).toHaveBeenCalledTimes(2);
    expect(runtime.readyToConfirm.value).toBe(false);
    runtime.markReviewed();
    await runtime.selectPlanTarget("t12");
    runtime.markReviewed();
    expect(runtime.readyToConfirm.value).toBe(true);
    runtime.editableValues.value["title"] = "修改";
    expect(runtime.readyToConfirm.value).toBe(false);
    await runtime.repreparePackage();
    expect(runtime.error.value).toBe("");
    expect(Object.keys(runtime.reviewed.value)).toEqual(["t13"]);
    expect(runtime.readyToConfirm.value).toBe(false);
    runtime.markReviewed();
    runtime.openConfirmation();
    expect(runtime.confirmOpen.value).toBe(true);
    await runtime.confirm();
    expect(api.confirmPublishPlan).toHaveBeenCalledWith(expect.objectContaining({
      targets: [
        expect.objectContaining({ targetId: "t12", packageVersionId: "t12-2", expectedPayloadHash: "hash-t12-2" }),
        expect.objectContaining({ targetId: "t13", packageVersionId: "t13-1" }),
      ],
    }));
  });

  it.each([17007, 17012])("第一项明确未通过校验 %i，仍能准备另一项", async (code) => {
    await mount();
    await chooseBoth();
    api.preparePublishPackage.mockRejectedValueOnce(Object.assign(new Error("目标已变化"), { code }));
    await runtime.preparePlan();
    expect(runtime.uncertain.value).toBe("");
    expect(runtime.prepareFailures.value["t11"]).toBe("目标已变化");
    expect(runtime.review.value?.planTargetId).toBe("t12");
    expect(runtime.readyToConfirm.value).toBe(false);
    expect(api.preparePublishPackage).toHaveBeenCalledTimes(2);
    await runtime.prepareRemaining();
    expect(api.preparePublishPackage.mock.calls.map(([input]) => input.planTargetId)).toEqual(["t11", "t12", "t11"]);
  });

  it.each([17019, 17020, undefined])("未知结果或请求冲突 %s 保留原键，停止新请求", async (code) => {
    await mount();
    await chooseBoth();
    api.preparePublishPackage.mockRejectedValueOnce(Object.assign(new Error("无法确认"), { code }));
    await runtime.preparePlan();
    expect(runtime.packageRecoveryAvailable.value).toBe(true);
    expect(router.currentRoute.value.query["packageRequestId"]).toBe(api.preparePublishPackage.mock.calls[0]?.[0].packageRequestId);
    await runtime.prepareRemaining();
    await runtime.preparePackage();
    expect(api.preparePublishPackage).toHaveBeenCalledOnce();
    expect(api.confirmPublishPlan).not.toHaveBeenCalled();
  });

  it("生成摘要失败未发送请求，可以再次明确准备", async () => {
    api.packageRequestHash.mockRejectedValueOnce(new Error("无法生成摘要"));
    await mount(frozen("11", "telegram.image.submit"));
    expect(runtime.error.value).toBe("无法生成摘要");
    expect(runtime.uncertain.value).toBe("");
    expect(api.preparePublishPackage).not.toHaveBeenCalled();
    await runtime.preparePackage();
    expect(api.preparePublishPackage).toHaveBeenCalledOnce();
  });

  it("切换空间后丢弃迟到的目录响应", async () => {
    await mount();
    let resolve: (value: unknown) => void = () => {};
    api.pagePlatformAccounts.mockReturnValueOnce(new Promise((done) => { resolve = done; }));
    const pending = runtime.directory.loadAccounts();
    session.value.activeWorkspaceId = "99";
    await nextTick();
    resolve({ records, totalCount: 3 });
    await pending;
    expect(runtime.accounts.value).toEqual([]);
    expect(runtime.revision.value).toBeNull();
    expect(api.preparePublishPlan).not.toHaveBeenCalled();
  });

  it("只用核验过的原图发起分享，关闭即释放且不会自动报告交接", async () => {
    await mount(frozen("12", "xiaohongshu.image.handoff"));
    const target = { ...plan.targets[0]!, resultStatus: "handoffReady", attemptId: "42", jobId: "45" };
    api.getPublishPlanResult.mockResolvedValue({ planId: plan.planId, targets: [target] });
    api.getPublishHandoffArtifact.mockResolvedValue({ ...target, planTargetId: target.targetId, planId: plan.planId,
      workspaceId: "7", media: [picture], fields: [{ key: "title", value: "标题" }], providerVerified: false, artifactHash: "b".repeat(64) });
    const share = vi.fn().mockResolvedValue(undefined);
    vi.stubGlobal("navigator", { share, canShare: () => true });
    runtime.openConfirmation();
    await runtime.confirm();
    expect(runtime.error.value).toBe("");
    expect(runtime.result.value?.targets[0]?.resultStatus).toBe("handoffReady");
    await runtime.loadHandoff("t12");
    expect(runtime.handoffError.value).toBe("");
    expect(runtime.canShareHandoff.value).toBe(true);
    await runtime.shareHandoff();
    expect(share).toHaveBeenCalledWith({ files: [expect.any(File)], text: "标题" });
    expect(api.acknowledgePublishHandoff).not.toHaveBeenCalled();
    await runtime.copyHandoffText();
    expect(runtime.handoffHint.value).toContain("手动复制");
    runtime.handoffMaterialsOpen.value = false;
    await nextTick();
    expect(runtime.handoffMediaUrls.value).toEqual([]);
    expect(runtime.canShareHandoff.value).toBe(false);
    expect(release).toHaveBeenCalled();
  });
});
