import { computed, inject, onBeforeUnmount, ref, watch } from "vue";
import type { Ref } from "vue";
import { useRoute, useRouter } from "vue-router";
import { getPlatformAccountIdentity, pagePlatformAccounts } from "@/features/account";
import type { PlatformAccountSummary } from "@/features/account";
import { downloadCreativeFile, getContentRevision } from "@/features/content/creation";
import type { ContentRevision } from "@/features/content/creation";
import { readImmutableImage } from "@/features/material";
import { confirmCommand, getCommandDetail } from "@/features/execution/command";
import { appMessage } from "@/shared/lib/notification";
import { articlePackageDocument, reviewedArticleDocument } from "../../lib/articlePackagePreview";
import { recommendationNotice as scanNotice } from "../../lib/recommendationNotice";
import { requireHandoffArtifactBytes } from "../../lib/handoffArtifact";
import {
  clearRecommendationFeedback, getPublishCapability, getRecommendationFeedbackCount,
  markRecommendationNotSuitable, recommendPublishAccounts,
} from "../../api/publish-capability.api";
import type { PublishAccountRecommendation, PublishRecommendationScan, PublishSceneCapability } from "../../api/publish-capability.api";
import {
  confirmPublishPlan,
  excludePublishPlanTarget,
  getCurrentPublishPackage,
  getPublishPlan,
  getPublishPlanResult,
  preparePublishPackage,
  preparePublishPlan,
  repreparePublishPackage,
  recoverPublishPackage,
  previewArticlePackage,
  previewGalleryPackage,
  reviewPublishPackage,
  recoverPublishPlan,
  preparePublishReconciliation,
  recoverPublishReconciliation,
  executePublishReconciliation,
  acknowledgePublishHandoff,
  getPublishHandoffArtifact,
  downloadPublishHandoffArtifact,
} from "../../api/publish-plan.api";
import { packageRequestHash } from "../../lib/packageRequestHash";
import {
  clearPublishPackageRequest,
  readPublishPackageRequest,
  savePublishPackageRequest,
} from "../../lib/publishPackageRequestStorage";
import type {
  PublishArticlePreview, PublishGalleryPreview, PublishPackageReview, PublishPlan, PublishPlanResult, PublishPlanTarget,
  PublishReconciliationConfirmation,
  PublishHandoffArtifact,
} from "../../api/publish-plan.api";

type Session = { activeWorkspaceId: string | number | null; permissions: string[]; authenticated: boolean };
type AccountOption = Pick<PlatformAccountSummary, "id" | "platformKey" | "platformName" | "name" | "audienceSummary">;
type SelectedTarget = { account: AccountOption; scene: PublishSceneCapability };
type ReviewedTarget = { planId: string; planVersion: string; targetId: string; targetVersion: string;
  accountId: string; sceneKey: string; packageVersionId: string; payloadHash: string;
  executionContractHash: string | null;
  accountName: string; platformKey: string; deliveryAction: string; identityBinding: string };
/** 与服务端目标上限一致，不能一次无界读取空间账号或场景。 */
const MAX_PLAN_TARGETS = 50;
/** 单页场景数；候选仅由当前账号有效能力提供。 */
const SCENE_PAGE_SIZE = 50;
/** 微信原有专用预览与已接入的中立冻结包审阅共用最终确认门禁。 */
const ARTICLE_PREVIEW_SCENE = "wechat_mp.article.draft";
const GALLERY_PREVIEW_SCENE = "wechat_mp.newspic.draft";

function reviewableScene(scene: PublishSceneCapability) {
  return scene.sceneKey === ARTICLE_PREVIEW_SCENE
    || scene.sceneKey === GALLERY_PREVIEW_SCENE
    || (scene.contentType === "article" && scene.deliveryMode === "serverApi"
      && scene.adapter?.articleHtmlPreviewSupported === true)
    || (scene.contentType === "image" && scene.presentationSubtype === "imageGallery"
      && (scene.deliveryMode === "serverApi" || scene.deliveryMode === "clientHandoff"));
}

function completeGalleryReview(value: PublishPackageReview, original: ContentRevision) {
  const assets = original.document.media.map((image) => image.assetId);
  if (!assets.length || value.images.some((image) => !assets.includes(image.assetId))) return false;
  const roles = new Map<string, string[]>();
  for (const image of value.images) {
    const group = roles.get(image.role) ?? [];
    if (image.position !== group.length) return false;
    group.push(image.assetId);
    roles.set(image.role, group);
  }
  return [...roles.values()].some((group) =>
    group.length === assets.length && group.every((asset, index) => asset === assets[index]));
}

/** 发布计划页面仅持有当前页面临时预览资源；服务端计划、版本和结果才是业务事实。 */
export function usePublishPlanRuntime() {
  const route = useRoute();
  const router = useRouter();
  const shellSession = inject<Ref<Session | null> | null>("shellSession", null);
  const workspaceId = computed(() => String(shellSession?.value?.activeWorkspaceId ?? ""));
  const canWrite = computed(() => Boolean(shellSession?.value?.permissions?.includes("publish.write")));
  const bodyId = computed(() => typeof route.query["bodyId"] === "string" ? route.query["bodyId"] : "");
  const planId = computed(() => typeof route.query["planId"] === "string" ? route.query["planId"] : "");
  const requestId = computed(() => typeof route.query["requestId"] === "string" ? route.query["requestId"] : "");
  const packageRequestId = computed(() =>
    typeof route.query["packageRequestId"] === "string" ? route.query["packageRequestId"] : "");
  const confirmationId = computed(() => typeof route.query["confirmationId"] === "string" ? route.query["confirmationId"] : "");
  const packageVersionId = computed(() => typeof route.query["packageVersionId"] === "string" ? route.query["packageVersionId"] : "");
  const targetId = computed(() => typeof route.query["targetId"] === "string" ? route.query["targetId"] : "");
  const retryPlanId = computed(() => typeof route.query["retryPlanId"] === "string" ? route.query["retryPlanId"] : "");
  const retryTargetId = computed(() => typeof route.query["retryTargetId"] === "string" ? route.query["retryTargetId"] : "");
  const reconciliationRequestId = computed(() =>
    typeof route.query["reconciliationRequestId"] === "string" ? route.query["reconciliationRequestId"] : "");
  const reconciliationRouteTargetId = computed(() =>
    typeof route.query["reconciliationTargetId"] === "string" ? route.query["reconciliationTargetId"] : "");
  const busy = ref(false);
  const loading = ref(false);
  const error = ref("");
  const uncertain = ref("");
  // 原键存在时始终保留只读核对入口；未知结果不能从当前表单重建请求。
  const packageRecoveryAvailable = ref(false);
  const revision = ref<ContentRevision | null>(null);
  const plan = ref<PublishPlan | null>(null);
  const result = ref<PublishPlanResult | null>(null);
  const preview = ref<PublishArticlePreview | PublishGalleryPreview | null>(null);
  const review = ref<PublishPackageReview | null>(null);
  const reviewed = ref<Record<string, ReviewedTarget>>({});
  const selectedTargets = ref<SelectedTarget[]>([]);
  const selectedTargetId = ref("");
  const activeTarget = computed(() => plan.value?.targets.find((target) =>
    target.targetId === selectedTargetId.value) ?? plan.value?.targets[0] ?? null);
  const previewDoc = ref("");
  const coverUrl = ref("");
  const galleryUrls = ref<string[]>([]);
  const mediaUrls = ref<string[]>([]);
  const accountQuery = ref("");
  const accountPage = ref(1);
  const accountTotal = ref(0);
  const accounts = ref<PlatformAccountSummary[]>([]);
  const recommendations = ref<PublishAccountRecommendation[]>([]);
  const recommendationError = ref("");
  const recommendationScan = ref<PublishRecommendationScan | null>(null);
  const recommendationNotice = computed(() => scanNotice(recommendations.value.length, recommendationScan.value));
  const recommendationFeedbackCount = ref(0);
  const feedbackBusy = ref(false);
  const creationAccount = ref<AccountOption | null>(null);
  const creationAccountNotice = ref("");
  const selectedAccount = ref<AccountOption | null>(null);
  const scenes = ref<PublishSceneCapability[]>([]);
  const selectedScene = ref<PublishSceneCapability | null>(null);
  const scenePage = ref(1);
  const sceneTotal = ref(0);
  const editableValues = ref<Record<string, string>>({});
  const confirmOpen = ref(false);
  const excludeOpen = ref(false);
  const reconciliationOpen = ref(false);
  const reconciliationConfirmOpen = ref(false);
  const reconciliationTargetId = ref("");
  const reconciliationTarget = computed(() => result.value?.targets.find((target) =>
    target.targetId === reconciliationTargetId.value) ?? null);
  const reconciliationOutcome = ref<PublishReconciliationConfirmation["outcome"]>("effectConfirmed");
  const reconciliationEvidence = ref<PublishReconciliationConfirmation["evidenceSource"]>("platformConsole");
  const reconciliationReference = ref("");
  const reconciliationNote = ref("");
  const reconciliationPending = ref<PublishReconciliationConfirmation | null>(null);
  const handoffTargetId = ref("");
  const handoffOpen = ref(false);
  const handoffMaterialsOpen = ref(false);
  const handoffLoading = ref(false);
  const handoffError = ref("");
  const handoffArtifact = ref<PublishHandoffArtifact | null>(null);
  const handoffMediaUrls = ref<string[]>([]);
  const handoffTarget = computed(() => result.value?.targets.find((target) =>
    target.targetId === handoffTargetId.value) ?? null);
  const retryingTarget = ref("");
  let epoch = 0;
  let accountRequest = 0;
  let recommendationRequest = 0;
  let sceneRequest = 0;
  let previewRequest = 0;
  let internalLocation = "";
  let imageController = new AbortController();
  let imageUrls: string[] = [];
  let handoffRequest = 0;
  let handoffController = new AbortController();
  const canReportHandoff = computed(() => Boolean(canWrite.value && !busy.value && !loading.value
    && !handoffLoading.value && !handoffError.value && !uncertain.value
    && handoffArtifact.value?.planTargetId === handoffTarget.value?.targetId
    && handoffArtifact.value?.attemptId === handoffTarget.value?.attemptId
    && handoffTarget.value?.resultStatus === "handoffReady"
    && handoffMediaUrls.value.length > 0
    && handoffMediaUrls.value.length === handoffArtifact.value?.media.length));
  const pendingFieldChange = computed(() => {
    const current = review.value;
    return Boolean(current && current.planTargetId === activeTarget.value?.targetId
      && current.editableFields.some((field) =>
        (editableValues.value[field.key] ?? "") !== (current.fields.find((item) => item.key === field.key)?.value ?? "")));
  });
  const readyToConfirm = computed(() => Boolean(canWrite.value && !busy.value && !loading.value && !uncertain.value
    && !pendingFieldChange.value && plan.value?.status === "preparing"
    && plan.value.targets.length > 0 && !confirmationId.value
    && plan.value.targets.every((target) => {
      const accepted = reviewed.value[target.targetId];
      return target.publishPackageId && accepted && accepted.planId === plan.value?.planId
        && accepted.planVersion === plan.value?.version && accepted.targetVersion === target.version
        && accepted.accountId === target.accountId && accepted.platformKey === target.platformKey
        && accepted.sceneKey === target.sceneKey && accepted.deliveryAction === target.deliveryAction;
    })));
  const canReviewCurrent = computed(() => {
    const target = activeTarget.value;
    const value = review.value;
    const shown = preview.value;
    if (!target || !value || !canWrite.value || busy.value || loading.value || pendingFieldChange.value
        || plan.value?.status !== "preparing"
        || value.planTargetId !== target.targetId || value.accountId !== target.accountId
        || value.platformKey !== target.platformKey || value.sceneKey !== target.sceneKey
        || value.deliveryAction !== target.deliveryAction || value.status !== "ready"
        || !value.fieldsAccepted || value.missingRequiredFields.length
        || mediaUrls.value.length !== value.images.length || mediaUrls.value.some((url) => !url)) return false;
    if (target.sceneKey === ARTICLE_PREVIEW_SCENE) {
      return Boolean(shown && shown.packageVersionId === value.packageVersionId
        && shown.payloadHash === value.payloadHash && (shown.executionContractHash ?? null) === (value.executionContractHash ?? null) && previewDoc.value);
    }
    if (target.sceneKey === GALLERY_PREVIEW_SCENE)
      return Boolean(shown && shown.packageVersionId === value.packageVersionId
        && shown.payloadHash === value.payloadHash
        && (shown.executionContractHash ?? null) === (value.executionContractHash ?? null)
        && galleryUrls.value.length === value.images.length && galleryUrls.value.length > 0
        && galleryUrls.value.every(Boolean));
    if (revision.value?.document.contentType === "image"
        && revision.value.document.presentationSubtype === "imageGallery"
        && (value.deliveryMode === "serverApi" || value.deliveryMode === "clientHandoff"))
      return completeGalleryReview(value, revision.value);
    if (revision.value?.document.contentType === "article" && value.deliveryMode === "serverApi")
      return Boolean(previewDoc.value && value.articleHtmlPreview);
    return false;
  });
  const canExcludeCurrent = computed(() => Boolean(canWrite.value && !busy.value && !loading.value
    && !uncertain.value && !confirmationId.value && plan.value?.status === "preparing"
    && plan.value.targets.length > 1 && activeTarget.value));
  const canReprepareCurrent = computed(() => Boolean(canWrite.value && !busy.value && !loading.value
    && !uncertain.value && !confirmationId.value && plan.value?.status === "preparing"
    && review.value
    && review.value.planTargetId === activeTarget.value?.targetId
    && pendingFieldChange.value));
  const creationAccountChanged = computed(() => Boolean(creationAccount.value
    && (selectedTargets.value.length
      ? selectedTargets.value.every((target) => target.account.id !== creationAccount.value?.id)
      : selectedAccount.value && selectedAccount.value.id !== creationAccount.value.id)));

  function clearImages() {
    previewRequest++;
    imageController.abort();
    imageController = new AbortController();
    imageUrls.forEach((url) => URL.revokeObjectURL(url));
    imageUrls = [];
    previewDoc.value = "";
    coverUrl.value = "";
    galleryUrls.value = [];
    mediaUrls.value = [];
    preview.value = null;
    review.value = null;
    editableValues.value = {};
    confirmOpen.value = false;
    excludeOpen.value = false;
  }
  function fail(reason: unknown) {
    error.value = reason instanceof Error ? reason.message : "操作未完成，请重新读取。";
  }
  function check(context: number, workspace: string) {
    if (context !== epoch || workspace !== workspaceId.value) throw new Error("工作空间已变化，请重新读取。");
  }
  function canRetryFailedTarget(id: string) {
    const target = plan.value?.targets.find((item) => item.targetId === id);
    const outcome = result.value?.targets.find((item) => item.targetId === id);
    return Boolean(canWrite.value && target && outcome?.resultStatus === "failed"
      && target.observedClaim?.status === "released"
      && target.observedClaim.ownerTargetId === id
      && target.observedClaim.accountId === target.accountId);
  }
  async function retryFailedTarget(id: string) {
    if (!plan.value || !canRetryFailedTarget(id) || busy.value || loading.value || uncertain.value) return;
    await router.push({ path: "/publish/plan", query: {
      bodyId: plan.value.contentBodyId, retryPlanId: plan.value.planId, retryTargetId: id,
    } });
  }
  async function replaceQuery(values: Record<string, string | undefined>) {
    const target = { path: "/publish/plan", query: { ...route.query, ...values } };
    internalLocation = router.resolve(target).fullPath;
    try {
      await router.replace(target);
    } finally {
      internalLocation = "";
    }
  }
  async function recoverPackageRequest() {
    const workspace = workspaceId.value;
    const target = activeTarget.value;
    const request = packageRequestId.value;
    if (!workspace || !target || !request || busy.value || loading.value) return;
    packageRecoveryAvailable.value = true;
    const stored = readPublishPackageRequest({
      workspaceId: workspace,
      planTargetId: target.targetId,
      packageRequestId: request,
    });
    if (!stored) {
      uncertain.value = "原发布包请求的输入快照已丢失，不能用当前页面重建；请保留原请求键并人工核对。";
      return;
    }
    const context = epoch;
    loading.value = true;
    error.value = "";
    try {
      const recovery = await recoverPublishPackage({
        workspaceId: workspace, planTargetId: target.targetId, packageRequestId: request,
        requestHash: stored.requestHash, requestType: stored.requestType,
        expectedTargetVersion: stored.expectedTargetVersion,
        expectedCurrentVersionId: stored.expectedCurrentVersionId,
      });
      check(context, workspace);
      if (!recovery.observed || !recovery.version) {
        uncertain.value = "原发布包请求结果未知，请继续查询原请求，不能换键重发。";
        return;
      }
      if (!recovery.current) {
        uncertain.value = "已找到原发布包版本，但它已不是当前版本；请重新读取当前发布包，不能审阅或确认历史版本。";
        return;
      }
      packageRecoveryAvailable.value = false;
      uncertain.value = "";
      clearPublishPackageRequest({
        workspaceId: workspace,
        planTargetId: target.targetId,
        packageRequestId: request,
      });
      await replaceQuery({
        packageRequestId: undefined,
        packageVersionId: recovery.version.packageVersionId,
      });
      check(context, workspace);
      await loadPreview(context, workspace, target, recovery.version.packageVersionId);
    } catch (reason) {
      if (context === epoch) {
        fail(reason);
        uncertain.value = "原发布包请求恢复失败，请保留原请求键后重试查询。";
      }
    } finally {
      if (context === epoch) loading.value = false;
    }
  }
  async function loadAccounts(page = 1) {
    if (!workspaceId.value || busy.value) return;
    const context = epoch;
    const workspace = workspaceId.value;
    const request = ++accountRequest;
    loading.value = true;
    try {
      const data = await pagePlatformAccounts({ workspaceId: workspace, query: accountQuery.value.trim(), page, size: 20 });
      check(context, workspace);
      if (request !== accountRequest) return;
      accounts.value = data.records;
      accountTotal.value = data.totalCount;
      accountPage.value = page;
    } catch (reason) {
      if (context === epoch && request === accountRequest) fail(reason);
    } finally {
      if (context === epoch && request === accountRequest) loading.value = false;
    }
  }
  async function chooseAccount(account: AccountOption) {
    sceneRequest++;
    if (creationAccount.value && account.id !== creationAccount.value.id) creationAccountNotice.value = "";
    selectedAccount.value = account;
    selectedScene.value = null;
    scenes.value = [];
    scenePage.value = 1;
    sceneTotal.value = 0;
    await loadScenes(1);
  }
  async function chooseRecommendation(value: PublishAccountRecommendation) {
    if (value.needsAttention || loading.value || busy.value) return;
    await chooseAccount({ id: value.accountId, platformKey: value.platformKey,
      platformName: value.platformName, name: value.accountName, audienceSummary: value.audienceSummary });
    if (selectedAccount.value?.id !== value.accountId) return;
    const matched = scenes.value.find((scene) => scene.sceneKey === value.sceneKey);
    if (matched) selectedScene.value = matched;
    else await loadSceneByKey(value.sceneKey);
  }
  async function loadRecommendations(context: number, workspace: string, contentBodyId: string) {
    const request = ++recommendationRequest;
    recommendationError.value = "";
    recommendationScan.value = null;
    try {
      const [values, count] = await Promise.all([
        recommendPublishAccounts({ workspaceId: workspace, contentBodyId }),
        getRecommendationFeedbackCount({ workspaceId: workspace, contentBodyId }),
      ]);
      check(context, workspace);
      if (request !== recommendationRequest || revision.value?.contentBodyId !== contentBodyId || plan.value) return false;
      recommendations.value = values.records;
      recommendationScan.value = values.scan;
      recommendationFeedbackCount.value = count;
      return true;
    } catch (reason) {
      if (context === epoch && request === recommendationRequest
          && revision.value?.contentBodyId === contentBodyId && !plan.value) {
        recommendations.value = [];
        recommendationScan.value = null;
        recommendationFeedbackCount.value = 0;
        recommendationError.value = reason instanceof Error ? reason.message : "账号推荐暂不可用，请手动搜索。";
      }
      return false;
    }
  }
  async function markRecommendation(value: PublishAccountRecommendation) {
    const contentBodyId = revision.value?.contentBodyId;
    if (!contentBodyId || plan.value || !canWrite.value || busy.value || loading.value || feedbackBusy.value
        || !recommendations.value.some((item) => item.accountId === value.accountId)) return;
    const context = epoch;
    const workspace = workspaceId.value;
    feedbackBusy.value = true;
    recommendationRequest++;
    recommendationError.value = "";
    try {
      await markRecommendationNotSuitable({ workspaceId: workspace, contentBodyId, accountId: value.accountId });
      check(context, workspace);
      const refreshed = await loadRecommendations(context, workspace, contentBodyId);
      if (refreshed) appMessage.success("已从本稿推荐中移除；仍可手动搜索该账号。");
      else if (context === epoch) recommendationError.value = "反馈已记录，但推荐读取失败，请重新读取本稿。";
    } catch (reason) {
      if (context === epoch) {
        await loadRecommendations(context, workspace, contentBodyId);
        if (context === epoch) recommendationError.value = reason instanceof Error
          ? `反馈请求未确认，已重新读取：${reason.message}` : "反馈请求未确认，请重新读取本稿。";
      }
    } finally {
      if (context === epoch) feedbackBusy.value = false;
    }
  }
  async function clearFeedback() {
    const contentBodyId = revision.value?.contentBodyId;
    if (!contentBodyId || plan.value || !canWrite.value || busy.value || loading.value || feedbackBusy.value
        || recommendationFeedbackCount.value < 1) return;
    const context = epoch;
    const workspace = workspaceId.value;
    feedbackBusy.value = true;
    recommendationRequest++;
    recommendationError.value = "";
    try {
      await clearRecommendationFeedback({ workspaceId: workspace, contentBodyId });
      check(context, workspace);
      const refreshed = await loadRecommendations(context, workspace, contentBodyId);
      if (refreshed) appMessage.success("已重置本稿的账号推荐反馈。");
      else if (context === epoch) recommendationError.value = "反馈已重置，但推荐读取失败，请重新读取本稿。";
    } catch (reason) {
      if (context === epoch) {
        await loadRecommendations(context, workspace, contentBodyId);
        if (context === epoch) recommendationError.value = reason instanceof Error
          ? `重置请求未确认，已重新读取：${reason.message}` : "重置请求未确认，请重新读取本稿。";
      }
    } finally {
      if (context === epoch) feedbackBusy.value = false;
    }
  }
  async function loadScenes(page: number) {
    if (!selectedAccount.value || !revision.value || busy.value) return;
    const context = epoch;
    const workspace = workspaceId.value;
    const accountId = selectedAccount.value.id;
    const request = ++sceneRequest;
    error.value = "";
    loading.value = true;
    try {
      const data = await getPublishCapability({ workspaceId: workspace, accountId,
        contentBodyId: revision.value.contentBodyId, contentType: revision.value.document.contentType,
        page, size: SCENE_PAGE_SIZE });
      check(context, workspace);
      if (request !== sceneRequest || selectedAccount.value?.id !== accountId) return;
      scenePage.value = page;
      sceneTotal.value = data.totalCount;
      scenes.value = data.records.filter((item) => reviewableScene(item)
        && item.contentType === revision.value?.document.contentType
        && item.prepare.status !== "blocked" && item.submit.status !== "blocked");
      selectedScene.value = scenes.value[0] ?? null;
      if (!selectedScene.value) error.value = data.records.flatMap((item) => item.prepare.blockedReasons)
        .map((item) => item.message).join("；") || "当前页没有可准备并提交的图文或图片场景。";
    } catch (reason) {
      if (context === epoch && request === sceneRequest && selectedAccount.value?.id === accountId) fail(reason);
    } finally {
      if (context === epoch && request === sceneRequest) loading.value = false;
    }
  }
  async function loadSceneByKey(sceneKey: string) {
    if (!selectedAccount.value || !revision.value || busy.value) return false;
    const context = epoch;
    const workspace = workspaceId.value;
    const account = selectedAccount.value;
    const request = ++sceneRequest;
    selectedScene.value = null;
    error.value = "";
    loading.value = true;
    try {
      const data = await getPublishCapability({ workspaceId: workspace, accountId: account.id,
        sceneKey, contentBodyId: revision.value.contentBodyId, contentType: revision.value.document.contentType,
        page: 1, size: 1 });
      check(context, workspace);
      if (request !== sceneRequest || selectedAccount.value?.id !== account.id) return false;
      const scene = data.records.find((item) => item.sceneKey === sceneKey
        && reviewableScene(item) && item.contentType === revision.value?.document.contentType
        && item.prepare.status !== "blocked" && item.submit.status !== "blocked");
      if (!scene) {
        error.value = data.records.flatMap((item) => [...item.prepare.blockedReasons, ...item.submit.blockedReasons])
          .map((item) => item.message).join("；") || "目标场景当前不可准备或提交，请检查账号授权与平台规则。";
        return false;
      }
      if (!scenes.value.some((item) => item.sceneKey === sceneKey)) scenes.value = [...scenes.value, scene];
      selectedScene.value = scene;
      return true;
    } catch (reason) {
      if (context === epoch && request === sceneRequest && selectedAccount.value?.id === account.id) fail(reason);
      return false;
    } finally {
      if (context === epoch && request === sceneRequest) loading.value = false;
    }
  }
  function addTarget() {
    const account = selectedAccount.value;
    const scene = selectedScene.value;
    if (!account || !scene || !scene.sceneVersion || busy.value || !canWrite.value) return;
    if (selectedTargets.value.some((item) => item.account.platformKey === account.platformKey)) {
      error.value = "同一平台只能选择一个账号。请先移除原目标，再选择新账号。";
      return;
    }
    if (selectedTargets.value.length >= MAX_PLAN_TARGETS) {
      error.value = "一次最多选择 50 个平台目标。";
      return;
    }
    selectedTargets.value = [...selectedTargets.value, { account, scene }];
    error.value = "";
  }
  function removeTarget(platformKey: string) {
    if (busy.value) return;
    selectedTargets.value = selectedTargets.value.filter((item) => item.account.platformKey !== platformKey);
  }
  async function load() {
    const context = ++epoch;
    accountRequest++;
    recommendationRequest++;
    sceneRequest++;
    const workspace = workspaceId.value;
    clearImages();
    clearHandoff();
    reviewed.value = {};
    selectedTargets.value = [];
    selectedAccount.value = null;
    selectedScene.value = null;
    accounts.value = [];
    accountPage.value = 1;
    accountTotal.value = 0;
    scenes.value = [];
    retryingTarget.value = "";
    recommendations.value = [];
    recommendationScan.value = null;
    recommendationError.value = "";
    recommendationFeedbackCount.value = 0;
    feedbackBusy.value = false;
    creationAccount.value = null;
    creationAccountNotice.value = "";
    selectedTargetId.value = targetId.value;
    revision.value = null;
    plan.value = null;
    result.value = null;
    reconciliationOpen.value = false;
    reconciliationConfirmOpen.value = false;
    reconciliationPending.value = null;
    handoffTargetId.value = "";
    handoffOpen.value = false;
    reconciliationTargetId.value = reconciliationRouteTargetId.value;
    error.value = "";
    uncertain.value = "";
    packageRecoveryAvailable.value = false;
    if (!workspace || !shellSession?.value?.authenticated) return;
    loading.value = true;
    try {
      if (planId.value) {
        const data = await getPublishPlan({ workspaceId: workspace, planId: planId.value });
        check(context, workspace);
        plan.value = data;
        const frozen = await getContentRevision({ workspaceId: workspace, contentBodyId: data.contentBodyId });
        check(context, workspace);
        if (frozen.status !== "frozen" || frozen.bodyHash !== data.bodyHash)
          throw new Error("计划引用的定稿已变化，请重新读取。");
        revision.value = frozen;
        let recoveredPackage = false;
        if (packageRequestId.value && activeTarget.value) {
          packageRecoveryAvailable.value = true;
          const stored = readPublishPackageRequest({
            workspaceId: workspace,
            planTargetId: activeTarget.value.targetId,
            packageRequestId: packageRequestId.value,
          });
          if (!stored) {
            uncertain.value = "原发布包请求的输入快照已丢失，不能用当前页面重建；请保留原请求键并人工核对。";
            return;
          }
          const recovery = await recoverPublishPackage({
            workspaceId: workspace,
            planTargetId: activeTarget.value.targetId,
            packageRequestId: packageRequestId.value,
            requestHash: stored.requestHash,
            requestType: stored.requestType,
            expectedTargetVersion: stored.expectedTargetVersion,
            expectedCurrentVersionId: stored.expectedCurrentVersionId,
          });
          check(context, workspace);
          if (!recovery.observed || !recovery.version) {
            uncertain.value = "原发布包请求结果未知，请继续查询原请求，不能换键重发。";
            return;
          }
          if (!recovery.current) {
            uncertain.value = "已找到原发布包版本，但它已不是当前版本；请重新读取当前发布包，不能审阅或确认历史版本。";
            return;
          }
          clearPublishPackageRequest({
            workspaceId: workspace,
            planTargetId: activeTarget.value.targetId,
            packageRequestId: packageRequestId.value,
          });
          recoveredPackage = true;
          packageRecoveryAvailable.value = false;
          await replaceQuery({
            packageRequestId: undefined,
            packageVersionId: recovery.version.packageVersionId,
          });
          check(context, workspace);
          await loadPreview(context, workspace, activeTarget.value, recovery.version.packageVersionId);
        }
        if (data.status !== "preparing") {
          result.value = await getPublishPlanResult({ workspaceId: workspace, planId: data.planId });
          check(context, workspace);
          const target = activeTarget.value;
          if (!recoveredPackage && target && result.value.targets.some((row) => row.targetId === target.targetId
                && row.resultStatus === "handoffReady") && target.publishPackageId) {
            const current = await getCurrentPublishPackage({ workspaceId: workspace,
              planTargetId: target.targetId });
            check(context, workspace);
            await loadPreview(context, workspace, target, current.packageVersionId);
          }
        } else {
          if (route.query["confirmationId"]) {
            result.value = await getPublishPlanResult({ workspaceId: workspace, planId: data.planId });
            check(context, workspace);
            uncertain.value = "原确认请求可能仍在处理，请仅查询计划结果，不要重复提交。";
          }
          const target = activeTarget.value;
          if (!recoveredPackage && target?.publishPackageId) {
            const current = await getCurrentPublishPackage({ workspaceId: workspace,
              planTargetId: target.targetId });
            check(context, workspace);
            await loadPreview(context, workspace, target, current.packageVersionId);
          }
        }
        if (reconciliationRequestId.value) {
          const recovery = await recoverPublishReconciliation({
            workspaceId: workspace, idempotencyKey: reconciliationRequestId.value,
          });
          check(context, workspace);
          if (!recovery.observed || !recovery.confirmation) {
            uncertain.value = "原人工核对请求尚未观察到；请稍后重新读取，不要换键重复提交。";
          } else {
            const target = result.value?.targets.find((item) =>
              item.targetId === reconciliationTargetId.value
              && item.attemptId === recovery.confirmation?.publishAttemptId);
            if (!target) throw new Error("原人工核对请求与本计划目标不一致，请核查原请求。");
            if (recovery.confirmation.status === "succeeded") {
              await replaceQuery({ reconciliationRequestId: undefined, reconciliationTargetId: undefined });
              check(context, workspace);
              await load();
              return;
            }
            reconciliationPending.value = recovery.confirmation;
          }
        }
      } else if (requestId.value) {
        const recovery = await recoverPublishPlan({ workspaceId: workspace, requestId: requestId.value });
        check(context, workspace);
        if (recovery.observed && recovery.plan) {
          await replaceQuery({ planId: recovery.plan.planId });
          check(context, workspace);
          await load();
        } else {
          uncertain.value = "原请求尚未观察到结果，不能证明未创建；请稍后重新查询，不要创建新请求。";
        }
      } else if (bodyId.value) {
        const data = await getContentRevision({ workspaceId: workspace, contentBodyId: bodyId.value });
        check(context, workspace);
        if (data.status !== "frozen" || !["article", "image"].includes(data.document.contentType))
          throw new Error("只有已冻结的图文或图片作品可以准备当前平台发布包。");
        revision.value = data;
        await loadAccounts();
        check(context, workspace);
        await loadRecommendations(context, workspace, data.contentBodyId);
        check(context, workspace);
        if (retryPlanId.value || retryTargetId.value) {
          if (!retryPlanId.value || !retryTargetId.value) throw new Error("原失败目标定位不完整。");
          const previous = await getPublishPlan({ workspaceId: workspace, planId: retryPlanId.value });
          check(context, workspace);
          if (previous.contentBodyId !== data.contentBodyId || previous.bodyHash !== data.bodyHash)
            throw new Error("原计划与当前冻结作品不一致。");
          const previousResult = await getPublishPlanResult({ workspaceId: workspace, planId: previous.planId });
          check(context, workspace);
          const target = previous.targets.find((item) => item.targetId === retryTargetId.value);
          const outcome = previousResult.targets.find((item) => item.targetId === retryTargetId.value);
          if (!target || outcome?.resultStatus !== "failed" || target.observedClaim?.status !== "released"
              || target.observedClaim.ownerTargetId !== target.targetId
              || target.observedClaim.accountId !== target.accountId)
            throw new Error("原目标不再处于可重新准备状态，请查看最新发布结果。");
          const identity = await getPlatformAccountIdentity({ workspaceId: workspace, accountId: target.accountId });
          check(context, workspace);
          if (identity.platformKey !== target.platformKey)
            throw new Error("原账号的平台身份已变化，请重新选择。");
          retryingTarget.value = target.targetId;
          await chooseAccount({ id: identity.id, name: identity.name, platformKey: identity.platformKey,
            platformName: identity.platformKey, audienceSummary: "" });
          check(context, workspace);
          if (await loadSceneByKey(target.sceneKey)) {
            check(context, workspace);
            addTarget();
          }
        } else if (data.creationAccountId) {
          try {
            const identity = await getPlatformAccountIdentity({
              workspaceId: workspace, accountId: data.creationAccountId,
            });
            check(context, workspace);
            if (identity.id !== data.creationAccountId || identity.workspaceId !== workspace)
              throw new Error("原创作账号的归属已变化，请核对作品与账号。");
            creationAccount.value = { id: identity.id, platformKey: identity.platformKey,
              platformName: identity.platformKey, name: identity.name, audienceSummary: "" };
            await chooseAccount(creationAccount.value);
            check(context, workspace);
            if (data.creationSceneKey) {
              if (await loadSceneByKey(data.creationSceneKey)) {
                check(context, workspace);
                addTarget();
              } else {
                check(context, workspace);
                creationAccountNotice.value = "原创作场景当前不可用；请核对账号授权和平台规则，再明确选择其他场景。";
              }
            } else if (scenes.value.length) {
              selectedScene.value = null;
              creationAccountNotice.value = "作品未记录原创作场景，请明确选择本次交付场景。";
            } else {
              creationAccountNotice.value = "原创作账号当前没有可用的交付场景；请检查授权和规则，或明确改选账号。";
            }
          } catch (reason) {
            check(context, workspace);
            creationAccountNotice.value = reason instanceof Error
              ? `无法恢复原创作账号：${reason.message}` : "无法恢复原创作账号，请核对账号归属和授权。";
          }
        }
      }
    } catch (reason) {
      if (context === epoch) fail(reason);
    } finally {
      if (context === epoch) loading.value = false;
    }
  }
  async function loadPreview(context: number, workspace: string, target: PublishPlanTarget, versionId: string) {
    clearImages();
    const request = previewRequest;
    if (revision.value?.document.contentType !== "article" && revision.value?.document.contentType !== "image")
      throw new Error("冻结成品形式未接入当前预览。");
    const query = { workspaceId: workspace, planTargetId: target.targetId, packageVersionId: versionId };
    const summary = await reviewPublishPackage(query);
    check(context, workspace);
    if (request !== previewRequest) return;
    if (summary.accountId !== target.accountId || summary.planTargetId !== target.targetId
        || summary.platformKey !== target.platformKey || summary.sceneKey !== target.sceneKey
        || summary.deliveryAction !== target.deliveryAction || summary.packageVersionId !== versionId)
      throw new Error("包与当前目标或账号不一致。");
    const wechatArticle = target.sceneKey === ARTICLE_PREVIEW_SCENE;
    const wechatGallery = target.sceneKey === GALLERY_PREVIEW_SCENE;
    const value = wechatGallery ? await previewGalleryPackage(query)
      : wechatArticle ? await previewArticlePackage(query) : null;
    check(context, workspace);
    if (request !== previewRequest) return;
    if (value && (value.packageVersionId !== versionId || value.payloadHash !== summary.payloadHash
        || (value.executionContractHash ?? null) !== (summary.executionContractHash ?? null)
        || value.accountId !== summary.accountId || value.planTargetId !== target.targetId
        || value.platformKey !== summary.platformKey || value.sceneKey !== summary.sceneKey
        || value.deliveryAction !== summary.deliveryAction || value.identityBinding !== summary.identityBinding
        || value.status !== summary.status || value.fieldsAccepted !== summary.fieldsAccepted
        || value.ruleBundleId !== summary.ruleBundleId || value.images.length !== summary.images.length
        || value.images.some((image, index) => {
          const expected = summary.images[index];
          return !expected || expected.role !== (wechatGallery ? "images" : (image as PublishArticlePreview["images"][number]).role)
            || expected.position !== image.position || expected.assetId !== image.assetId
            || expected.checksum !== image.checksum || expected.contentType !== image.contentType
            || expected.sizeBytes !== image.sizeBytes || expected.width !== image.width || expected.height !== image.height;
        }))) throw new Error("平台专用预览与冻结包不一致。");
    const urls = new Map<string, string>();
    const controller = imageController;
    for (const image of summary.images) {
      if (image.contentType !== "image/jpeg" && image.contentType !== "image/png")
        throw new Error("当前图片格式不能安全预览，请先处理该目标。");
      if (urls.has(image.assetId)) continue;
      const blob = await readImmutableImage({ ...image, contentType: image.contentType,
        schemaVersion: 1, workspaceId: workspace }, controller.signal);
      check(context, workspace);
      if (request !== previewRequest) return;
      const url = URL.createObjectURL(blob);
      urls.set(image.assetId, url);
      imageUrls.push(url);
      const decoded = new Image();
      decoded.src = url;
      await decoded.decode().catch(() => {
        throw new Error("冻结图片无法解码，请重新读取或处理该目标。");
      });
      check(context, workspace);
      if (request !== previewRequest) return;
      if (decoded.naturalWidth !== image.width || decoded.naturalHeight !== image.height)
        throw new Error("冻结图片尺寸与预览字节不一致，请重新读取。");
    }
    mediaUrls.value = summary.images.map((image) => urls.get(image.assetId) ?? "");
    if (mediaUrls.value.some((url) => !url)) throw new Error("平台图片读取不完整。");
    if (wechatGallery && value) {
      if (!value.images.length || value.images.some((image, index) => image.position !== index))
        throw new Error("图集图片顺序与冻结包不一致，请重新读取。");
      galleryUrls.value = value.images.map((image) => urls.get(image.assetId) ?? "");
      if (galleryUrls.value.some((url) => !url)) throw new Error("图集原图读取不完整。");
    } else if (wechatArticle && value) {
      const article = value as PublishArticlePreview;
      const cover = article.images.find((image) => image.role === "cover");
      previewDoc.value = articlePackageDocument(article, urls);
      coverUrl.value = cover ? urls.get(cover.assetId) ?? "" : "";
    } else if (revision.value?.document.contentType === "article"
        && summary.deliveryMode === "serverApi" && summary.articleHtmlPreview) {
      previewDoc.value = reviewedArticleDocument(summary, urls);
      const cover = summary.images.find((image) => image.role === "cover");
      coverUrl.value = cover ? urls.get(cover.assetId) ?? "" : "";
    }
    preview.value = value;
    review.value = summary;
    editableValues.value = Object.fromEntries(summary.editableFields.map((field) =>
      [field.key, summary.fields.find((item) => item.key === field.key)?.value ?? ""]));
    const previous = reviewed.value[target.targetId];
    if (previous && (previous.packageVersionId !== versionId || previous.payloadHash !== summary.payloadHash
        || previous.executionContractHash !== (summary.executionContractHash ?? null)
        || previous.targetVersion !== target.version)) {
      const next = { ...reviewed.value };
      delete next[target.targetId];
      reviewed.value = next;
    }
  }
  function markReviewed() {
    const target = activeTarget.value;
    const value = review.value;
    if (!canReviewCurrent.value || !target || !value || !plan.value) return;
    reviewed.value = { ...reviewed.value, [target.targetId]: {
      planId: plan.value.planId, planVersion: plan.value.version,
      targetId: target.targetId, targetVersion: target.version, accountId: target.accountId,
      packageVersionId: value.packageVersionId, payloadHash: value.payloadHash, accountName: value.accountName,
      executionContractHash: value.executionContractHash ?? null,
      platformKey: target.platformKey, sceneKey: target.sceneKey,
      deliveryAction: target.deliveryAction, identityBinding: value.identityBinding,
    } };
  }
  async function selectPlanTarget(id: string) {
    const target = plan.value?.targets.find((item) => item.targetId === id);
    if (!target || busy.value || loading.value || selectedTargetId.value === id) return;
    const context = epoch;
    const workspace = workspaceId.value;
    selectedTargetId.value = id;
    clearHandoff();
    clearImages();
    error.value = "";
    const handoffReady = result.value?.targets.some((row) =>
      row.targetId === id && row.resultStatus === "handoffReady");
    if (!target.publishPackageId || plan.value?.status !== "preparing" && !handoffReady) return;
    loading.value = true;
    try {
      const current = await getCurrentPublishPackage({ workspaceId: workspace, planTargetId: target.targetId });
      check(context, workspace);
      if (current.publishPackageId !== target.publishPackageId
          || current.platformKey !== target.platformKey || current.sceneKey !== target.sceneKey)
        throw new Error("当前包版本与目标不一致，请重新读取计划。");
      if (selectedTargetId.value === id) await loadPreview(context, workspace, target, current.packageVersionId);
    } catch (reason) {
      if (context === epoch && selectedTargetId.value === id) {
        const next = { ...reviewed.value };
        delete next[id];
        reviewed.value = next;
        fail(reason);
      }
    } finally {
      if (context === epoch) loading.value = false;
    }
  }
  async function preparePlan() {
    if (busy.value || !canWrite.value || !revision.value || !selectedTargets.value.length || requestId.value) return;
    const context = epoch;
    const workspace = workspaceId.value;
    busy.value = true;
    error.value = "";
    try {
      const targets = [];
      for (const selection of selectedTargets.value) {
        const identity = await getPlatformAccountIdentity({ workspaceId: workspace, accountId: selection.account.id });
        check(context, workspace);
        if (!selection.scene.sceneVersion || identity.id !== selection.account.id
            || identity.platformKey !== selection.account.platformKey)
          throw new Error("账号或场景已经变化，请重新选择。");
        targets.push({ accountId: identity.id, expectedIdentityVersion: identity.identityVersion,
          sceneKey: selection.scene.sceneKey, expectedSceneVersion: selection.scene.sceneVersion });
      }
      const id = crypto.randomUUID();
      await replaceQuery({ requestId: id });
      check(context, workspace);
      const data = await preparePublishPlan({
        workspaceId: workspace, requestId: id, contentBodyId: revision.value.contentBodyId,
        expectedBodyHash: revision.value.bodyHash,
        targets,
      });
      check(context, workspace);
      plan.value = data;
      await replaceQuery({ planId: data.planId });
    } catch (reason) {
      if (context === epoch) {
        fail(reason);
        uncertain.value = requestId.value ? "计划请求结果不确定。请用原请求键查询，勿换键重复创建。" : "";
      }
    } finally {
      if (context === epoch) busy.value = false;
    }
  }
  async function preparePackage() {
    if (busy.value || uncertain.value || !canWrite.value
      || plan.value?.status !== "preparing" || !activeTarget.value
      || activeTarget.value.publishPackageId) return;
    const context = epoch;
    const workspace = workspaceId.value;
    const target = activeTarget.value;
    busy.value = true;
    error.value = "";
    const packageRequest = packageRequestId.value || crypto.randomUUID();
    const stored = packageRequestId.value
      ? readPublishPackageRequest({
        workspaceId: workspace,
        planTargetId: target.targetId,
        packageRequestId: packageRequestId.value,
      })
      : null;
    if (packageRequestId.value && (!stored || stored.requestType !== "prepare"
        || stored.planId !== plan.value.planId || stored.planTargetId !== target.targetId)) {
      busy.value = false;
      uncertain.value = "原发布包请求的输入快照已丢失，只能查询原请求，不能用当前表单重试。";
      return;
    }
    const expectedTargetVersion = stored?.expectedTargetVersion ?? target.version;
    const payloadJson = stored?.payloadJson ?? JSON.stringify({ fields: {} });
    try {
      const requestHash = stored?.requestHash ?? await packageRequestHash({
        requestType: "prepare",
        workspaceId: workspace,
        planTargetId: target.targetId,
        expectedTargetVersion,
        payloadJson,
      });
      check(context, workspace);
      savePublishPackageRequest({
        workspaceId: workspace,
        planId: plan.value.planId,
        planTargetId: target.targetId,
        packageRequestId: packageRequest,
        requestType: "prepare",
        expectedTargetVersion,
        expectedCurrentVersionId: null,
        requestHash,
        payloadJson,
      });
      await replaceQuery({ targetId: target.targetId, packageRequestId: packageRequest });
      check(context, workspace);
      const value = await preparePublishPackage({
        workspaceId: workspace, planTargetId: target.targetId, expectedTargetVersion,
        packageRequestId: packageRequest, requestHash, payloadJson,
      });
      check(context, workspace);
      const data = await getPublishPlan({ workspaceId: workspace, planId: plan.value.planId });
      check(context, workspace);
      plan.value = data;
      const updated = data.targets.find((item) => item.targetId === target.targetId);
      if (!updated || updated.publishPackageId !== value.publishPackageId)
        throw new Error("目标发布包未能关联到原计划，请重新读取。");
      clearPublishPackageRequest({
        workspaceId: workspace,
        planTargetId: target.targetId,
        packageRequestId: packageRequest,
      });
      await replaceQuery({ packageRequestId: undefined, packageVersionId: value.packageVersionId });
      check(context, workspace);
      await loadPreview(context, workspace, updated, value.packageVersionId);
    } catch (reason) {
      if (context === epoch) {
        fail(reason);
        packageRecoveryAvailable.value = true;
        uncertain.value = "发布包准备结果可能已写入。请重新读取计划；不要重复准备。";
      }
    } finally {
      if (context === epoch) busy.value = false;
    }
  }
  async function repreparePackage() {
    const target = activeTarget.value;
    const currentPlan = plan.value;
    const currentReview = review.value;
    if (!canReprepareCurrent.value || !target || !currentPlan || !currentReview) return;
    const context = epoch;
    const workspace = workspaceId.value;
    busy.value = true;
    error.value = "";
    const packageRequest = packageRequestId.value || crypto.randomUUID();
    const stored = packageRequestId.value
      ? readPublishPackageRequest({
        workspaceId: workspace,
        planTargetId: target.targetId,
        packageRequestId: packageRequestId.value,
      })
      : null;
    if (packageRequestId.value && (!stored || stored.requestType !== "reprepare"
        || stored.planId !== currentPlan.planId || stored.planTargetId !== target.targetId)) {
      busy.value = false;
      uncertain.value = "原重新准备请求的输入快照已丢失，只能查询原请求，不能用当前表单重试。";
      return;
    }
    const expectedTargetVersion = stored?.expectedTargetVersion ?? target.version;
    const expectedCurrentVersionId = stored?.expectedCurrentVersionId ?? currentReview.packageVersionId;
    const payloadJson = stored?.payloadJson ?? JSON.stringify({ fields: Object.fromEntries(currentReview.editableFields
      .filter((field) => currentReview.fields.some((item) => item.key === field.key)
        || Boolean(editableValues.value[field.key]))
      .map((field) => [field.key, editableValues.value[field.key] ?? ""])) });
    try {
      const requestHash = stored?.requestHash ?? await packageRequestHash({
        requestType: "reprepare",
        workspaceId: workspace,
        planTargetId: target.targetId,
        expectedTargetVersion,
        expectedCurrentVersionId,
        payloadJson,
      });
      check(context, workspace);
      savePublishPackageRequest({
        workspaceId: workspace,
        planId: currentPlan.planId,
        planTargetId: target.targetId,
        packageRequestId: packageRequest,
        requestType: "reprepare",
        expectedTargetVersion,
        expectedCurrentVersionId,
        requestHash,
        payloadJson,
      });
      await replaceQuery({ targetId: target.targetId, packageRequestId: packageRequest });
      check(context, workspace);
      await repreparePublishPackage({
        workspaceId: workspace, planTargetId: target.targetId, expectedTargetVersion,
        expectedCurrentVersionId,
        packageRequestId: packageRequest, requestHash, payloadJson,
      });
      check(context, workspace);
      clearPublishPackageRequest({
        workspaceId: workspace,
        planTargetId: target.targetId,
        packageRequestId: packageRequest,
      });
      await replaceQuery({ packageRequestId: undefined });
      check(context, workspace);
      busy.value = false;
      await load();
    } catch (reason) {
      if (context === epoch) {
        fail(reason);
        packageRecoveryAvailable.value = true;
        uncertain.value = "重新准备的结果可能未知。请读取当前发布包，不要重复提交。";
      }
    } finally {
      if (context === epoch) busy.value = false;
    }
  }
  async function excludeTarget() {
    const target = activeTarget.value;
    const currentPlan = plan.value;
    if (!canExcludeCurrent.value || !target || !currentPlan) return;
    const context = epoch;
    const workspace = workspaceId.value;
    excludeOpen.value = false;
    busy.value = true;
    error.value = "";
    try {
      await excludePublishPlanTarget({
        workspaceId: workspace, planId: currentPlan.planId, expectedPlanVersion: currentPlan.version,
        targetId: target.targetId, expectedTargetVersion: target.version,
      });
      check(context, workspace);
      await replaceQuery({ targetId: undefined, packageVersionId: undefined });
      check(context, workspace);
      busy.value = false;
      await load();
    } catch (reason) {
      if (context === epoch) {
        fail(reason);
        uncertain.value = "移出目标的结果可能未知；请重新读取原计划核对目标集合，不要重复提交。";
      }
    } finally {
      if (context === epoch) busy.value = false;
    }
  }
  async function confirm() {
    if (busy.value || !readyToConfirm.value || !plan.value) return;
    const context = epoch;
    const workspace = workspaceId.value;
    const targets = plan.value.targets.map((target) => {
      const value = reviewed.value[target.targetId];
      if (!value) throw new Error("仍有目标尚未审阅。");
      return { targetId: target.targetId, expectedTargetVersion: target.version,
        packageVersionId: value.packageVersionId, expectedPayloadHash: value.payloadHash,
        ...(value.executionContractHash ? { expectedExecutionContractHash: value.executionContractHash } : {}) };
    });
    confirmOpen.value = false;
    busy.value = true;
    error.value = "";
    try {
      const id = typeof route.query["confirmationId"] === "string" ? route.query["confirmationId"] : crypto.randomUUID();
      await replaceQuery({ confirmationId: id });
      check(context, workspace);
      await confirmPublishPlan({
        workspaceId: workspace, planId: plan.value.planId, expectedPlanVersion: plan.value.version,
        confirmationId: id,
        targets,
      });
      check(context, workspace);
      appMessage.success("已提交发布任务；各平台实际结果请查看目标状态。");
      busy.value = false;
      await load();
    } catch (reason) {
      if (context === epoch) {
        fail(reason);
        uncertain.value = "确认请求结果可能未知，请先查询计划和任务结果，勿重复提交。";
      }
    } finally {
      if (context === epoch) busy.value = false;
    }
  }
  function openReconciliation(id: string) {
    const target = result.value?.targets.find((item) => item.targetId === id);
    if (!canWrite.value || busy.value || loading.value || !target || target.resultStatus !== "unknown"
        || !target.attemptId || !target.claimVersion) return;
    if (reconciliationPending.value || reconciliationRequestId.value) {
      if (reconciliationTargetId.value === id && reconciliationPending.value)
        reconciliationConfirmOpen.value = true;
      return;
    }
    reconciliationTargetId.value = id;
    reconciliationOutcome.value = "effectConfirmed";
    reconciliationEvidence.value = "platformConsole";
    reconciliationReference.value = "";
    reconciliationNote.value = "";
    reconciliationOpen.value = true;
  }
  async function prepareReconciliation() {
    const target = reconciliationTarget.value;
    const version = Number(target?.claimVersion);
    if (!target || target.resultStatus !== "unknown" || !target.attemptId
        || !Number.isSafeInteger(version) || version <= 0 || busy.value || !canWrite.value
        || reconciliationRequestId.value || reconciliationPending.value) return;
    if (!reconciliationReference.value.trim() && !reconciliationNote.value.trim()) {
      error.value = "请填写工单引用或人工核对摘要。";
      return;
    }
    const context = epoch;
    const workspace = workspaceId.value;
    const id = crypto.randomUUID();
    busy.value = true;
    error.value = "";
    try {
      await replaceQuery({ reconciliationRequestId: id, reconciliationTargetId: target.targetId });
      check(context, workspace);
      const value = await preparePublishReconciliation({
        workspaceId: workspace, publishAttemptId: target.attemptId, expectedClaimVersion: version,
        outcome: reconciliationOutcome.value, evidenceSource: reconciliationEvidence.value,
        evidenceReference: reconciliationReference.value.trim(), note: reconciliationNote.value.trim(),
        idempotencyKey: id,
      });
      check(context, workspace);
      if (value.publishAttemptId !== target.attemptId) throw new Error("人工核对目标已变化，请重新读取。");
      reconciliationPending.value = value;
      reconciliationOpen.value = false;
      reconciliationConfirmOpen.value = true;
    } catch (reason) {
      if (context === epoch) {
        fail(reason);
        uncertain.value = "人工核对准备结果不确定；请按原请求键重新读取，勿再次创建结论。";
      }
    } finally {
      if (context === epoch) busy.value = false;
    }
  }
  async function confirmReconciliation() {
    const pending = reconciliationPending.value;
    const target = reconciliationTarget.value;
    if (!pending || !target || target.attemptId !== pending.publishAttemptId
        || busy.value || !canWrite.value || !reconciliationRequestId.value) return;
    const context = epoch;
    const workspace = workspaceId.value;
    reconciliationConfirmOpen.value = false;
    busy.value = true;
    error.value = "";
    try {
      const query = { workspaceId: workspace, commandId: pending.commandId };
      const detail = await getCommandDetail(query);
      check(context, workspace);
      const command = detail.command;
      if (!command || String(command.commandId) !== pending.commandId)
        throw new Error("核对确认已变化，请重新读取。");
      if (["awaitingConfirmation", "pendingConfirmation"].includes(command.status ?? "")) {
        await confirmCommand({ ...query, decision: "confirmed", decisionJson: "{}" });
        check(context, workspace);
      } else if (command.status !== "approved" && command.status !== "succeeded") {
        throw new Error("核对确认已失效，请重新读取结果。");
      }
      if (command.status !== "succeeded") {
        await executePublishReconciliation(query);
        check(context, workspace);
      }
      appMessage.success("人工核对结果已记录；仍不代表平台公开发布。");
      await replaceQuery({ reconciliationRequestId: undefined, reconciliationTargetId: undefined });
      check(context, workspace);
      busy.value = false;
      await load();
    } catch (reason) {
      if (context === epoch) {
        fail(reason);
        uncertain.value = "人工核对结果不确定；请查询原 Command 与计划结果，不要新建或重发。";
      }
    } finally {
      if (context === epoch) busy.value = false;
    }
  }
  function clearHandoff() {
    handoffRequest++;
    handoffController.abort();
    handoffController = new AbortController();
    handoffMediaUrls.value.forEach((url) => URL.revokeObjectURL(url));
    handoffMediaUrls.value = [];
    handoffArtifact.value = null;
    handoffMaterialsOpen.value = false;
    handoffOpen.value = false;
    handoffLoading.value = false;
    handoffError.value = "";
    handoffTargetId.value = "";
  }
  async function loadHandoff(id: string) {
    const target = result.value?.targets.find((item) => item.targetId === id);
    const currentPlan = plan.value;
    if (!target?.attemptId || !currentPlan || !["handoffReady", "handedOff"].includes(target.resultStatus)
        || busy.value || loading.value) return;
    clearHandoff();
    const context = epoch;
    const workspace = workspaceId.value;
    const request = handoffRequest;
    const controller = handoffController;
    handoffTargetId.value = id;
    handoffMaterialsOpen.value = true;
    handoffLoading.value = true;
    const urls: string[] = [];
    let transferred = false;
    try {
      const data = await getPublishHandoffArtifact({ workspaceId: workspace, planId: currentPlan.planId,
        planTargetId: id, attemptId: target.attemptId }, controller.signal);
      check(context, workspace);
      if (request !== handoffRequest) return;
      if (data.workspaceId !== workspace || data.planId !== currentPlan.planId || data.planTargetId !== id || data.attemptId !== target.attemptId
          || data.jobId !== target.jobId || data.accountId !== target.accountId
          || data.platformKey !== target.platformKey || data.sceneKey !== target.sceneKey
          || data.providerVerified !== false || !/^[a-f0-9]{64}$/.test(data.artifactHash)
          || !data.media.length || data.media.length > 41)
        throw new Error("交接材料与原目标不一致，请重新读取原计划。");
      handoffArtifact.value = data;
      for (const image of data.media) {
        if (image.contentType !== "image/jpeg" && image.contentType !== "image/png")
          throw new Error("交接图片格式不支持安全读取。");
        const blob = await readImmutableImage({ ...image, contentType: image.contentType,
          schemaVersion: 1, workspaceId: workspace }, controller.signal);
        check(context, workspace);
        if (request !== handoffRequest) return;
        const url = URL.createObjectURL(blob);
        urls.push(url);
        const decoded = new Image();
        decoded.src = url;
        await decoded.decode();
        check(context, workspace);
        if (request !== handoffRequest) return;
        if (decoded.naturalWidth !== image.width || decoded.naturalHeight !== image.height)
          throw new Error("交接图片尺寸与原证据不一致。");
      }
      handoffMediaUrls.value = [...urls];
      transferred = true;
    } catch (reason) {
      if (context === epoch && request === handoffRequest) {
        handoffError.value = reason instanceof Error ? reason.message : "交接材料无法读取。";
      }
    } finally {
      if (context === epoch && request === handoffRequest) handoffLoading.value = false;
      if (!transferred) urls.forEach((url) => URL.revokeObjectURL(url));
    }
  }
  async function downloadHandoffManifest() {
    const data = handoffArtifact.value;
    if (!data || busy.value || handoffLoading.value) return;
    const context = epoch;
    const workspace = workspaceId.value;
    const request = handoffRequest;
    busy.value = true;
    try {
      const blob = await downloadPublishHandoffArtifact({ workspaceId: workspace, planId: data.planId,
        planTargetId: data.planTargetId, attemptId: data.attemptId }, handoffController.signal);
      await requireHandoffArtifactBytes(blob, data.artifactHash);
      check(context, workspace);
      if (request !== handoffRequest) return;
      downloadCreativeFile(blob, `handoff-${data.attemptId}.json`, "application/json");
    } catch (reason) {
      if (context === epoch && request === handoffRequest)
        handoffError.value = reason instanceof Error ? reason.message : "交接清单下载未完成。";
    } finally {
      if (context === epoch) busy.value = false;
    }
  }
  function openHandoff(id: string) {
    if (!canReportHandoff.value || handoffTargetId.value !== id) return;
    handoffMaterialsOpen.value = false;
    handoffOpen.value = true;
  }
  async function acknowledgeHandoff() {
    const target = handoffTarget.value;
    const currentPlan = plan.value;
    if (!target?.attemptId || !currentPlan || !canReportHandoff.value) return;
    const context = epoch;
    const workspace = workspaceId.value;
    handoffOpen.value = false;
    busy.value = true;
    error.value = "";
    try {
      await acknowledgePublishHandoff({ workspaceId: workspace, planId: currentPlan.planId,
        planTargetId: target.targetId, attemptId: target.attemptId });
      check(context, workspace);
      busy.value = false;
      await load();
      appMessage.success("已记录你的客户端交接报告；系统无法证明平台已公开。");
    } catch (reason) {
      if (context === epoch) {
        fail(reason);
        uncertain.value = "交接回报结果可能已写入，请重新读取原计划，勿重复提交或发送。";
      }
    } finally {
      if (context === epoch) busy.value = false;
    }
  }
  watch([workspaceId, bodyId, planId, requestId, packageRequestId, packageVersionId, targetId, confirmationId,
    retryPlanId, retryTargetId,
    reconciliationRequestId, reconciliationRouteTargetId], () => {
    if (route.fullPath !== internalLocation) void load();
  }, { immediate: true });
  onBeforeUnmount(() => { epoch++; clearImages(); clearHandoff(); });
  return {
    workspaceId, canWrite, bodyId, busy, loading, error, uncertain, revision, plan, result, preview, review,
    reviewed, selectedTargets, selectedTargetId, activeTarget, previewDoc, coverUrl, galleryUrls, mediaUrls,
    packageRecoveryAvailable,
    accountQuery, accountPage, accountTotal, accounts, recommendations, recommendationError,
    recommendationScan, recommendationNotice,
    recommendationFeedbackCount, feedbackBusy,
    creationAccount, creationAccountNotice, creationAccountChanged,
    selectedAccount, scenes, selectedScene, scenePage, sceneTotal,
    retryingTarget,
    editableValues, confirmOpen, excludeOpen, readyToConfirm, canReviewCurrent, canExcludeCurrent,
    canReprepareCurrent,
    reconciliationOpen, reconciliationConfirmOpen, reconciliationTarget, reconciliationOutcome,
    reconciliationEvidence, reconciliationReference, reconciliationNote, reconciliationPending,
    handoffOpen, handoffTarget, handoffMaterialsOpen, handoffLoading, handoffError,
    handoffArtifact, handoffMediaUrls, canReportHandoff,
    load, loadAccounts, chooseAccount, chooseRecommendation, markRecommendation, clearFeedback,
    recoverPackageRequest,
    loadScenes, addTarget, removeTarget,
    selectPlanTarget, markReviewed, preparePlan, preparePackage, repreparePackage, excludeTarget, confirm,
    openReconciliation, prepareReconciliation, confirmReconciliation,
    loadHandoff, downloadHandoffManifest, openHandoff, acknowledgeHandoff,
    canRetryFailedTarget, retryFailedTarget,
  };
}
