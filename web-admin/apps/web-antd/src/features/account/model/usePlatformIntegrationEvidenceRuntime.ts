import type {
  PlatformEvidenceArtifact,
  PlatformIntegrationAssessment,
  PlatformIntegrationSubmission,
  PlatformRule,
  SocialPlatformScene,
} from '../api/social-platform.api';
import type { Ref } from 'vue';

import { computed, onUnmounted, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';

import {
  assessPlatformIntegrationEvidence,
  downloadPlatformEvidenceArtifact,
  getPlatformEvidenceArtifact,
  getPlatformIntegrationAssessment,
  getPlatformIntegrationSubmission,
  listPlatformIntegrationAssessments,
  listPlatformIntegrationSubmissions,
  submitPlatformIntegrationEvidence,
  uploadPlatformEvidenceArtifact,
} from '../api/social-platform.api';

/** 管理端历史一页记录数；数据库负责实际分页。 */
const PAGE_SIZE = 20;
/** 受控原件最大体量，单位字节。 */
const MAX_FILE_BYTES = 5 * 1024 * 1024;
/** 服务端只接受十进制 ID。 */
const ID = /^[1-9][0-9]*$/;
/** 固定长度摘要不依赖浏览器数值类型。 */
const SHA256 = /^[a-f0-9]{64}$/;
/** 与后端原请求约定一致。 */
const UUID = /^[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12}$/;
/** 三种写动作分别持有自己的恢复键。 */
type Stage = 'artifact' | 'submission' | 'assessment';

function errorText(error: unknown) {
  return error instanceof Error ? error.message : '请求失败，请按原请求键回查。';
}

/** 联调材料上传、提交与独立核对的页面临时状态；不持久化原件或附件内容。 */
export function usePlatformIntegrationEvidenceRuntime(
  scene: Ref<null | SocialPlatformScene>,
  rule: Ref<null | PlatformRule>,
  canRead: Ref<boolean>,
  canEvidence: Ref<boolean>,
  canReview: Ref<boolean>,
) {
  const route = useRoute();
  const router = useRouter();
  const workspaceId = ref('');
  const file = ref<File>();
  const observationRunId = ref('');
  const sourceKind = ref<PlatformIntegrationSubmission['sourceKind']>('accountInspection');
  const reportedOutcome = ref<PlatformIntegrationSubmission['reportedOutcome']>('unresolved');
  const applicationHash = ref('');
  const deviceScope = ref<PlatformIntegrationSubmission['deviceScope']>('serverWorker');
  const observedAtLocal = ref('');
  const scopeNote = ref('');
  const assessmentScope = ref<PlatformIntegrationAssessment['scope']>('accountIdentity');
  const assessmentDecision = ref<PlatformIntegrationAssessment['decision']>('inconclusive');
  const assessmentReason = ref('');
  const selectedSubmissionId = ref('');
  const downloadedSubmissionId = ref('');
  const reviewedSubmissionId = ref('');
  const artifact = ref<null | PlatformEvidenceArtifact>(null);
  const submission = ref<null | PlatformIntegrationSubmission>(null);
  const assessment = ref<null | PlatformIntegrationAssessment>(null);
  const submissions = ref<PlatformIntegrationSubmission[]>([]);
  const assessments = ref<PlatformIntegrationAssessment[]>([]);
  const submissionPage = ref(1);
  const assessmentPage = ref(1);
  const submissionTotal = ref(0);
  const assessmentTotal = ref(0);
  const uploading = ref(false);
  const submitting = ref(false);
  const assessing = ref(false);
  const recovering = ref(false);
  const downloading = ref(false);
  const listingSubmissions = ref(false);
  const listingAssessments = ref(false);
  const error = ref('');
  const listError = ref('');
  const uncertain = ref<null | Stage>(null);
  const downloadUrls = new Set<string>();
  let epoch = 0;
  let submissionListRequest = 0;
  let assessmentListRequest = 0;

  const requestId = (stage: Stage) =>
    typeof route.query[`${stage}EvidenceRequestId`] === 'string'
      ? route.query[`${stage}EvidenceRequestId`] as string
      : '';
  const requestWorkspace = (stage: Stage) =>
    typeof route.query[`${stage}EvidenceWorkspaceId`] === 'string'
      ? route.query[`${stage}EvidenceWorkspaceId`] as string
      : '';

  watch(
    () => [
      scene.value?.sceneKey, scene.value?.version, rule.value?.ruleBundleId,
      rule.value?.version, rule.value?.ruleHash, workspaceId.value,
    ],
    () => {
      epoch++;
      submissionListRequest++;
      assessmentListRequest++;
      artifact.value = null;
      submission.value = null;
      assessment.value = null;
      submissions.value = [];
      assessments.value = [];
      selectedSubmissionId.value = '';
      downloadedSubmissionId.value = '';
      reviewedSubmissionId.value = '';
      submissionTotal.value = 0;
      assessmentTotal.value = 0;
      error.value = '';
      listError.value = '';
      uncertain.value = null;
      uploading.value = false;
      submitting.value = false;
      assessing.value = false;
      recovering.value = false;
      downloading.value = false;
      listingSubmissions.value = false;
      listingAssessments.value = false;
    },
  );
  watch(selectedSubmissionId, () => {
    downloadedSubmissionId.value = '';
    reviewedSubmissionId.value = '';
  });
  onUnmounted(() => {
    for (const url of downloadUrls) URL.revokeObjectURL(url);
    downloadUrls.clear();
  });

  const canUpload = computed(() =>
    canEvidence.value && ID.test(workspaceId.value.trim()) && !!rule.value
    && !!file.value && file.value.size > 0 && file.value.size <= MAX_FILE_BYTES
    && ['image/png', 'image/jpeg', 'application/pdf'].includes(file.value.type)
    && !requestId('artifact') && !uploading.value,
  );
  const canSubmit = computed(() =>
    canEvidence.value && !!scene.value && !!rule.value
    && ID.test(workspaceId.value.trim()) && ID.test(observationRunId.value.trim())
    && !!artifact.value && artifact.value.workspaceId === workspaceId.value.trim()
    && SHA256.test(applicationHash.value.trim())
    && !!observedAtLocal.value && !!scopeNote.value.trim()
    && scopeNote.value.trim().length <= 500 && !requestId('submission')
    && !uploading.value && !submitting.value,
  );
  const selectedSubmission = computed(() =>
    submissions.value.find((item) => item.id === selectedSubmissionId.value)
    ?? (submission.value?.id === selectedSubmissionId.value ? submission.value : null),
  );
  const canAssess = computed(() =>
    canReview.value && !!rule.value && ID.test(workspaceId.value.trim())
    && !!selectedSubmission.value && selectedSubmission.value.ruleHash === rule.value.ruleHash
    && selectedSubmission.value.ruleVersion === rule.value.version
    && selectedSubmission.value.sceneVersion === scene.value?.version
    && reviewedSubmissionId.value === selectedSubmissionId.value
    && !!assessmentReason.value.trim() && assessmentReason.value.trim().length <= 500
    && !requestId('assessment') && !assessing.value,
  );

  /** 在发出写请求之前将原请求键持久化到路由，响应不明时不换键重试。 */
  async function persist(stage: Stage, id: string, workspace: string) {
    await router.replace({
      query: {
        ...route.query,
        [`${stage}EvidenceRequestId`]: id,
        [`${stage}EvidenceWorkspaceId`]: workspace,
      },
    });
    return requestId(stage) === id && requestWorkspace(stage) === workspace;
  }

  /** 上传受控原件；失败后必须按原上传键只读恢复。 */
  async function upload() {
    const currentFile = file.value;
    const workspace = workspaceId.value.trim();
    if (!canUpload.value || !currentFile) return;
    const scope = epoch;
    const id = crypto.randomUUID();
    uploading.value = true;
    artifact.value = null;
    error.value = '';
    try {
      if (!await persist('artifact', id, workspace) || scope !== epoch) return;
      uncertain.value = 'artifact';
      const result = await uploadPlatformEvidenceArtifact(workspace, id, currentFile);
      if (scope !== epoch || requestId('artifact') !== id) return;
      if (result.workspaceId !== workspace || !SHA256.test(result.sha256))
        throw new Error('原件回执范围不一致，请按原请求恢复。');
      artifact.value = result;
      uncertain.value = null;
    } catch (cause) {
      if (scope === epoch) error.value = errorText(cause);
    } finally {
      if (scope === epoch) uploading.value = false;
    }
  }

  /** 采用原请求键恢复上传元数据，不再次上传对象。 */
  async function recoverArtifact() {
    const id = requestId('artifact');
    const workspace = requestWorkspace('artifact');
    if (!canRead.value || !UUID.test(id) || !ID.test(workspace) || recovering.value) return;
    const scope = epoch;
    recovering.value = true;
    error.value = '';
    try {
      const result = await getPlatformEvidenceArtifact(workspace, id);
      if (scope !== epoch || requestId('artifact') !== id) return;
      if (workspace !== workspaceId.value.trim() || result.workspaceId !== workspace)
        throw new Error('原件不属于当前 Workspace。');
      artifact.value = result;
      uncertain.value = null;
    } catch (cause) {
      if (scope === epoch) {
        error.value = errorText(cause);
        uncertain.value = 'artifact';
      }
    } finally {
      if (scope === epoch) recovering.value = false;
    }
  }

  /** 冻结原件与内部观察的材料声明；不是平台成功判定。 */
  async function submit() {
    const currentScene = scene.value;
    const currentRule = rule.value;
    const original = artifact.value;
    const workspace = workspaceId.value.trim();
    if (!canSubmit.value || !currentScene || !currentRule || !original) return;
    const observedAt = new Date(observedAtLocal.value);
    if (Number.isNaN(observedAt.getTime()) || observedAt.getTime() > Date.now()) {
      error.value = '观察时间无效或晚于当前时间。';
      return;
    }
    const scope = epoch;
    const id = crypto.randomUUID();
    submitting.value = true;
    error.value = '';
    try {
      if (!await persist('submission', id, workspace) || scope !== epoch) return;
      uncertain.value = 'submission';
      const result = await submitPlatformIntegrationEvidence({
        requestId: id,
        workspaceId: workspace,
        sceneKey: currentScene.sceneKey,
        ruleBundleId: currentRule.ruleBundleId,
        expectedSceneVersion: currentScene.version,
        expectedRuleVersion: currentRule.version,
        expectedRuleHash: currentRule.ruleHash,
        observationRunId: observationRunId.value.trim(),
        artifactReference: original.id,
        artifactSha256: original.sha256,
        applicationHash: applicationHash.value.trim(),
        sourceKind: sourceKind.value,
        reportedOutcome: reportedOutcome.value,
        deviceScope: deviceScope.value,
        observedAtUtc: observedAt.toISOString().slice(0, 19),
        scopeNote: scopeNote.value.trim(),
      });
      if (scope !== epoch || requestId('submission') !== id) return;
      if (result.requestId !== id || result.workspaceId !== workspace
        || result.ruleHash !== currentRule.ruleHash || result.artifactReference !== original.id)
        throw new Error('提交回执与原请求不一致，请按原请求恢复。');
      submission.value = result;
      uncertain.value = null;
      void loadSubmissions(1);
    } catch (cause) {
      if (scope === epoch) error.value = errorText(cause);
    } finally {
      if (scope === epoch) submitting.value = false;
    }
  }

  /** 原键只读恢复材料，切换规则后不采用过期响应。 */
  async function recoverSubmission() {
    const id = requestId('submission');
    const workspace = requestWorkspace('submission');
    if (!canRead.value || !UUID.test(id) || !ID.test(workspace) || recovering.value) return;
    const scope = epoch;
    recovering.value = true;
    error.value = '';
    try {
      const result = await getPlatformIntegrationSubmission(workspace, id);
      if (scope !== epoch || requestId('submission') !== id) return;
      if (workspace !== workspaceId.value.trim() || result.workspaceId !== workspace
        || result.sceneKey !== scene.value?.sceneKey
        || result.ruleBundleId !== rule.value?.ruleBundleId)
        throw new Error('原材料不属于当前空间或规则版本。');
      submission.value = result;
      uncertain.value = null;
    } catch (cause) {
      if (scope === epoch) {
        error.value = errorText(cause);
        uncertain.value = 'submission';
      }
    } finally {
      if (scope === epoch) recovering.value = false;
    }
  }

  /** 读取受控规则的材料页，防止旧响应覆盖新 Workspace。 */
  async function loadSubmissions(page: number) {
    const currentScene = scene.value;
    const currentRule = rule.value;
    const workspace = workspaceId.value.trim();
    if (!canRead.value || !currentScene || !currentRule || !ID.test(workspace)) return;
    const scope = epoch;
    const request = ++submissionListRequest;
    listingSubmissions.value = true;
    listError.value = '';
    try {
      const result = await listPlatformIntegrationSubmissions({
        workspaceId: workspace, sceneKey: currentScene.sceneKey,
        ruleBundleId: currentRule.ruleBundleId, page, pageSize: PAGE_SIZE,
      });
      if (scope !== epoch || request !== submissionListRequest) return;
      if (result.records.some((item) =>
        item.workspaceId !== workspace
        || item.sceneKey !== currentScene.sceneKey
        || item.ruleBundleId !== currentRule.ruleBundleId))
        throw new Error('材料页与当前规则不一致。');
      submissions.value = result.records;
      submissionPage.value = page;
      submissionTotal.value = result.totalCount;
    } catch (cause) {
      if (scope === epoch && request === submissionListRequest) listError.value = errorText(cause);
    } finally {
      if (scope === epoch && request === submissionListRequest) listingSubmissions.value = false;
    }
  }

  /** 读回选择的原件以供评审；下载本身不代表内容真实性。 */
  async function downloadSelected() {
    const selected = selectedSubmission.value;
    if (!canReview.value || !selected || selected.workspaceId !== workspaceId.value.trim()
      || downloading.value) return;
    const scope = epoch;
    downloading.value = true;
    error.value = '';
    downloadedSubmissionId.value = '';
    reviewedSubmissionId.value = '';
    try {
      const blob = await downloadPlatformEvidenceArtifact(selected.workspaceId, selected.artifactReference);
      if (scope !== epoch || selectedSubmissionId.value !== selected.id) return;
      const url = URL.createObjectURL(blob);
      downloadUrls.add(url);
      const link = document.createElement('a');
      link.href = url;
      link.download = `integration-evidence-${selected.artifactReference}.bin`;
      link.click();
      window.setTimeout(() => {
        URL.revokeObjectURL(url);
        downloadUrls.delete(url);
      }, 60_000);
      downloadedSubmissionId.value = selected.id;
    } catch (cause) {
      if (scope === epoch) error.value = errorText(cause);
    } finally {
      if (scope === epoch) downloading.value = false;
    }
  }

  /** 下载完成后由评审人显式确认已检查原件，再开放意见提交。 */
  function confirmReview(checked: boolean) {
    reviewedSubmissionId.value = checked && downloadedSubmissionId.value === selectedSubmissionId.value
      ? selectedSubmissionId.value : '';
  }

  /** 每次评审只判断一份材料的一个范围，后台仍会复核职责分离。 */
  async function assess() {
    const currentScene = scene.value;
    const currentRule = rule.value;
    const workspace = workspaceId.value.trim();
    if (!canAssess.value || !currentScene || !currentRule) return;
    const scope = epoch;
    const id = crypto.randomUUID();
    assessing.value = true;
    error.value = '';
    try {
      if (!await persist('assessment', id, workspace) || scope !== epoch) return;
      uncertain.value = 'assessment';
      const result = await assessPlatformIntegrationEvidence({
        requestId: id, workspaceId: workspace, submissionId: selectedSubmissionId.value,
        expectedSceneVersion: currentScene.version,
        expectedRuleVersion: currentRule.version,
        expectedRuleHash: currentRule.ruleHash,
        scope: assessmentScope.value,
        decision: assessmentDecision.value,
        reason: assessmentReason.value.trim(),
      });
      if (scope !== epoch || requestId('assessment') !== id) return;
      if (result.requestId !== id || result.workspaceId !== workspace
        || result.ruleHash !== currentRule.ruleHash
        || result.submissionId !== selectedSubmissionId.value)
        throw new Error('核对回执与原请求不一致，请按原请求恢复。');
      assessment.value = result;
      uncertain.value = null;
      void loadAssessments(1);
    } catch (cause) {
      if (scope === epoch) error.value = errorText(cause);
    } finally {
      if (scope === epoch) assessing.value = false;
    }
  }

  /** 评审原键只读恢复，不再重复下载或登记。 */
  async function recoverAssessment() {
    const id = requestId('assessment');
    const workspace = requestWorkspace('assessment');
    if (!canReview.value || !UUID.test(id) || !ID.test(workspace) || recovering.value) return;
    const scope = epoch;
    recovering.value = true;
    error.value = '';
    try {
      const result = await getPlatformIntegrationAssessment(workspace, id);
      if (scope !== epoch || requestId('assessment') !== id) return;
      if (workspace !== workspaceId.value.trim() || result.workspaceId !== workspace
        || result.sceneKey !== scene.value?.sceneKey
        || result.ruleBundleId !== rule.value?.ruleBundleId)
        throw new Error('原意见不属于当前空间或规则。');
      assessment.value = result;
      uncertain.value = null;
    } catch (cause) {
      if (scope === epoch) {
        error.value = errorText(cause);
        uncertain.value = 'assessment';
      }
    } finally {
      if (scope === epoch) recovering.value = false;
    }
  }

  /** 分页读取独立意见，不把其中任何决定映射为规则状态。 */
  async function loadAssessments(page: number) {
    const currentScene = scene.value;
    const currentRule = rule.value;
    const workspace = workspaceId.value.trim();
    if (!canReview.value || !currentScene || !currentRule || !ID.test(workspace)) return;
    const scope = epoch;
    const request = ++assessmentListRequest;
    listingAssessments.value = true;
    listError.value = '';
    try {
      const result = await listPlatformIntegrationAssessments({
        workspaceId: workspace, sceneKey: currentScene.sceneKey,
        ruleBundleId: currentRule.ruleBundleId, page, pageSize: PAGE_SIZE,
      });
      if (scope !== epoch || request !== assessmentListRequest) return;
      if (result.records.some((item) =>
        item.workspaceId !== workspace
        || item.sceneKey !== currentScene.sceneKey
        || item.ruleBundleId !== currentRule.ruleBundleId))
        throw new Error('意见页与当前规则不一致。');
      assessments.value = result.records;
      assessmentPage.value = page;
      assessmentTotal.value = result.totalCount;
    } catch (cause) {
      if (scope === epoch && request === assessmentListRequest) listError.value = errorText(cause);
    } finally {
      if (scope === epoch && request === assessmentListRequest) listingAssessments.value = false;
    }
  }

  /** 只有原请求已确认写入时才能清理 URL；不会删除任何后台记录。 */
  async function clearResolved(stage: Stage) {
    const resolved = stage === 'artifact' ? artifact.value
      : stage === 'submission' ? submission.value : assessment.value;
    if (!resolved || !requestId(stage)) return;
    await router.replace({
      query: {
        ...route.query,
        [`${stage}EvidenceRequestId`]: undefined,
        [`${stage}EvidenceWorkspaceId`]: undefined,
      },
    });
    if (stage === 'submission') submission.value = null;
    if (stage === 'assessment') assessment.value = null;
    uncertain.value = null;
  }

  return {
    workspaceId, file, observationRunId, sourceKind, reportedOutcome,
    applicationHash, deviceScope, observedAtLocal, scopeNote,
    assessmentScope, assessmentDecision, assessmentReason, selectedSubmissionId,
    downloadedSubmissionId, reviewedSubmissionId, artifact, submission, assessment, submissions, assessments,
    submissionPage, assessmentPage, submissionTotal, assessmentTotal,
    uploading, submitting, assessing, recovering, downloading,
    listingSubmissions, listingAssessments, error,
    listError, uncertain, requestId, requestWorkspace, canUpload, canSubmit, canAssess,
    selectedSubmission,
    upload, recoverArtifact, submit, recoverSubmission, loadSubmissions,
    downloadSelected, confirmReview, assess, recoverAssessment, loadAssessments, clearResolved,
  };
}
