import { computed, inject, onBeforeUnmount, ref, watch } from "vue";
import type { Ref } from "vue";
import { useRoute, useRouter } from "vue-router";
import { useTaskFeedStore } from "@/features/execution/task";
import { getPlatformAccountIdentity } from "@/features/account";
import { usePublishEntryStore } from "../state/publish-entry.store";
import { usePublishChannels, SCENE_PAGE_SIZE } from "./usePublishChannels";
import type { PublishAccount as AccountOption, SelectedTarget } from "../../lib/publishChannels";
import { downloadCreativeFile, getContentRevision } from "@/features/content/creation";
import type { ContentRevision } from "@/features/content/creation";
import { readImmutableImage } from "@/features/material";
import { confirmCommand, getCommandDetail } from "@/features/execution/command";
import { appMessage } from "@/shared/lib/notification";
import { createZipBlob, type ZipFileEntry } from "@/shared/lib/zip";
import { reviewedArticleDocument } from "../../lib/articlePackagePreview";
import { recommendationNotice as scanNotice } from "../../lib/recommendationNotice";
import { galleryText, sharePayload } from "../../lib/handoffShare";
import { requireHandoffArtifactBytes } from "../../lib/handoffArtifact";
import { handoffContent, requireHandoffTarget } from "../../lib/handoffContent";
import {
  clearRecommendationFeedback, getRecommendationFeedbackCount,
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
  reviewPublishPackage,
  recoverPublishPlan,
  preparePublishReconciliation,
  recoverPublishReconciliation,
  executePublishReconciliation,
  acknowledgePublishHandoff,
  getPublishHandoffArtifact,
  downloadPublishHandoffArtifact,
} from "../../api/publish-plan.api";
import { refusedPreparation, requirePreparedTarget, sameTarget } from "../../lib/packagePreparation";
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
type ReviewedTarget = { planId: string; planVersion: string; targetId: string; targetVersion: string;
  accountId: string; sceneKey: string; packageVersionId: string; payloadHash: string;
  publishPackageId: string; executionContractHash: string | null;
  accountName: string; platformKey: string; deliveryAction: string; identityBinding: string };
/** 与服务端目标上限一致，不能一次无界读取空间账号或场景。 */
const MAX_PLAN_TARGETS = 50;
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
  const taskFeed = useTaskFeedStore();
  const resultRefreshError = ref("");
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
  const testGrantId = computed(() => typeof route.query["testGrantId"] === "string" ? route.query["testGrantId"] : "");
  const grantAccountId = computed(() => typeof route.query["grantAccountId"] === "string" ? route.query["grantAccountId"] : "");
  const grantSceneKey = computed(() => typeof route.query["grantSceneKey"] === "string" ? route.query["grantSceneKey"] : "");
  const prepareFailures = ref<Record<string, string>>({});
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
  const singleWechatDraft = computed(() => selectedTargets.value.length === 1
    && selectedTargets.value[0]?.account.platformKey === "wechat_mp"
    && selectedTargets.value[0].scene.deliveryAction === "saveDraft");
  const selectedTargetId = ref("");
  const activeTarget = computed(() => selectedTargetId.value
    ? plan.value?.targets.find((target) => target.targetId === selectedTargetId.value) ?? null
    : plan.value?.targets[0] ?? null);
  const previewDoc = ref("");
  const webPreviewText = ref("");
  const coverUrl = ref("");
  const galleryUrls = ref<string[]>([]);
  const mediaUrls = ref<string[]>([]);
  const directory = usePublishChannels(revision, canWrite);
  const publishEntry = usePublishEntryStore();
  const { accountQuery, accountPage, accountTotal, accounts, loadAccounts } = directory;
  const selectedIdentityVersion = ref(0);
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
  let handoffFiles: File[] = [];
  const handoffSharing = ref(false);
  const handoffHint = ref("");
  const handoffBody = ref("");
  const canShareHandoff = ref(false);
  const telegramText = computed(() => {
    const value = review.value;
    if (!value || value.platformKey !== "telegram" || value.sceneKey !== "telegram.article.submit"
      || value.deliveryAction !== "submit" || value.deliveryMode !== "serverApi" || value.images.length
      || revision.value?.document.contentType !== "article" || revision.value.document.media.length) return "";
    const title = value.fields.find((item) => item.key === "title")?.value;
    const content = value.fields.find((item) => item.key === "content")?.value;
    return title?.trim() && content?.trim() ? galleryText(title, content) : "";
  });
  // 浏览器 maxlength 按 UTF-16 计数，图文交接与频道规则按 Unicode 码点计数。
  const fieldLengths = computed<Record<string, number>>(() => {
    const current = review.value;
    if (!current || (current.platformKey !== "telegram" && current.deliveryAction !== "handoff")) return {};
    return Object.fromEntries(current.editableFields.map(({ key }) =>
      [key, Array.from(editableValues.value[key] ?? "").length]));
  });
  const exceedsFieldLimit = computed(() => review.value?.editableFields.some(({ key, maxLength }) =>
    (fieldLengths.value[key] ?? 0) > maxLength));
  const telegramLimit = computed(() => review.value?.sceneKey === "telegram.article.submit" ? 4096 : 1024);
  const telegramLength = computed(() => {
    if (review.value?.platformKey !== "telegram" || review.value.deliveryAction !== "submit") return null;
    const field = (key: string) => editableValues.value[key] ?? review.value?.fields.find((item) => item.key === key)?.value ?? "";
    return Array.from(galleryText(field("title"), field("content"))).length;
  });
  const handoffTarget = computed(() => result.value?.targets.find((target) =>
    target.targetId === handoffTargetId.value) ?? null);
  const retryingTarget = ref("");
  let epoch = 0;
  let recommendationRequest = 0;
  let sceneRequest = 0;
  let previewRequest = 0;
  let internalLocation = "";
  let imageController = new AbortController();
  let imageUrls: string[] = [];
  let handoffRequest = 0;
  let handoffController = new AbortController();
  const canReportHandoff = computed(() => Boolean(canWrite.value && !busy.value && !loading.value
    && !handoffSharing.value && !handoffLoading.value && !handoffError.value && !uncertain.value
    && handoffArtifact.value?.planTargetId === handoffTarget.value?.targetId
    && handoffArtifact.value?.attemptId === handoffTarget.value?.attemptId
    && handoffTarget.value?.resultStatus === "handoffReady"
    && handoffMediaUrls.value.length === handoffArtifact.value?.media.length));
  const pendingFieldChange = computed(() => {
    const current = review.value;
    return Boolean(current && current.planTargetId === activeTarget.value?.targetId
      && current.editableFields.some((field) =>
        (editableValues.value[field.key] ?? "") !== (current.fields.find((item) => item.key === field.key)?.value ?? "")));
  });
  const preparingLabel = ref("");
  const allReviewed = computed(() => Boolean(canWrite.value && !busy.value && !loading.value && !uncertain.value
    && !pendingFieldChange.value && plan.value?.status === "preparing"
    && plan.value.targets.length > 0 && !confirmationId.value
    && plan.value.targets.every((target) => {
      const accepted = reviewed.value[target.targetId];
      return target.publishPackageId && accepted && accepted.publishPackageId === target.publishPackageId && accepted.planId === plan.value?.planId
        && accepted.planVersion === plan.value?.version && accepted.targetVersion === target.version
        && accepted.accountId === target.accountId && accepted.platformKey === target.platformKey
        && accepted.sceneKey === target.sceneKey && accepted.deliveryAction === target.deliveryAction;
    })));
  const canReviewCurrent = computed(() => {
    const target = activeTarget.value;
    const value = review.value;
    if (!target?.publishPackageId || !value || !canWrite.value || busy.value || loading.value || pendingFieldChange.value
        || plan.value?.status !== "preparing"
        || value.planTargetId !== target.targetId || value.accountId !== target.accountId
        || value.platformKey !== target.platformKey || value.sceneKey !== target.sceneKey
        || value.deliveryMode !== target.deliveryMode || value.deliveryAction !== target.deliveryAction || value.status !== "ready"
        || uncertain.value || packageRequestId.value || !value.fieldsAccepted || value.missingRequiredFields.length
        || mediaUrls.value.length !== value.images.length || mediaUrls.value.some((url) => !url)) return false;
    if (value.platformKey === "telegram" && value.sceneKey === "telegram.article.submit") {
      return !!telegramText.value && Array.from(telegramText.value).length <= telegramLimit.value;
    }
    if (revision.value?.document.contentType === "article" && value.articleHtmlPreview) {
      return Boolean(value.articleHtmlPreview && previewDoc.value);
    }
    if (revision.value?.document.contentType === "image"
        && revision.value.document.presentationSubtype === "imageGallery"
        && (value.deliveryMode === "serverApi" || value.deliveryMode === "clientHandoff")) {
      return galleryUrls.value.length === value.images.length && galleryUrls.value.length > 0
        && galleryUrls.value.every(Boolean) && completeGalleryReview(value, revision.value);
    }
    return false;
  });
  const readyToConfirm = computed(() => allReviewed.value || Boolean(plan.value?.targets.length === 1
    && canReviewCurrent.value && !uncertain.value && !confirmationId.value));
  function openConfirmation() {
    if (!readyToConfirm.value) return;
    if (plan.value?.targets.length === 1) markReviewed();
    if (allReviewed.value) confirmOpen.value = true;
  }
  const canExcludeCurrent = computed(() => Boolean(canWrite.value && !busy.value && !loading.value
    && !uncertain.value && !confirmationId.value && plan.value?.status === "preparing"
    && plan.value.targets.length > 1 && activeTarget.value));
  const canReprepareCurrent = computed(() => Boolean(canWrite.value && !busy.value && !loading.value
    && !uncertain.value && !confirmationId.value && plan.value?.status === "preparing"
    && review.value
    && review.value.planTargetId === activeTarget.value?.targetId
    && !exceedsFieldLimit.value && (telegramLength.value ?? 0) <= telegramLimit.value && pendingFieldChange.value));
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
    webPreviewText.value = "";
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
      const failure = await router.replace(target);
      if (failure && route.fullPath !== internalLocation) throw new Error("无法保存发布请求位置，请重新读取。");
    } finally {
      internalLocation = "";
    }
  }
  async function recoverPackageRequest() {
    if (!workspaceId.value || !plan.value || !packageRequestId.value || busy.value || loading.value) return;
    const context = epoch;
    loading.value = true;
    error.value = "";
    try {
      await restorePackage(context, workspaceId.value, plan.value);
    } catch (reason) {
      if (context === epoch) fail(reason);
    } finally {
      if (context === epoch) loading.value = false;
    }
  }

  /** 刷新和手工恢复均按原键读取，并以刚读回的目标版本作为审阅依据。 */
  async function restorePackage(context: number, workspace: string, original: PublishPlan) {
    const target = original.targets.find((item) => item.targetId === targetId.value);
    const request = packageRequestId.value;
    packageRecoveryAvailable.value = true;
    uncertain.value = "原发布包请求尚未核实，请保留原请求键并重试查询。";
    if (!target || original.planId !== planId.value || !request) throw new Error("原发布目标定位不完整。");
    const key = { workspaceId: workspace, planTargetId: target.targetId, packageRequestId: request };
    const stored = readPublishPackageRequest(key);
    if (!stored || stored.planId !== original.planId || stored.workspaceId !== workspace
        || stored.planTargetId !== target.targetId || stored.packageRequestId !== request
        || stored.requestHash !== await packageRequestHash(stored)) {
      throw new Error("原发布包请求的输入快照已丢失或不匹配，请保留原请求键并人工核对。");
    }
    check(context, workspace);
    const recovery = await recoverPublishPackage({
      ...key, requestHash: stored.requestHash, requestType: stored.requestType,
      expectedTargetVersion: stored.expectedTargetVersion, expectedCurrentVersionId: stored.expectedCurrentVersionId,
    });
    check(context, workspace);
    if (!recovery.observed || !recovery.version) {
      uncertain.value = "原发布包请求结果未知，请继续查询原请求，不能换键重发。";
      return false;
    }
    if (!recovery.current) {
      uncertain.value = "原发布包已被更新，请从计划详情重新读取当前版本。";
      return false;
    }
    const version = recovery.version;
    if (recovery.planTargetId !== target.targetId || recovery.packageRequestId !== request
        || recovery.requestHash !== stored.requestHash || recovery.requestType !== stored.requestType
        || recovery.expectedTargetVersion !== stored.expectedTargetVersion
        || (recovery.expectedCurrentVersionId ?? null) !== stored.expectedCurrentVersionId
        || recovery.packageVersionId !== version.packageVersionId || recovery.packageVersionNo !== version.versionNo
        || recovery.status !== version.status || version.requestType !== stored.requestType) {
      throw new Error("恢复结果与原请求不符，请核对目标和版本。");
    }
    const fresh = await getPublishPlan({ workspaceId: workspace, planId: original.planId });
    check(context, workspace);
    const updated = requirePreparedTarget(original, fresh, target, version, request, stored.requestHash, stored.expectedTargetVersion);
    const current = await getCurrentPublishPackage({ workspaceId: workspace, planTargetId: target.targetId });
    check(context, workspace);
    if (current.packageVersionId !== version.packageVersionId || current.publishPackageId !== version.publishPackageId
        || current.planTargetId !== target.targetId || !version.payloadHash || current.payloadHash !== version.payloadHash) {
      throw new Error("目标发布包已变化，请重新读取当前版本。");
    }
    await loadPreview(context, workspace, updated, version.packageVersionId, version.payloadHash);
    check(context, workspace);
    await replaceQuery({ packageRequestId: undefined, packageVersionId: version.packageVersionId });
    check(context, workspace);
    acceptPreparation(fresh, updated);
    clearPublishPackageRequest(key);
    packageRecoveryAvailable.value = false;
    uncertain.value = "";
    return true;
  }
  function acceptPreparation(data: PublishPlan, target: PublishPlanTarget) {
    plan.value = data;
    reviewed.value = Object.fromEntries(Object.entries(reviewed.value).filter(([id, accepted]) =>
      id !== target.targetId && data.targets.some((item) => item.targetId === id && item.version === accepted.targetVersion
        && item.publishPackageId === accepted.publishPackageId)));
    delete prepareFailures.value[target.targetId];
  }
  async function chooseAccount(account: AccountOption, quick = false) {
    if (busy.value || plan.value || (quick && (loading.value || !canWrite.value || retryingTarget.value))) return;
    sceneRequest++;
    if (creationAccount.value && account.id !== creationAccount.value.id) creationAccountNotice.value = "";
    selectedAccount.value = account;
    selectedScene.value = null;
    scenes.value = [];
    selectedIdentityVersion.value = 0;
    scenePage.value = 1;
    sceneTotal.value = 0;
    const cached = quick ? directory.checks.value[account.id] : null;
    if (cached) {
      scenes.value = cached.scenes;
      sceneTotal.value = cached.total;
      selectedIdentityVersion.value = cached.identityVersion;
      selectedScene.value = cached.scenes.length === 1 && cached.total <= SCENE_PAGE_SIZE ? cached.scenes[0]! : null;
      error.value = cached.blocker;
      if (selectedScene.value) addTarget();
    } else await loadScenes(1);
  }
  async function chooseRecommendation(value: PublishAccountRecommendation) {
    if (value.needsAttention || loading.value || busy.value) return;
    await chooseAccount({ id: value.accountId, platformKey: value.platformKey,
      platformName: value.platformName, name: value.accountName, audienceSummary: value.audienceSummary });
    if (selectedAccount.value?.id !== value.accountId) return;
    const matched = scenes.value.find((scene) => scene.sceneKey === value.sceneKey);
    if (matched) selectedScene.value = matched;
    else if (!await loadSceneByKey(value.sceneKey)) return;
    if (selectedAccount.value?.id === value.accountId && selectedScene.value?.sceneKey === value.sceneKey) addTarget();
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
      const data = await directory.inspect(selectedAccount.value, revision.value, page);
      check(context, workspace);
      if (request !== sceneRequest || selectedAccount.value?.id !== accountId) return;
      scenePage.value = page;
      sceneTotal.value = data.total;
      scenes.value = data.scenes;
      selectedIdentityVersion.value = data.identityVersion;
      selectedScene.value = scenes.value.length === 1 ? scenes.value[0]! : null;
      error.value = data.blocker;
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
      const data = await directory.inspect(account, revision.value, 1, undefined, sceneKey, testGrantId.value);
      check(context, workspace);
      if (request !== sceneRequest || selectedAccount.value?.id !== account.id) return false;
      const scene = data.scenes.find((item) => item.sceneKey === sceneKey);
      if (!scene) {
        error.value = data.blocker || "目标场景当前不可用，请核对账号和规则。";
        return false;
      }
      if (selectedIdentityVersion.value !== data.identityVersion) scenes.value = [];
      selectedIdentityVersion.value = data.identityVersion;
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
    if (!account || !scene?.sceneVersion || !selectedIdentityVersion.value || busy.value || !canWrite.value
      || !scenes.value.some((item) => item === scene) || plan.value) return;
    const others = selectedTargets.value.filter((item) => item.account.platformKey !== account.platformKey);
    if (others.length >= MAX_PLAN_TARGETS) {
      error.value = "一次最多选择 50 个平台目标。";
      return;
    }
    selectedTargets.value = [...others, { account, scene, identityVersion: selectedIdentityVersion.value }];
    error.value = "";
  }
  function removeTarget(platformKey: string) {
    if (busy.value || retryingTarget.value) return;
    if (selectedAccount.value?.platformKey === platformKey) {
      selectedAccount.value = null;
      selectedScene.value = null;
      scenes.value = [];
      sceneRequest++;
    }
    selectedTargets.value = selectedTargets.value.filter((item) => item.account.platformKey !== platformKey);
  }
  async function load() {
    const context = ++epoch;
    const entry = publishEntry.take();
    prepareFailures.value = {};
    directory.reset();
    preparingLabel.value = "";
    selectedIdentityVersion.value = 0;
    busy.value = false;
    loading.value = false;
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
    resultRefreshError.value = "";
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
    if (route.query["workspaceId"] && route.query["workspaceId"] !== workspace) {
      error.value = "请切换回作品所属的工作空间。";
      return;
    }
    loading.value = true;
    try {
      if (planId.value) {
        const data = await getPublishPlan({ workspaceId: workspace, planId: planId.value });
        check(context, workspace);
        if (data.workspaceId !== workspace || data.planId !== planId.value) throw new Error("计划归属已变化。");
        if ("targetId" in route.query && (!targetId.value ||
            !data.targets.some((target) => target.targetId === targetId.value))) {
          throw new Error("原发布目标不存在或不属于此计划，请从任务列表重新打开。");
        }
        plan.value = data;
        const frozen = await getContentRevision({ workspaceId: workspace, contentBodyId: data.contentBodyId });
        check(context, workspace);
        if (frozen.workspaceId !== workspace || frozen.contentBodyId !== data.contentBodyId
          || frozen.status !== "frozen" || frozen.bodyHash !== data.bodyHash)
          throw new Error("计划引用的定稿已变化，请重新读取。");
        revision.value = frozen;
        let recoveredPackage = false;
        if (packageRequestId.value && data.status === "preparing") {
          recoveredPackage = await restorePackage(context, workspace, data);
          if (!recoveredPackage) return;
        }
        if (data.status !== "preparing") {
          const latest = await getPublishPlanResult({ workspaceId: workspace, planId: data.planId });
          check(context, workspace);
          ensurePlanResult(data, latest);
          result.value = latest;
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
            const latest = await getPublishPlanResult({ workspaceId: workspace, planId: data.planId });
            check(context, workspace);
            ensurePlanResult(data, latest);
            result.value = latest;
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
        if (data.workspaceId !== workspace || data.contentBodyId !== bodyId.value
          || data.status !== "frozen" || !["article", "image"].includes(data.document.contentType))
          throw new Error("只有已冻结的图文或图片作品可以准备当前平台发布包。");
        revision.value = data;
        const direct = entry && entry.workspaceId === workspace && entry.contentBodyId === data.contentBodyId
          && entry.bodyHash === data.bodyHash && entry.creationAccountId === data.creationAccountId
          && entry.creationSceneKey === data.creationSceneKey && !testGrantId.value && canWrite.value
          && !confirmationId.value && !packageRequestId.value && !targetId.value && !packageVersionId.value;
        if (testGrantId.value) {
          if (retryPlanId.value || retryTargetId.value || !canWrite.value) throw new Error("受控联调需要发布权限及独立入口。");
          const accountId = grantAccountId.value || data.creationAccountId;
          const sceneKey = grantSceneKey.value || data.creationSceneKey;
          if (!accountId || !sceneKey || Boolean(grantAccountId.value) !== Boolean(grantSceneKey.value)) {
            throw new Error("请使用指定账号、场景和资格编号的完整联调链接。");
          }
          const identity = await getPlatformAccountIdentity({ workspaceId: workspace, accountId });
          check(context, workspace);
          if (identity.id !== accountId || identity.workspaceId !== workspace) throw new Error("联调账号归属已变化。");
          selectedAccount.value = { id: identity.id, name: identity.name, platformKey: identity.platformKey,
            platformName: identity.platformKey, audienceSummary: "" };
          if (!await loadSceneByKey(sceneKey)) return;
          check(context, workspace);
          if (identity.identityVersion !== selectedIdentityVersion.value) throw new Error("联调账号已变化。");
          addTarget();
          return;
        }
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
          if (identity.id !== target.accountId || identity.workspaceId !== workspace || identity.platformKey !== target.platformKey)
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
            selectedAccount.value = creationAccount.value;
            if (data.creationSceneKey) {
              if (await loadSceneByKey(data.creationSceneKey)) {
                check(context, workspace);
                if (selectedIdentityVersion.value !== identity.identityVersion)
                  throw new Error("原账号身份已变化，请重新选择。");
                addTarget();
                if (direct && selectedTargets.value.length === 1) {
                  await preparePlan();
                  return;
                }
              } else {
                check(context, workspace);
                creationAccountNotice.value = "原创作场景当前不可用；请核对账号授权和平台规则，再明确选择其他场景。";
              }
            } else {
              await chooseAccount(creationAccount.value);
              check(context, workspace);
              if (direct && scenes.value.length === 1 && sceneTotal.value <= SCENE_PAGE_SIZE
                && selectedIdentityVersion.value === identity.identityVersion) {
                addTarget();
                if (selectedTargets.value.length === 1) {
                  await preparePlan();
                  return;
                }
              }
              selectedScene.value = null;
              creationAccountNotice.value = scenes.value.length
                ? "作品未记录原创作场景，请明确选择本次交付场景。"
                : "原创作账号当前没有可用的交付场景，请检查授权和规则或改选账号。";
            }
          } catch (reason) {
            check(context, workspace);
            creationAccountNotice.value = reason instanceof Error
              ? `无法恢复原创作账号：${reason.message}` : "无法恢复原创作账号，请核对账号归属和授权。";
          }
        }
        check(context, workspace);
        if (!retryingTarget.value) {
          void directory.loadPlatforms();
          void loadAccounts();
          void loadRecommendations(context, workspace, data.contentBodyId);
        }
      }
    } catch (reason) {
      if (context === epoch) fail(reason);
    } finally {
      if (context === epoch) loading.value = false;
    }
  }
  async function loadPreview(context: number, workspace: string, target: PublishPlanTarget, versionId: string, expectedHash?: string) {
    clearImages();
    const request = previewRequest;
    if (revision.value?.document.contentType !== "article" && revision.value?.document.contentType !== "image")
      throw new Error("冻结成品形式未接入当前预览。");
    const query = { workspaceId: workspace, planTargetId: target.targetId, packageVersionId: versionId };
    const summary = await reviewPublishPackage(query);
    check(context, workspace);
    if (request !== previewRequest) return;
    if ((expectedHash && summary.payloadHash !== expectedHash) || summary.accountId !== target.accountId || summary.planTargetId !== target.targetId
        || summary.platformKey !== target.platformKey || summary.sceneKey !== target.sceneKey
        || summary.deliveryMode !== target.deliveryMode || summary.deliveryAction !== target.deliveryAction || summary.packageVersionId !== versionId)
      throw new Error("包与当前目标或账号不一致。");
    check(context, workspace);
    if (request !== previewRequest) return;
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
    if (revision.value?.document.contentType === "image"
        && revision.value.document.presentationSubtype === "imageGallery") {
      const ordered = [...summary.images].sort((left, right) => left.position - right.position);
      if (!ordered.length || ordered.some((image, index) => image.position !== index)) {
        throw new Error("图集图片顺序与冻结包不一致，请重新读取。");
      }
      galleryUrls.value = ordered.map((image) => urls.get(image.assetId) ?? "");
      if (galleryUrls.value.some((url) => !url)) throw new Error("图集原图读取不完整。");
    } else if (revision.value?.document.contentType === "article" && summary.articleHtmlPreview) {
      const rendered = reviewedArticleDocument(summary, urls);
      if (summary.deliveryMode === "clientHandoff" && summary.deliveryAction === "handoff") {
        webPreviewText.value = handoffContent({ ...summary, media: summary.images });
      }
      previewDoc.value = rendered;
      const cover = summary.images.find((image) => image.role === "cover");
      coverUrl.value = cover ? urls.get(cover.assetId) ?? "" : "";
    }
    preview.value = null;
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
    if (!canReviewCurrent.value || !target?.publishPackageId || !value || !plan.value) return;
    reviewed.value = { ...reviewed.value, [target.targetId]: {
      planId: plan.value.planId, planVersion: plan.value.version, publishPackageId: target.publishPackageId,
      targetId: target.targetId, targetVersion: target.version, accountId: target.accountId,
      packageVersionId: value.packageVersionId, payloadHash: value.payloadHash, accountName: value.accountName,
      executionContractHash: value.executionContractHash ?? null,
      platformKey: target.platformKey, sceneKey: target.sceneKey,
      deliveryAction: target.deliveryAction, identityBinding: value.identityBinding,
    } };
  }
  async function selectPlanTarget(id: string) {
    const target = plan.value?.targets.find((item) => item.targetId === id);
    if (!target || busy.value || loading.value || pendingFieldChange.value || uncertain.value
      || selectedTargetId.value === id) return;
    const context = epoch;
    const workspace = workspaceId.value;
    selectedTargetId.value = id;
    clearHandoff();
    clearImages();
    error.value = "";
    const handoffReady = result.value?.targets.some((row) =>
      row.targetId === id && row.resultStatus === "handoffReady");
    loading.value = true;
    try {
      await replaceQuery({ targetId: id, packageVersionId: undefined });
      check(context, workspace);
      if (!target.publishPackageId || plan.value?.status !== "preparing" && !handoffReady) return;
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
    if (busy.value || loading.value || plan.value || uncertain.value || !canWrite.value || !revision.value
        || !selectedTargets.value.length || requestId.value || confirmationId.value || packageRequestId.value) return;
    const original = revision.value;
    const selected = [...selectedTargets.value];
    let sent = false;
    if (testGrantId.value && selectedTargets.value.length !== 1) {
      fail(new Error("受控联调资格只允许绑定一个指定账号目标。"));
      return;
    }
    const context = epoch;
    const workspace = workspaceId.value;
    busy.value = true;
    error.value = "";
    try {
      const targets = [];
      for (const selection of selected) {
        const identity = await getPlatformAccountIdentity({ workspaceId: workspace, accountId: selection.account.id });
        check(context, workspace);
        if (!selection.scene.sceneVersion || identity.id !== selection.account.id
            || identity.workspaceId !== workspace || identity.identityVersion !== selection.identityVersion
            || identity.platformKey !== selection.account.platformKey)
          throw new Error("账号或场景已经变化，请重新选择。");
        targets.push({
          accountId: identity.id,
          expectedIdentityVersion: identity.identityVersion,
          sceneKey: selection.scene.sceneKey,
          expectedSceneVersion: selection.scene.sceneVersion,
          ...(testGrantId.value ? { testGrantId: testGrantId.value } : {}),
        });
      }
      const id = crypto.randomUUID();
      await replaceQuery({ requestId: id });
      check(context, workspace);
      if (!canWrite.value || revision.value !== original || requestId.value !== id) throw new Error("作品或权限已变化。");
      sent = true;
      const data = await preparePublishPlan({
        workspaceId: workspace, requestId: id, contentBodyId: revision.value.contentBodyId,
        expectedBodyHash: revision.value.bodyHash,
        targets,
      });
      check(context, workspace);
      if (data.workspaceId !== workspace || data.bodyHash !== original.bodyHash
        || data.contentBodyId !== original.contentBodyId || data.requestId !== id
        || data.targets.length !== selected.length || data.status !== "preparing"
        || !selected.every(({ account, scene, identityVersion }) => data.targets.some((target) =>
          target.accountId === account.id && target.platformKey === account.platformKey
          && target.sceneKey === scene.sceneKey && target.sceneVersion === scene.sceneVersion
          && (target.testGrantId ?? "") === testGrantId.value && target.identityVersion === identityVersion
          && target.deliveryMode === scene.deliveryMode && target.deliveryAction === scene.deliveryAction))) {
        throw new Error("计划与所选账号或作品不一致，请恢复原请求。");
      }
      plan.value = data;
      directory.reset();
      await replaceQuery({ planId: data.planId });
      check(context, workspace);
      busy.value = false;
      await prepareRemaining();
    } catch (reason) {
      if (context === epoch) {
        fail(reason);
        if (sent && !plan.value && refusedPreparation(reason)) {
          try { await replaceQuery({ requestId: undefined }); } catch (navigationError) { fail(navigationError); }
        } else if (sent) uncertain.value = "请用原请求键查询计划，勿换键重复创建。";
      }
    } finally {
      if (context === epoch) busy.value = false;
    }
  }
  /** 每个已选目标保存自己的请求键。明确拒绝只影响该目标，无法确认的请求留在原位置核对。 */
  async function prepareRemaining() {
    const current = plan.value;
    if (!current || current.status !== "preparing" || busy.value || loading.value || !canWrite.value
      || uncertain.value || pendingFieldChange.value || confirmationId.value || packageRequestId.value) return;
    const context = epoch;
    const pending = current.targets.filter((target) => !target.publishPackageId);
    let rejected = 0;
    try {
      for (const [index, next] of pending.entries()) {
        const latest = plan.value;
        if (context !== epoch || !latest || latest.planId !== current.planId || latest.version !== current.version
          || latest.status !== "preparing" || latest.workspaceId !== workspaceId.value || !canWrite.value) return;
        const item = latest.targets.find((target) => target.targetId === next.targetId);
        if (!item || item.publishPackageId || !sameTarget(item, next) || item.version !== next.version) {
          error.value = "目标发生变化，已暂停批量准备，请重新读取计划。";
          return;
        }
        selectedTargetId.value = item.targetId;
        clearImages();
        preparingLabel.value = `正在准备 ${index + 1} / ${pending.length} · ${item.platformName}`;
        const outcome = await preparePackage(index === pending.length - 1);
        if (context !== epoch || uncertain.value || !outcome) return;
        if (outcome === "rejected") rejected++;
      }
      if (rejected) error.value = `有 ${rejected} 个目标未通过检查，其他目标已独立准备。可查看原因后重试或移出。`;
    } finally {
      if (context === epoch) preparingLabel.value = "";
    }
  }
  async function preparePackage(previewAfter = true) {
    if (activeTarget.value?.publishPackageId || pendingFieldChange.value) return;
    return writePackage("prepare", JSON.stringify({ fields: {} }), null, previewAfter);
  }
  async function repreparePackage() {
    const current = review.value;
    if (!current || !canReprepareCurrent.value) return;
    const fields = Object.fromEntries(current.editableFields
      .filter((field) => current.fields.some((item) => item.key === field.key) || Boolean(editableValues.value[field.key]))
      .map((field) => [field.key, editableValues.value[field.key] ?? ""]));
    await writePackage("reprepare", JSON.stringify({ fields }), current.packageVersionId, true);
  }
  async function writePackage(requestType: "prepare" | "reprepare", payloadJson: string,
    expectedCurrentVersionId: string | null, previewAfter: boolean) {
    const current = plan.value;
    const target = activeTarget.value;
    const workspace = workspaceId.value;
    if (busy.value || loading.value || uncertain.value || !canWrite.value || confirmationId.value || packageRequestId.value
      || !target || !current || current.status !== "preparing" || current.workspaceId !== workspace
      || current.planId !== planId.value || current.contentBodyId !== revision.value?.contentBodyId
      || current.bodyHash !== revision.value.bodyHash || Boolean(target.publishPackageId) !== (requestType === "reprepare")) return;
    const context = epoch;
    const expectedTargetVersion = target.version;
    busy.value = true;
    error.value = "";
    let waiting = false;
    let sent = false;
    let packageRequest = "";
    const key = () => ({ workspaceId: workspace, planTargetId: target.targetId, packageRequestId: packageRequest });
    try {
      packageRequest = crypto.randomUUID();
      const requestHash = await packageRequestHash({ requestType, workspaceId: workspace, planTargetId: target.targetId,
        expectedTargetVersion, expectedCurrentVersionId, payloadJson });
      check(context, workspace);
      savePublishPackageRequest({ ...key(), planId: current.planId, requestType, expectedTargetVersion,
        expectedCurrentVersionId, requestHash, payloadJson });
      await replaceQuery({ targetId: target.targetId, packageRequestId: packageRequest, packageVersionId: undefined });
      check(context, workspace);
      if (!canWrite.value || plan.value !== current || target !== activeTarget.value || packageRequestId.value !== packageRequest)
        throw new Error("发布目标或权限变化，请重新读取。");
      const input = { ...key(), expectedTargetVersion, requestHash, payloadJson };
      sent = true;
      waiting = true;
      const value = expectedCurrentVersionId
        ? await repreparePublishPackage({ ...input, expectedCurrentVersionId })
        : await preparePublishPackage(input);
      waiting = false;
      check(context, workspace);
      const data = await getPublishPlan({ workspaceId: workspace, planId: current.planId });
      check(context, workspace);
      const updated = requirePreparedTarget(current, data, target, value, packageRequest, requestHash);
      acceptPreparation(data, updated);
      await replaceQuery({ packageRequestId: undefined, packageVersionId: value.packageVersionId });
      check(context, workspace);
      clearPublishPackageRequest(key());
      sent = false;
      if (previewAfter) await loadPreview(context, workspace, updated, value.packageVersionId, value.payloadHash);
      return "prepared";
    } catch (reason) {
      if (context !== epoch) return;
      fail(reason);
      if (!sent || (waiting && refusedPreparation(reason))) {
        if (sent) prepareFailures.value[target.targetId] = error.value;
        if (packageRequest && packageRequestId.value === packageRequest) {
          try {
            await replaceQuery({ packageRequestId: undefined });
          } catch (navigationError) {
            if (context === epoch) fail(navigationError);
            return;
          }
        }
        if (packageRequest) clearPublishPackageRequest(key());
        return sent ? "rejected" : undefined;
      }
      packageRecoveryAvailable.value = true;
      uncertain.value = "请查询原发布包请求，确认结果后继续。";
      return;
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
    if (busy.value || !confirmOpen.value || !allReviewed.value || !plan.value) return;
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
      const confirmation = await confirmPublishPlan({
        workspaceId: workspace, planId: plan.value.planId, expectedPlanVersion: plan.value.version,
        confirmationId: id,
        targets,
      });
      check(context, workspace);
      if (confirmation.jobs?.length) taskFeed.changed(workspace);
      const target = plan.value?.targets.length === 1 ? plan.value.targets[0] : undefined;
      appMessage.success(target?.platformKey === "wechat_mp" && target.deliveryAction === "saveDraft"
        ? "已提交微信草稿保存任务，请在目标状态中查看保存结果。"
        : "已提交发布任务，各平台实际结果请查看目标状态。");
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
      taskFeed.changed(workspace);
      appMessage.success("人工核对结果已记录，公开状态请以平台回执为准。");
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
    handoffFiles = [];
    handoffSharing.value = canShareHandoff.value = false;
    handoffHint.value = "";
    handoffBody.value = "";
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
    const files: File[] = [];
    let transferred = false;
    try {
      const data = await getPublishHandoffArtifact({ workspaceId: workspace, planId: currentPlan.planId,
        planTargetId: id, attemptId: target.attemptId }, controller.signal);
      check(context, workspace);
      if (request !== handoffRequest) return;
      requireHandoffTarget(data, workspace, currentPlan.planId, target);
      handoffBody.value = handoffContent(data);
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
        if (typeof File !== "undefined") files.push(new File([blob],
          `image-${String(files.length + 1).padStart(2, "0")}.${image.contentType === "image/png" ? "png" : "jpg"}`,
          { type: image.contentType }));
      }
      handoffFiles = files;
      canShareHandoff.value = Boolean(sharePayload(data, files));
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
  async function shareHandoff() {
    const artifact = handoffArtifact.value;
    if (!artifact || handoffSharing.value || !canShareHandoff.value || !canWrite.value || busy.value) return;
    const request = handoffRequest;
    const payload = sharePayload(artifact, handoffFiles);
    if (!payload) {
      canShareHandoff.value = false;
      handoffHint.value = "此设备无法分享这组图片，请下载原图并复制文案。";
      return;
    }
    handoffSharing.value = true;
    handoffHint.value = "";
    try {
      await navigator.share(payload);
      if (request === handoffRequest) handoffHint.value = payload.text
        ? "请在接收端核对账号、文案和图片，完成后再报告交接。"
        : "本次只分享了图片，请另行复制文案，在客户端核对后再报告交接。";
    } catch (reason) {
      if (request === handoffRequest && (!(reason instanceof Error) || reason.name !== "AbortError")) {
        handoffHint.value = "系统分享未完成，可下载原图并复制文案。";
      }
    } finally {
      if (request === handoffRequest) handoffSharing.value = false;
    }
  }
  async function copyHandoffText() {
    const artifact = handoffArtifact.value;
    if (!artifact || handoffError.value || handoffLoading.value || busy.value || handoffSharing.value) return;
    const field = (key: string) => artifact.fields.find((item) => item.key === key)?.value ?? "";
    const request = handoffRequest;
    try {
      await navigator.clipboard.writeText(galleryText(field("title"), handoffBody.value));
      if (request === handoffRequest) handoffHint.value = "已复制标题和配文，请在客户端粘贴。";
    } catch {
      if (request === handoffRequest) handoffHint.value = "浏览器无法自动复制，请选中上方标题和配文手动复制。";
    }
  }
  async function downloadHandoffBundle() {
    const data = handoffArtifact.value;
    if (!data || busy.value || handoffSharing.value || handoffLoading.value || handoffError.value
        || handoffFiles.length !== data.media.length) return;
    const request = handoffRequest;
    handoffSharing.value = true;
    try {
      const title = data.fields.find(item => item.key === "title")?.value ?? "";
      const files: ZipFileEntry[] = [{ path: "title.txt", data: title }, { path: "body.txt", data: handoffBody.value }];
      for (const [i, image] of data.media.entries()) {
        const name = image.role === "cover" ? "cover" :
          (image.role === "inlineImages" ? "inline-" : "image-") + String(image.position + 1).padStart(2, "0");
        files.push({ path: name + (image.contentType === "image/png" ? ".png" : ".jpg"), data: handoffFiles[i]! });
      }
      const zip = await createZipBlob(files);
      if (request === handoffRequest) downloadCreativeFile(zip, `pip-${data.platformKey}-${data.attemptId}.zip`, "application/zip");
    } catch {
      if (request === handoffRequest) handoffHint.value = "打包未完成，可复制文案并逐张下载。";
    } finally {
      if (request === handoffRequest) handoffSharing.value = false;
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
      taskFeed.changed(workspace);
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
  /** 目标被删除、换账号或跨计划时禁止沿用旧选择。 */
  function ensurePlanResult(current: PublishPlan, latest: PublishPlanResult) {
    if (latest.planId !== current.planId || latest.targets.length !== current.targets.length ||
        current.targets.some((target) => !latest.targets.some((row) => row.targetId === target.targetId
          && row.accountId === target.accountId && row.platformKey === target.platformKey))) {
      throw new Error("任务结果与原发布目标不一致，请重新读取计划。");
    }
  }

  // 只读刷新已确认计划。保留用户正在填写的核对证据、交接材料和未提交的字段。
  const canReadLiveResult = computed(() => Boolean(taskFeed.visible && !taskFeed.denied &&
    !busy.value && !loading.value && !reconciliationOpen.value && !reconciliationConfirmOpen.value &&
    !handoffOpen.value && !handoffMaterialsOpen.value && !pendingFieldChange.value));
  watch([() => taskFeed.revision, canReadLiveResult], async ([, ready], _, onCleanup) => {
    const current = plan.value;
    const previous = result.value;
    if (!ready || !current || !previous || current.status === "preparing") return;
    const workspace = workspaceId.value;
    const context = epoch;
    const controller = new AbortController();
    onCleanup(() => controller.abort());
    const query = { workspaceId: workspace, planId: current.planId };
    try {
      const latest = await getPublishPlanResult(query, controller.signal);
      check(context, workspace);
      ensurePlanResult(current, latest);
      if (controller.signal.aborted || current !== plan.value || previous !== result.value) return;
      if (JSON.stringify(latest) !== JSON.stringify(previous)) {
        const updated = await getPublishPlan(query, controller.signal);
        check(context, workspace);
        if (controller.signal.aborted || current !== plan.value || previous !== result.value || !canReadLiveResult.value) return;
        if (updated.workspaceId !== workspace || updated.planId !== current.planId
            || updated.contentBodyId !== current.contentBodyId || updated.bodyHash !== current.bodyHash)
          throw new Error("计划已变化");
        ensurePlanResult(updated, latest);
        plan.value = updated;
        result.value = latest;
      }
      resultRefreshError.value = "";
    } catch {
      if (context === epoch && !controller.signal.aborted) resultRefreshError.value = "结果更新中断，请重新读取。";
    }
  });
  watch([workspaceId, bodyId, planId, requestId, packageRequestId, packageVersionId, targetId, confirmationId,
    retryPlanId, retryTargetId, testGrantId, grantAccountId, grantSceneKey, canWrite,
    reconciliationRequestId, reconciliationRouteTargetId], () => {
    if (route.fullPath !== internalLocation) void load();
  }, { immediate: true });
  watch([handoffMaterialsOpen, handoffOpen], ([materials, reporting]) => {
    if (!materials && !reporting && handoffTargetId.value) clearHandoff();
  });
  onBeforeUnmount(() => { epoch++; clearImages(); clearHandoff(); });
  return {
    workspaceId, canWrite, bodyId, busy, loading, error, uncertain, revision, plan, result, resultRefreshError, preview, review, directory,
    reviewed, selectedTargets, singleWechatDraft, selectedTargetId, activeTarget, previewDoc, coverUrl, galleryUrls, mediaUrls,
    packageRecoveryAvailable,
    accountQuery, accountPage, accountTotal, accounts, recommendations, recommendationError,
    recommendationScan, recommendationNotice,
    recommendationFeedbackCount, feedbackBusy,
    creationAccount, creationAccountNotice, creationAccountChanged,
    selectedAccount, scenes, selectedScene, scenePage, sceneTotal,
    retryingTarget, testGrantId, prepareFailures,
    editableValues, fieldLengths, confirmOpen, excludeOpen, readyToConfirm, canReviewCurrent, canExcludeCurrent,
    canReprepareCurrent,
    reconciliationOpen, reconciliationConfirmOpen, reconciliationTarget, reconciliationOutcome,
    reconciliationEvidence, reconciliationReference, reconciliationNote, reconciliationPending,
    handoffOpen, handoffTarget, handoffMaterialsOpen, handoffLoading, handoffError,
    handoffArtifact, handoffMediaUrls, canReportHandoff, canShareHandoff, handoffSharing, handoffHint, telegramLength, telegramLimit, telegramText,
    webPreviewText, handoffBody, copyHandoffText, shareHandoff, downloadHandoffBundle,
    load, loadAccounts, chooseAccount, chooseRecommendation, markRecommendation, clearFeedback,
    recoverPackageRequest,
    loadScenes, addTarget, removeTarget,
    selectPlanTarget, markReviewed, preparePlan, preparePackage, repreparePackage, excludeTarget, confirm,
    pendingFieldChange, preparingLabel, prepareRemaining, openConfirmation,
    openReconciliation, prepareReconciliation, confirmReconciliation,
    loadHandoff, downloadHandoffManifest, openHandoff, acknowledgeHandoff,
    canRetryFailedTarget, retryFailedTarget,
  };
}
