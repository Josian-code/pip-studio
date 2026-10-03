// @vitest-environment jsdom
import { createApp, defineComponent, nextTick, reactive, ref } from "vue";
import type { Ref } from "vue";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { usePublishPlanRuntime } from "./usePublishPlanRuntime";
import type { PublishHandoffArtifact, PublishPackageReview, PublishPlan, PublishPlanResult } from "../../api/publish-plan.api";
import type { ContentRevision } from "@/features/content/creation";
import type { PlatformAccountSummary } from "@/features/account";
import type { PublishSceneCapability } from "../../api/publish-capability.api";

const mocks = vi.hoisted(() => ({
  route: { query: {} as Record<string, string>, fullPath: "/publish/plan" },
  detail: vi.fn(), download: vi.fn(), report: vi.fn(), image: vi.fn(), revision: vi.fn(),
  plan: vi.fn(), result: vi.fn(), save: vi.fn(), hash: vi.fn(),
  createUrl: vi.fn(), revokeUrl: vi.fn(), decode: vi.fn(),
  accounts: vi.fn(), identity: vi.fn(), capability: vi.fn(), preparePlan: vi.fn(),
  currentPackage: vi.fn(), reviewPackage: vi.fn(),
  confirmPlan: vi.fn(),
}));
vi.mock("vue-router", () => ({ useRoute: () => mocks.route,
  useRouter: () => ({ push: vi.fn(), replace: vi.fn(), resolve: () => ({ fullPath: "/publish/plan" }) }) }));
vi.mock("@/features/account", () => ({ getPlatformAccountIdentity: mocks.identity, pagePlatformAccounts: mocks.accounts }));
vi.mock("@/features/content/creation", () => ({ getContentRevision: mocks.revision, downloadCreativeFile: mocks.save }));
vi.mock("@/features/material", () => ({ readImmutableImage: mocks.image }));
vi.mock("@/features/execution/command", () => ({ confirmCommand: vi.fn(), getCommandDetail: vi.fn() }));
vi.mock("@/shared/lib/notification", () => ({ appMessage: { success: vi.fn(), error: vi.fn() } }));
vi.mock("../../lib/handoffArtifact", () => ({ requireHandoffArtifactBytes: mocks.hash }));
vi.mock("../../api/publish-plan.api", async (original) => ({
  ...await original<typeof import("../../api/publish-plan.api")>(),
  getPublishHandoffArtifact: mocks.detail, downloadPublishHandoffArtifact: mocks.download,
  acknowledgePublishHandoff: mocks.report, getPublishPlan: mocks.plan, getPublishPlanResult: mocks.result,
  preparePublishPlan: mocks.preparePlan,
  confirmPublishPlan: mocks.confirmPlan,
  getCurrentPublishPackage: mocks.currentPackage, reviewPublishPackage: mocks.reviewPackage,
}));
vi.mock("../../api/publish-capability.api", async (original) => ({
  ...await original<typeof import("../../api/publish-capability.api")>(), getPublishCapability: mocks.capability,
}));

function deferred<T>() {
  let resolve!: (value: T) => void;
  const promise = new Promise<T>((done) => { resolve = done; });
  return { promise, resolve };
}

const originalPlan: PublishPlan = {
  planId: "101", workspaceId: "11", requestId: "original-request", version: "1", contentItemId: "21",
  contentBodyId: "22", bodyHash: "b".repeat(64), distributionIdentity: "original", status: "running",
  targets: ["31", "32"].map((id) => ({ targetId: id, version: "1", platformKey: `platform_${id}`,
    platformName: `Platform ${id}`, accountId: `4${id}`, accountName: `Account ${id}`, identityVersion: 1,
    sceneKey: `platform_${id}.image`, sceneVersion: "1",
    deliveryMode: "clientHandoff", deliveryAction: "handoff", publishPackageId: "51", observedClaim: null })),
};

function outcome(status = "handoffReady"): PublishPlanResult {
  return { planId: originalPlan.planId, planStatus: "running", targetCount: 2,
    targets: originalPlan.targets.map((target) => ({ targetId: target.targetId, platformKey: target.platformKey,
      platformName: `Platform ${target.targetId}`, accountId: target.accountId, accountName: `Account ${target.targetId}`,
      sceneKey: target.sceneKey, deliveryAction: "handoff", successMeaning: "handedOff", resultStatus: status,
      claimVersion: "1", jobId: `6${target.targetId}`, jobStatus: "completed", attemptId: `7${target.targetId}`,
      attemptStep: "handoffReady", receiptId: "81", receiptType: "handoffReady", providerReceiptId: null,
      externalRefId: null, startedTime: null, finishedTime: null })) };
}

function artifact(targetId = "31"): PublishHandoffArtifact {
  const target = originalPlan.targets.find((row) => row.targetId === targetId)!;
  return { artifactId: "9223372036854775807", artifactHash: "a".repeat(64), workspaceId: "11",
    planId: "101", planTargetId: targetId, attemptId: `7${targetId}`, jobId: `6${targetId}`, packageVersionId: "91",
    accountId: target.accountId, platformKey: target.platformKey, sceneKey: target.sceneKey, fields: [],
    media: [{ role: "images", position: 0, assetId: "111", checksum: "c".repeat(64),
      contentType: "image/png", sizeBytes: 3, width: 2, height: 3 }], providerVerified: false };
}

function manualAccount(): PlatformAccountSummary {
  return { id: "9011", workspaceId: "11", platformKey: "platform_11", platformName: "Platform 11",
    catalogAvailable: true, name: "Manual account", externalIdentityHint: "original account",
    authStatus: "authorized", active: false, topicPreview: [], topicCount: 0, audienceSummary: "",
    writingStyleSummary: "", configuredProfileDimensions: 0, profileDimensionCount: 1, defaultTheme: "" };
}

function manualScene(): PublishSceneCapability {
  return { sceneKey: "platform_11.images", name: "Images", contentType: "image", presentationSubtype: "imageGallery",
    deliveryMode: "serverApi", deliveryAction: "saveDraft", successMeaning: "draftSaved", disabled: false,
    sceneVersion: "7", ruleBundleId: "1011", ruleVersionNo: 1, ruleHash: "d".repeat(64),
    ruleAdapterKey: "compatible_image_adapter", adapter: null, canCreate: true, canPrepare: true, canSubmit: false,
    create: { status: "ready", blockedReasons: [], conditions: [] },
    prepare: { status: "ready", blockedReasons: [], conditions: [] },
    submit: { status: "conditional", blockedReasons: [], conditions: [{ code: "confirm", message: "Review required" }] } };
}

function frozenWork(): ContentRevision {
  return { contentItemId: "21", contentBodyId: "22", workspaceId: "11", creationAccountId: null,
    creationSceneKey: null, versionNo: 1, bodyVersion: "1", status: "frozen", bodyHash: originalPlan.bodyHash,
    briefVersionId: null, baseBodyId: null, frozenFromItemVersion: "1", generation: null,
    document: { schemaVersion: 4, contentType: "image", presentationSubtype: "imageGallery",
      title: "Original work", summary: "", markdown: "", media: [{ role: "gallery",
        assetId: "111", image: { schemaVersion: 1, checksum: "c".repeat(64), contentType: "image/png",
          sizeBytes: 3, width: 2, height: 3 } }] } };
}

function originalReview(): PublishPackageReview {
  const target = originalPlan.targets[0]!;
  return { packageVersionId: "91", planTargetId: target.targetId, payloadHash: "e".repeat(64), status: "ready",
    platformKey: target.platformKey, accountId: target.accountId, accountName: "Original account",
    identityBinding: "userReported", sceneKey: target.sceneKey, deliveryMode: "clientHandoff",
    deliveryAction: "handoff", ruleBundleId: "92", fieldsAccepted: true, missingRequiredFields: [],
    fields: [], editableFields: [], images: artifact().media, articleHtmlPreview: null };
}

describe("handoff materials and original report recovery", () => {
  let app: ReturnType<typeof createApp>;
  let host: HTMLDivElement;
  let runtime: ReturnType<typeof usePublishPlanRuntime>;
  let session: Ref<{ activeWorkspaceId: string; permissions: string[]; authenticated: boolean }>;

  beforeEach(async () => {
    vi.resetAllMocks();
    mocks.route.query = reactive({});
    mocks.detail.mockResolvedValue(artifact());
    mocks.currentPackage.mockResolvedValue({ packageVersionId: "91" });
    mocks.reviewPackage.mockResolvedValue(originalReview());
    mocks.image.mockResolvedValue(new Blob([new Uint8Array([1, 2, 3])], { type: "image/png" }));
    mocks.decode.mockResolvedValue(undefined);
    mocks.createUrl.mockImplementation(() => `blob:original-${mocks.createUrl.mock.calls.length}`);
    vi.stubGlobal("URL", { createObjectURL: mocks.createUrl, revokeObjectURL: mocks.revokeUrl });
    vi.stubGlobal("Image", class {
      src = "";
      naturalWidth = 2;
      naturalHeight = 3;
      decode = mocks.decode;
    });
    session = ref({ activeWorkspaceId: "11", permissions: ["publish.write"], authenticated: true });
    app = createApp(defineComponent({ setup() { runtime = usePublishPlanRuntime(); return () => null; } }));
    app.provide("shellSession", session);
    host = document.createElement("div");
    document.body.append(host);
    app.mount(host);
    await nextTick();
    runtime.plan.value = structuredClone(originalPlan);
    runtime.result.value = outcome();
  });

  afterEach(() => {
    app.unmount();
    host.remove();
    vi.unstubAllGlobals();
  });

  it.each(["workspaceId", "planTargetId", "attemptId", "jobId", "accountId"] as const)(
    "refuses materials with a different %s before reading images", async (field) => {
      mocks.detail.mockResolvedValue({ ...artifact(), [field]: "wrong" });
      await runtime.loadHandoff("31");
      expect(runtime.handoffError.value).not.toBe("");
      expect(runtime.canReportHandoff.value).toBe(false);
      expect(mocks.image).not.toHaveBeenCalled();
      expect(mocks.report).not.toHaveBeenCalled();
    });

  it("keeps original identity on a detail failure and does not allow reporting", async () => {
    mocks.detail.mockRejectedValue(new Error("permission denied"));
    await runtime.loadHandoff("31");
    expect(runtime.handoffTarget.value?.attemptId).toBe("731");
    expect(runtime.handoffError.value).toBe("permission denied");
    runtime.openHandoff("31");
    await runtime.acknowledgeHandoff();
    expect(mocks.report).not.toHaveBeenCalled();
  });

  it("discards an old target response after the user selected another target", async () => {
    const first = deferred<PublishHandoffArtifact>();
    mocks.detail.mockReturnValueOnce(first.promise).mockResolvedValueOnce(artifact("32"));
    const old = runtime.loadHandoff("31");
    await runtime.loadHandoff("32");
    first.resolve(artifact("31"));
    await old;
    expect(runtime.handoffArtifact.value?.planTargetId).toBe("32");
    expect(runtime.handoffMediaUrls.value).toHaveLength(1);
    expect(mocks.image).toHaveBeenCalledTimes(1);
  });

  it("revokes successful target URLs when the workspace changes", async () => {
    await runtime.loadHandoff("31");
    expect(runtime.canReportHandoff.value).toBe(true);
    session.value.activeWorkspaceId = "12";
    await nextTick();
    expect(runtime.handoffArtifact.value).toBeNull();
    expect(runtime.canReportHandoff.value).toBe(false);
    expect(mocks.revokeUrl).toHaveBeenCalledWith("blob:original-1");
  });

  it("discards pending image reads after a workspace switch", async () => {
    const bytes = deferred<Blob>();
    mocks.image.mockReturnValue(bytes.promise);
    const loading = runtime.loadHandoff("31");
    await nextTick();
    session.value.activeWorkspaceId = "12";
    await nextTick();
    bytes.resolve(new Blob([new Uint8Array([1, 2, 3])], { type: "image/png" }));
    await loading;
    expect(runtime.handoffArtifact.value).toBeNull();
    expect(mocks.createUrl).not.toHaveBeenCalled();
  });

  it("releases partial URLs after image decoding fails, retaining no reportable materials", async () => {
    mocks.decode.mockRejectedValue(new Error("damaged image"));
    await runtime.loadHandoff("31");
    expect(runtime.canReportHandoff.value).toBe(false);
    expect(mocks.revokeUrl).toHaveBeenCalledWith("blob:original-1");
    expect(runtime.handoffMediaUrls.value).toEqual([]);
  });

  it("refuses a hash-mismatched download without replacing the original locator", async () => {
    await runtime.loadHandoff("31");
    const blob = new Blob(['{"code":403}'], { type: "application/json" });
    mocks.download.mockResolvedValue(blob);
    mocks.hash.mockRejectedValue(new Error("wrong hash"));
    await runtime.downloadHandoffManifest();
    expect(mocks.hash).toHaveBeenCalledWith(blob, "a".repeat(64));
    expect(mocks.save).not.toHaveBeenCalled();
    expect(runtime.handoffTarget.value?.attemptId).toBe("731");
    expect(runtime.canReportHandoff.value).toBe(false);
  });

  it("downloads only the verified original Blob without regenerating JSON", async () => {
    await runtime.loadHandoff("31");
    const blob = new Blob(['{"id":9223372036854775807}'], { type: "application/json" });
    mocks.download.mockResolvedValue(blob);
    mocks.hash.mockResolvedValue(undefined);
    await runtime.downloadHandoffManifest();
    expect(mocks.save).toHaveBeenCalledWith(blob, "handoff-731.json", "application/json");
    expect(mocks.report).not.toHaveBeenCalled();
  });

  it("recovers a lost report by reading the original plan, not automatically posting again", async () => {
    await runtime.loadHandoff("31");
    mocks.report.mockRejectedValue(new Error("response lost"));
    runtime.openHandoff("31");
    await runtime.acknowledgeHandoff();
    expect(runtime.uncertain.value).not.toBe("");
    expect(runtime.canReportHandoff.value).toBe(false);
    expect(mocks.report).toHaveBeenCalledExactlyOnceWith({ workspaceId: "11", planId: "101",
      planTargetId: "31", attemptId: "731" });
    mocks.plan.mockResolvedValue(structuredClone(originalPlan));
    mocks.revision.mockResolvedValue({ status: "frozen", bodyHash: originalPlan.bodyHash });
    mocks.result.mockResolvedValue(outcome("handedOff"));
    mocks.route.query["planId"] = "101";
    await nextTick();
    await runtime.load();
    expect(runtime.result.value?.targets[0]?.resultStatus).toBe("handedOff");
    expect(runtime.uncertain.value).toBe("");
    expect(runtime.canReportHandoff.value).toBe(false);
    expect(mocks.report).toHaveBeenCalledTimes(1);
  });

  it.each(["running", "partial", "completed", "needsAttention"])(
    "reads the original %s confirmation result without repeating any POST", async (status) => {
      const data = { ...structuredClone(originalPlan), status };
      mocks.plan.mockResolvedValue(data);
      mocks.revision.mockResolvedValue({ status: "frozen", bodyHash: originalPlan.bodyHash });
      mocks.result.mockResolvedValue({ ...outcome("unknown"), planStatus: status });
      mocks.route.query["planId"] = "101";
      mocks.route.query["confirmationId"] = "11111111-2222-3333-4444-555555555555";
      await nextTick();
      await runtime.load();
      expect(runtime.result.value?.planStatus).toBe(status);
      expect(runtime.result.value?.targets[0]?.jobId).toBe("631");
      expect(runtime.result.value?.targets[0]?.attemptId).toBe("731");
      expect(runtime.readyToConfirm.value).toBe(false);
      await runtime.confirm();
      expect(mocks.confirmPlan).not.toHaveBeenCalled();
      expect(mocks.preparePlan).not.toHaveBeenCalled();
      expect(mocks.report).not.toHaveBeenCalled();
    },
  );

  it("keeps a recovered ready report idle until the user explicitly confirms again", async () => {
    await runtime.loadHandoff("31");
    mocks.report.mockRejectedValueOnce(new Error("response lost"));
    runtime.openHandoff("31");
    await runtime.acknowledgeHandoff();
    mocks.plan.mockResolvedValue(structuredClone(originalPlan));
    mocks.result.mockResolvedValue(outcome());
    mocks.revision.mockResolvedValue(frozenWork());
    mocks.route.query["planId"] = "101";
    await nextTick();
    await runtime.load();
    expect(mocks.report).toHaveBeenCalledTimes(1);
    expect(runtime.uncertain.value).toBe("");
    expect(runtime.canReportHandoff.value).toBe(false);
    await runtime.loadHandoff("31");
    expect(runtime.canReportHandoff.value).toBe(true);
    expect(mocks.report).toHaveBeenCalledTimes(1);
    mocks.report.mockResolvedValue({ planId: "101", planTargetId: "31", attemptId: "731", receiptId: "82",
      resultStatus: "handedOff", providerVerified: false });
    mocks.result.mockResolvedValue(outcome("handedOff"));
    runtime.openHandoff("31");
    await runtime.acknowledgeHandoff();
    expect(mocks.report).toHaveBeenCalledTimes(2);
    expect(mocks.report).toHaveBeenLastCalledWith({ workspaceId: "11", planId: "101", planTargetId: "31", attemptId: "731" });
    expect(runtime.canReportHandoff.value).toBe(false);
  });

  it("does not reopen report after ready recovery when original materials fail to reload", async () => {
    await runtime.loadHandoff("31");
    mocks.report.mockRejectedValue(new Error("response lost"));
    await runtime.acknowledgeHandoff();
    mocks.plan.mockResolvedValue(structuredClone(originalPlan));
    mocks.result.mockResolvedValue(outcome());
    mocks.revision.mockResolvedValue(frozenWork());
    mocks.route.query["planId"] = "101";
    await nextTick();
    await runtime.load();
    mocks.detail.mockRejectedValue(new Error("materials unavailable"));
    await runtime.loadHandoff("31");
    runtime.openHandoff("31");
    await runtime.acknowledgeHandoff();
    expect(runtime.canReportHandoff.value).toBe(false);
    expect(mocks.report).toHaveBeenCalledTimes(1);
    expect(runtime.handoffError.value).toBe("materials unavailable");
  });

  it.each([0, 10])("allows manual platform eleven when %i recommendations were returned", async (count) => {
    runtime.plan.value = null;
    runtime.result.value = null;
    runtime.revision.value = frozenWork();
    runtime.recommendations.value = Array.from({ length: count }, (_, index) => ({ accountId: `${8000 + index}`,
      platformKey: `platform_${index}`, platformName: `Platform ${index}`, accountName: "Recommended",
      audienceSummary: "", sceneKey: `platform_${index}.images`, sceneName: "Images", needsAttention: false,
      reasons: [], blockers: [] }));
    runtime.recommendationScan.value = { candidateLimit: 100, capabilityCheckLimit: 24, platformLimit: 10,
      scenePageSize: 50, scenePageLimit: 4, checkedAccounts: 24, checkedScenes: 24,
      candidateTruncated: true, capabilityTruncated: true, platformTruncated: count === 10,
      sceneTruncated: false, snapshotChanged: false, evaluatedAt: "2026-09-01T00:00:00Z" };
    expect(runtime.recommendationNotice.value).toContain("搜索");
    const account = manualAccount();
    mocks.accounts.mockResolvedValue({ records: [account], totalCount: 41 });
    mocks.capability.mockResolvedValue({ records: [manualScene()], totalCount: 1 });
    runtime.accountQuery.value = "Platform 11";
    await runtime.loadAccounts(3);
    expect(mocks.accounts).toHaveBeenCalledWith({ workspaceId: "11", query: "Platform 11", page: 3, size: 20 });
    expect(runtime.accounts.value[0]?.id).toBe(account.id);
    await runtime.chooseAccount(account);
    expect(mocks.capability).toHaveBeenCalledWith({ workspaceId: "11", accountId: account.id,
      contentBodyId: "22", contentType: "image", page: 1, size: 50 });
    runtime.addTarget();
    await runtime.chooseAccount({ ...account, id: "9012" });
    runtime.addTarget();
    expect(runtime.selectedTargets.value).toHaveLength(1);
    expect(runtime.error.value).toContain("同一平台");
    mocks.identity.mockResolvedValue({ id: account.id, platformKey: account.platformKey, identityVersion: 4 });
    mocks.preparePlan.mockResolvedValue({ ...structuredClone(originalPlan), status: "preparing" });
    await runtime.preparePlan();
    expect(mocks.preparePlan).toHaveBeenCalledOnce();
    expect(mocks.preparePlan).toHaveBeenCalledWith({ workspaceId: "11", requestId: expect.any(String),
      contentBodyId: "22", expectedBodyHash: originalPlan.bodyHash, targets: [{ accountId: account.id,
        expectedIdentityVersion: 4, sceneKey: "platform_11.images", expectedSceneVersion: "7" }] });
    expect(mocks.report).not.toHaveBeenCalled();
  });

  it("clears previous accounts and ignores late manual search on workspace change", async () => {
    const response = deferred<{ records: PlatformAccountSummary[]; totalCount: number }>();
    runtime.accounts.value = [manualAccount()];
    runtime.accountTotal.value = 41;
    runtime.accountPage.value = 3;
    mocks.accounts.mockReturnValue(response.promise);
    const old = runtime.loadAccounts(4);
    session.value.activeWorkspaceId = "12";
    await nextTick();
    expect(runtime.accounts.value).toEqual([]);
    expect(runtime.accountTotal.value).toBe(0);
    expect(runtime.accountPage.value).toBe(1);
    response.resolve({ records: [manualAccount()], totalCount: 41 });
    await old;
    expect(runtime.accounts.value).toEqual([]);
    expect(runtime.selectedTargets.value).toEqual([]);
    expect(mocks.preparePlan).not.toHaveBeenCalled();
  });
});
