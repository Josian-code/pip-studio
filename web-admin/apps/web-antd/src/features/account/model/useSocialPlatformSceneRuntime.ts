import type {
  PlatformApplication,
  PlatformEvidence,
  PlatformEvidenceSavePayload,
  PlatformEvidenceType,
  PlatformConfigJsonValue,
  PlatformRule,
  PlatformRuleOfflineCheck,
  PlatformRuleOfflineCheckPayload,
  PlatformRuleOfflineRun,
  PlatformRuleSpec,
  SocialPlatformScene,
} from '../api/social-platform.api';
import type {
  PublishAdapterCatalog,
  PublishAdapterPlatform,
  PublishRuleImpact,
} from '#/features/publish';

import { computed, onBeforeUnmount, onMounted, ref, toRaw, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import dayjs from 'dayjs';

import { getCurrentAdminPermissions } from '#/features/admin';
import {
  getPublishRuleImpact,
  getPublishAdapterPlatformDeclaration,
  listPublishAdapterDeclarations,
} from '#/features/publish';

import { exportPlatformConfigPackage } from '../api/platform-config-package.api';
import { listPlatformApplications } from '../api/social-platform.api';
import {
  appendSocialPlatformEvidence,
  checkSocialPlatformRuleOffline,
  emergencyDisableSocialPlatformScene,
  getSocialPlatformRuleOfflineRun,
  getSocialPlatform,
  getSocialPlatformScene,
  listSocialPlatformRuleOfflineRuns,
  listSocialPlatformEvidence,
  listSocialPlatformRules,
  recordSocialPlatformRuleOffline,
  saveSocialPlatformRuleDraft,
  validateSocialPlatformRule,
} from '../api/social-platform.api';
import { diffPlatformRule } from '../lib/platform-rule-diff';

/** 规则和资料只按明确场景物理分页，不加载平台的全部历史。 */
const PAGE_SIZE = 20;
type RuleField = PlatformRuleSpec['fields'][number];
type MediaRule = PlatformRuleSpec['mediaRules'][number];
type MediaLimitKey = Exclude<keyof MediaRule, 'mimeTypes' | 'role'>;

function errorText(error: unknown) {
  return error instanceof Error ? error.message : '请求失败，请重新读取。';
}

function parseSyntheticFields(
  text: string,
): Record<string, PlatformConfigJsonValue> {
  const value: unknown = JSON.parse(text);
  if (!value || typeof value !== 'object' || Array.isArray(value))
    throw new Error('合成字段样例必须是 JSON 对象。');
  return value as Record<string, PlatformConfigJsonValue>;
}

/** 复杂条件 Schema 由后端受限编译器验证；前端只检查 JSON 封套类型。 */
function parseSpec(text: string): PlatformRuleSpec {
  const value: unknown = JSON.parse(text);
  if (
    !value ||
    typeof value !== 'object' ||
    Array.isArray(value) ||
    !('schemaVersion' in value) ||
    (value.schemaVersion !== 1 && value.schemaVersion !== 2)
  )
    throw new Error('规则必须是 schemaVersion=1 或 2 的 JSON 对象。');
  return value as PlatformRuleSpec;
}

/** 结构化编辑只处理明确的根字段；复杂条件和子 Schema 原样留在 JSON 中。 */
function rootProperties(spec: PlatformRuleSpec) {
  const schema = spec.fieldsSchema;
  const properties = schema?.properties;
  if (
    typeof spec.adapterKey !== 'string' ||
    typeof spec.minAdapterVersion !== 'number' ||
    typeof spec.maxAdapterVersion !== 'number' ||
    typeof spec.connectionStrategyKey !== 'string' ||
    typeof spec.stylePolicyKey !== 'string' ||
    typeof spec.stylePolicyVersion !== 'number' ||
    !Array.isArray(spec.requiredScopes) ||
    !spec.requiredScopes.every((scope) => typeof scope === 'string') ||
    !Array.isArray(spec.fields) ||
    !spec.fields.every(
      (field) =>
        field &&
        typeof field.key === 'string' &&
        typeof field.label === 'string' &&
        typeof field.source === 'string' &&
        typeof field.userConfirmationRequired === 'boolean',
    ) ||
    !Array.isArray(spec.mediaRules) ||
    !spec.mediaRules.every(
      (media) =>
        media &&
        typeof media.role === 'string' &&
        Array.isArray(media.mimeTypes) &&
        media.mimeTypes.every((mime) => typeof mime === 'string'),
    ) ||
    !schema ||
    typeof schema !== 'object' ||
    Array.isArray(schema) ||
    (schema.required !== undefined &&
      (!Array.isArray(schema.required) ||
        !schema.required.every((key) => typeof key === 'string'))) ||
    !properties ||
    typeof properties !== 'object' ||
    Array.isArray(properties)
  )
    return null;
  return properties as Record<string, PlatformRuleSpec['fieldsSchema']>;
}

/** 管理员场景详情、受限结构校验和 CAS 草稿；不处理评审或真实投递。 */
export function useSocialPlatformSceneRuntime() {
  const route = useRoute();
  const router = useRouter();
  const sceneKey = computed(() =>
    typeof route.params.sceneKey === 'string' ? route.params.sceneKey : '',
  );
  const monitorWorkspaceId = computed(() =>
    typeof route.query.workspaceId === 'string' ? route.query.workspaceId : '',
  );
  const monitorAttemptId = computed(() =>
    typeof route.query.attemptId === 'string' ? route.query.attemptId : '',
  );
  const monitorRuleBundleId = computed(() =>
    typeof route.query.ruleBundleId === 'string' ? route.query.ruleBundleId : '',
  );
  const permissions = ref<string[]>([]);
  const permissionReady = ref(false);
  const permissionError = ref('');
  const canRead = computed(() =>
    permissions.value.includes('socialPlatform.read'),
  );
  const canEdit = computed(
    () =>
      canRead.value && permissions.value.includes('socialPlatform.config.edit'),
  );
  const canResourceEdit = computed(
    () =>
      canRead.value &&
      permissions.value.includes('socialPlatform.resource.edit'),
  );
  const canReview = computed(
    () =>
      canRead.value && permissions.value.includes('socialPlatform.rule.review'),
  );
  const canVerify = computed(
    () =>
      canReview.value && permissions.value.includes('socialPlatform.rule.activate'),
  );
  const canApprove = computed(
    () => canRead.value && permissions.value.includes('socialPlatform.rule.activate'),
  );
  // Real account actions remain Workspace-scoped; this flag only controls
  // whether the admin UI exposes the controlled test-operation entry.
  const canTestOperate = computed(
    () =>
      canRead.value &&
      canReview.value &&
      permissions.value.includes('socialPlatform.integration.edit'),
  );
  const scene = ref<SocialPlatformScene | null>(null);
  const sceneLoading = ref(false);
  const sceneError = ref('');
  const canEmergencyDisable = computed(
    () =>
      canRead.value &&
      permissions.value.includes('socialPlatform.emergency.disable') &&
      !!scene.value &&
      !scene.value.emergencyDisabled &&
      !disableUncertain.value,
  );
  const disableOpen = ref(false);
  const disableSnapshot = ref<SocialPlatformScene | null>(null);
  const disableReason = ref('');
  const disableLoading = ref(false);
  const disableUncertain = ref(false);
  const disableError = ref('');
  const disableSuccess = ref(false);
  const canConfirmDisable = computed(
    () =>
      canEmergencyDisable.value &&
      disableOpen.value &&
      !disableLoading.value &&
      !!disableSnapshot.value &&
      scene.value?.version === disableSnapshot.value.version &&
      !!disableReason.value.trim() &&
      disableReason.value.trim().length <= 500,
  );
  const rules = ref<PlatformRule[]>([]);
  const rulePage = ref(1);
  const ruleTotal = ref(0);
  const ruleLoading = ref(false);
  const ruleError = ref('');
  const selectedRule = ref<PlatformRule | null>(null);
  const positiveFieldsText = ref('{}');
  const negativeFieldsText = ref('{"__unexpected":true}');
  const mediaChecked = ref(false);
  const positiveMediaText = ref('{}');
  const negativeMediaText = ref('{"__unexpected":[]}');
  const offlineLoading = ref(false);
  const offlineError = ref('');
  const offlineResult = ref<PlatformRuleOfflineCheck | null>(null);
  const offlineRecord = ref<PlatformRuleOfflineRun | null>(null);
  const recoveredOfflineRun = ref<PlatformRuleOfflineRun | null>(null);
  const offlineResolved = ref(false);
  const offlineRunPage = ref(1);
  const offlineRunTotal = ref(0);
  const offlineRuns = ref<PlatformRuleOfflineRun[]>([]);
  const offlineHistoryLoading = ref(false);
  const offlineHistoryError = ref('');
  const offlineRecording = ref(false);
  const offlineRecovering = ref(false);
  const offlineRecoveryError = ref('');
  const offlineUncertain = ref(false);
  const offlineRequestId = computed(() =>
    typeof route.query.offlineRunRequestId === 'string'
      ? route.query.offlineRunRequestId
      : '',
  );
  let offlineHistoryRequest = 0;
  let offlineRecoveryRequest = 0;
  let offlineRequest = 0;
  watch(
    [
      positiveFieldsText,
      negativeFieldsText,
      positiveMediaText,
      negativeMediaText,
      mediaChecked,
    ],
    () => {
      offlineRequest++;
      offlineLoading.value = false;
      offlineResult.value = null;
      offlineRecord.value = null;
      offlineError.value = '';
    },
  );
  const evidence = ref<PlatformEvidence[]>([]);
  const evidencePage = ref(1);
  const evidenceTotal = ref(0);
  const evidenceLoading = ref(false);
  const evidenceError = ref('');
  const exportEvidenceIds = ref<string[]>([]);
  const exporting = ref(false);
  const exportError = ref('');
  const adapter = ref<PublishAdapterPlatform | null>(null);
  const adapterLoading = ref(false);
  const adapterError = ref('');
  const ruleImpact = ref<PublishRuleImpact | null>(null);
  const impactLoading = ref(false);
  const impactError = ref('');
  const editorOpen = ref(false);
  const editorMode = ref<'create' | 'update'>('create');
  const editorText = ref('');
  const editorReason = ref('');
  const editorError = ref('');
  const validatedHash = ref('');
  const editorReference = ref<PlatformRule | null>(null);
  const editorSpec = computed(() => {
    try {
      const spec = parseSpec(editorText.value);
      return rootProperties(spec) ? spec : null;
    } catch {
      return null;
    }
  });
  const editorChanges = computed(() =>
    editorReference.value && editorSpec.value
      ? diffPlatformRule(editorReference.value.spec, editorSpec.value)
      : [],
  );
  const editorCatalog = ref<PublishAdapterCatalog['records']>([]);
  const editorCatalogCursor = ref<null | string>(null);
  const editorCatalogLoading = ref(false);
  const editorCatalogError = ref('');
  const editorApplications = ref<PlatformApplication[]>([]);
  const editorApplicationsLoading = ref(false);
  const editorApplicationsLoaded = ref(false);
  const editorApplicationsError = ref('');
  const editorAdapter = ref<PublishAdapterPlatform | null>(null);
  const editorAdapterLoading = ref(false);
  const editorAdapterError = ref('');
  const editorCombination = computed(() => {
    const currentScene = scene.value;
    if (!currentScene || !editorAdapter.value) return null;
    const matches = editorAdapter.value.combinations.filter(
      (item) =>
        item.contentType === currentScene.contentType &&
        item.presentationSubtype === currentScene.presentationSubtype &&
        item.deliveryMode === currentScene.deliveryMode &&
        item.deliveryAction === currentScene.deliveryAction &&
        item.successMeaning === currentScene.successMeaning,
    );
    return matches.length === 1 ? (matches[0] ?? null) : null;
  });
  const configuredApplicationRequired = computed(
    () =>
      editorSpec.value?.schemaVersion === 2 &&
      !!editorSpec.value.protocolBinding,
  );
  const configuredApplicationMissing = computed(
    () =>
      configuredApplicationRequired.value &&
      !editorSpec.value?.protocolBinding?.applicationKey?.trim(),
  );
  const configuredApplicationUnavailable = computed(() => {
    const applicationKey = editorSpec.value?.protocolBinding?.applicationKey?.trim();
    if (!configuredApplicationRequired.value || !applicationKey) return false;
    if (!editorApplicationsLoaded.value) return true;
    return !editorApplications.value.some(
      (application) =>
        application.applicationKey === applicationKey &&
        application.status === 'active',
    );
  });
  const validating = ref(false);
  const saving = ref(false);
  const saveUncertain = ref(false);
  const savedRule = ref<PlatformRule | null>(null);
  const canEvidence = computed(
    () =>
      canRead.value &&
      permissions.value.includes('socialPlatform.evidence.edit'),
  );
  const evidenceFormOpen = ref(false);
  const evidenceSourceType = ref<PlatformEvidenceType>('officialDocument');
  const evidenceReference = ref('');
  const evidenceObservedAt = ref('');
  const evidenceReviewDueAt = ref('');
  const evidenceSummary = ref('');
  const evidenceConflicts = ref('');
  const evidenceReason = ref('');
  const evidenceBindRule = ref(false);
  const evidenceSaving = ref(false);
  const evidenceSaveError = ref('');
  const evidenceUncertain = ref(false);
  const evidenceSaved = ref(false);
  const evidenceBaseline = ref<{
    rule: null | PlatformRule;
    scene: SocialPlatformScene;
  } | null>(null);
  const canAppendEvidence = computed(
    () =>
      canEvidence.value &&
      evidenceFormOpen.value &&
      !evidenceSaving.value &&
      !evidenceUncertain.value &&
      !!evidenceBaseline.value &&
      !!evidenceReference.value.trim() &&
      !!evidenceSummary.value.trim() &&
      !!evidenceReason.value.trim() &&
      evidenceReason.value.trim().length <= 500 &&
      !!evidenceObservedAt.value,
  );
  const editorBaseline = ref<{
    ruleBundleId: null | string;
    ruleVersion: null | string;
    sceneVersion: string;
  } | null>(null);
  const canSave = computed(
    () =>
      canEdit.value &&
      editorOpen.value &&
      !saving.value &&
      !validating.value &&
      !saveUncertain.value &&
      !!validatedHash.value &&
      !!editorReason.value.trim() &&
      editorReason.value.trim().length <= 500 &&
      !configuredApplicationMissing.value &&
      !configuredApplicationUnavailable.value &&
      !editorApplicationsLoading.value &&
      !editorApplicationsError.value,
  );
  let epoch = 0;
  let sceneRequest = 0;
  let ruleRequest = 0;
  let evidenceRequest = 0;
  let adapterRequest = 0;
  let impactRequest = 0;
  let editorCatalogRequest = 0;
  let editorApplicationsRequest = 0;
  let editorAdapterRequest = 0;
  let draftRevision = 0;

  /** 读取权限后只加载当前 URL 所指的场景。 */
  async function initialize() {
    const current = ++epoch;
    permissionReady.value = false;
    permissionError.value = '';
    permissions.value = [];
    try {
      const snapshot = await getCurrentAdminPermissions();
      if (current !== epoch) return;
      permissions.value = snapshot.permissions.map((item) => item.key);
      if (canRead.value) {
        refresh();
        if (offlineRequestId.value) void recoverOfflineRun();
      }
    } catch (error) {
      if (current === epoch) permissionError.value = errorText(error);
    } finally {
      if (current === epoch) permissionReady.value = true;
    }
  }

  async function loadScene() {
    if (!canRead.value || !sceneKey.value) return;
    const current = ++sceneRequest;
    const scope = epoch;
    const key = sceneKey.value;
    sceneLoading.value = true;
    sceneError.value = '';
    try {
      const result = await getSocialPlatformScene(key);
      if (current !== sceneRequest || scope !== epoch || key !== sceneKey.value)
        return;
      scene.value = result;
      if (
        offlineResult.value &&
        offlineResult.value.sceneVersion !== result.version
      )
        offlineResult.value = null;
      if (
        offlineRecord.value &&
        offlineRecord.value.result.sceneVersion !== result.version
      )
        offlineRecord.value = null;
      if (selectedRule.value) {
        void loadAdapter(selectedRule.value, result);
        void loadImpact(selectedRule.value, result);
      }
    } catch (error) {
      if (current === sceneRequest && scope === epoch)
        sceneError.value = errorText(error);
    } finally {
      if (current === sceneRequest && scope === epoch)
        sceneLoading.value = false;
    }
  }

  function beginEmergencyDisable() {
    if (!canEmergencyDisable.value || !scene.value) return;
    disableSnapshot.value = structuredClone(toRaw(scene.value));
    disableReason.value = '';
    disableError.value = '';
    disableSuccess.value = false;
    disableOpen.value = true;
  }

  /** 结果未知不能用原 CAS 盲重试；重新读取后由管理员核对停用状态。 */
  async function emergencyDisableScene() {
    const baseline = disableSnapshot.value;
    if (!canConfirmDisable.value || !baseline) return;
    const scope = epoch;
    const key = sceneKey.value;
    disableLoading.value = true;
    disableError.value = '';
    try {
      const result = await emergencyDisableSocialPlatformScene({
        sceneKey: baseline.sceneKey,
        expectedVersion: baseline.version,
        reason: disableReason.value.trim(),
      });
      if (scope !== epoch || key !== sceneKey.value) return;
      if (
        result.sceneKey !== baseline.sceneKey ||
        result.platformKey !== baseline.platformKey ||
        !result.disabled ||
        !result.emergencyDisabled
      )
        throw new Error('停用回执与目标场景不一致，请重新读取。');
      scene.value = result;
      offlineRequest++;
      offlineLoading.value = false;
      offlineResult.value = null;
      disableOpen.value = false;
      disableSuccess.value = true;
    } catch (error) {
      if (scope === epoch && key === sceneKey.value) {
        disableError.value = errorText(error);
        disableUncertain.value = true;
      }
    } finally {
      if (scope === epoch) disableLoading.value = false;
    }
  }

  function closeEmergencyDisable() {
    if (disableLoading.value) return;
    disableOpen.value = false;
    if (disableUncertain.value) void loadScene();
  }

  /** 翻页撤销当前规则/适配器投影，不能跨页误用旧版本 CAS。 */
  async function loadRules(nextPage = rulePage.value) {
    if (!canRead.value || !sceneKey.value) return;
    const current = ++ruleRequest;
    const scope = epoch;
    const key = sceneKey.value;
    ruleLoading.value = true;
    ruleError.value = '';
    rules.value = [];
    selectedRule.value = null;
    offlineRequest++;
    offlineLoading.value = false;
    offlineResult.value = null;
    offlineRecord.value = null;
    offlineRuns.value = [];
    offlineRunTotal.value = 0;
    offlineRunPage.value = 1;
    offlineHistoryRequest++;
    offlineHistoryLoading.value = false;
    offlineHistoryError.value = '';
    offlineError.value = '';
    adapter.value = null;
    adapterRequest++;
    adapterLoading.value = false;
    adapterError.value = '';
    impactRequest++;
    ruleImpact.value = null;
    impactLoading.value = false;
    impactError.value = '';
    try {
      const result = await listSocialPlatformRules({
        sceneKey: key,
        page: nextPage,
        pageSize: PAGE_SIZE,
      });
      if (current !== ruleRequest || scope !== epoch || key !== sceneKey.value)
        return;
      rules.value = result.records;
      ruleTotal.value = result.totalCount;
      rulePage.value = nextPage;
      const requestedRule = monitorRuleBundleId.value;
      if (requestedRule) {
        const match = result.records.find(
          (item) => item.ruleBundleId === requestedRule,
        );
        if (match) selectRule(match.ruleBundleId);
      }
    } catch (error) {
      if (current === ruleRequest && scope === epoch)
        ruleError.value = errorText(error);
    } finally {
      if (current === ruleRequest && scope === epoch) ruleLoading.value = false;
    }
  }

  /** 证据是查阅记录，不能作为真实账号联调的替代。 */
  async function loadEvidence(nextPage = evidencePage.value) {
    if (!canRead.value || !sceneKey.value) return;
    const current = ++evidenceRequest;
    const scope = epoch;
    const key = sceneKey.value;
    evidenceLoading.value = true;
    evidenceError.value = '';
    try {
      const result = await listSocialPlatformEvidence({
        sceneKey: key,
        page: nextPage,
        pageSize: PAGE_SIZE,
      });
      if (
        current !== evidenceRequest ||
        scope !== epoch ||
        key !== sceneKey.value
      )
        return;
      evidence.value = result.records;
      evidenceTotal.value = result.totalCount;
      evidencePage.value = nextPage;
      exportEvidenceIds.value = [];
    } catch (error) {
      if (current === evidenceRequest && scope === epoch)
        evidenceError.value = errorText(error);
    } finally {
      if (current === evidenceRequest && scope === epoch)
        evidenceLoading.value = false;
    }
  }

  async function loadAdapter(
    rule: PlatformRule,
    currentScene: SocialPlatformScene,
  ) {
    const current = ++adapterRequest;
    const scope = epoch;
    adapter.value = null;
    adapterError.value = '';
    adapterLoading.value = true;
    try {
      const result = await getPublishAdapterPlatformDeclaration(
        rule.spec.adapterKey,
        currentScene.platformKey,
      );
      if (
        current !== adapterRequest ||
        scope !== epoch ||
        selectedRule.value?.ruleBundleId !== rule.ruleBundleId
      )
        return;
      adapter.value = result;
    } catch (error) {
      if (current === adapterRequest && scope === epoch)
        adapterError.value = errorText(error);
    } finally {
      if (current === adapterRequest && scope === epoch)
        adapterLoading.value = false;
    }
  }

  /** 影响统计按当前场景与明确规则读取；旧响应不得覆盖已切换的规则。 */
  async function loadImpact(
    rule: PlatformRule,
    currentScene: SocialPlatformScene,
  ) {
    const current = ++impactRequest;
    const scope = epoch;
    ruleImpact.value = null;
    impactError.value = '';
    impactLoading.value = true;
    try {
      const result = await getPublishRuleImpact({
        sceneKey: currentScene.sceneKey,
        ruleBundleId: rule.ruleBundleId,
        expectedSceneVersion: currentScene.version,
        expectedRuleVersion: rule.version,
        expectedRuleHash: rule.ruleHash,
      });
      if (
        current !== impactRequest ||
        scope !== epoch ||
        scene.value?.version !== currentScene.version ||
        selectedRule.value?.ruleBundleId !== rule.ruleBundleId ||
        selectedRule.value.version !== rule.version
      )
        return;
      if (
        result.sceneKey !== currentScene.sceneKey ||
        result.sceneVersion !== currentScene.version ||
        result.ruleBundleId !== rule.ruleBundleId ||
        result.ruleVersion !== rule.version ||
        result.ruleHash !== rule.ruleHash
      )
        throw new Error('影响快照与当前规则不一致，请重新读取。');
      ruleImpact.value = result;
    } catch (error) {
      if (current === impactRequest && scope === epoch)
        impactError.value = errorText(error);
    } finally {
      if (current === impactRequest && scope === epoch)
        impactLoading.value = false;
    }
  }

  /** 操作者明确选择一个历史版本；不把最新版本等同于当前生效指针。 */
  function selectRule(ruleBundleId: string) {
    const rule = rules.value.find((item) => item.ruleBundleId === ruleBundleId);
    if (!rule || !scene.value) return;
    selectedRule.value = rule;
    mediaChecked.value = false;
    offlineRequest++;
    offlineLoading.value = false;
    offlineResult.value = null;
    offlineRecord.value = null;
    offlineError.value = '';
    exportEvidenceIds.value = [];
    exportError.value = '';
    offlineRuns.value = [];
    offlineRunTotal.value = 0;
    offlineHistoryRequest++;
    offlineHistoryLoading.value = false;
    void loadAdapter(rule, scene.value);
    void loadImpact(rule, scene.value);
    void loadOfflineRuns(rule, 1);
  }

  /** 历史仅按明确场景与版本物理分页；样例字段原文不进入记录。 */
  async function loadOfflineRuns(
    rule = selectedRule.value,
    nextPage = offlineRunPage.value,
  ) {
    if (!canRead.value || !rule || !scene.value) return;
    const request = ++offlineHistoryRequest;
    const scope = epoch;
    const key = sceneKey.value;
    offlineHistoryLoading.value = true;
    offlineHistoryError.value = '';
    try {
      const result = await listSocialPlatformRuleOfflineRuns({
        sceneKey: key,
        ruleBundleId: rule.ruleBundleId,
        page: nextPage,
        pageSize: PAGE_SIZE,
      });
      if (
        request !== offlineHistoryRequest ||
        scope !== epoch ||
        key !== sceneKey.value ||
        selectedRule.value?.ruleBundleId !== rule.ruleBundleId
      )
        return;
      offlineRuns.value = result.records;
      offlineRunTotal.value = result.totalCount;
      offlineRunPage.value = nextPage;
    } catch (error) {
      if (request === offlineHistoryRequest && scope === epoch)
        offlineHistoryError.value = errorText(error);
    } finally {
      if (request === offlineHistoryRequest && scope === epoch)
        offlineHistoryLoading.value = false;
    }
  }

  /** 查询历史结论只显示与当前规则 CAS 一致的记录。 */
  function viewOfflineRun(id: string) {
    const record = offlineRuns.value.find((item) => item.id === id);
    if (!record) return;
    if (!scene.value || !selectedRule.value) return;
    if (
      record.sceneKey !== scene.value.sceneKey ||
      record.result.ruleBundleId !== selectedRule.value.ruleBundleId ||
      record.result.ruleHash !== selectedRule.value.ruleHash ||
      record.result.ruleVersion !== selectedRule.value.version ||
      record.result.sceneVersion !== scene.value.version
    )
      return;
    offlineResult.value = null;
    offlineRecord.value = record;
  }

  function offlinePayload(): PlatformRuleOfflineCheckPayload {
    const currentScene = scene.value;
    const rule = selectedRule.value;
    if (!currentScene || !rule) throw new Error('请先选择明确场景和规则版本。');
    return {
      sceneKey: currentScene.sceneKey,
      ruleBundleId: rule.ruleBundleId,
      expectedSceneVersion: currentScene.version,
      expectedRuleVersion: rule.version,
      expectedRuleHash: rule.ruleHash,
      samples: [
        {
          name: '预期通过',
          fields: parseSyntheticFields(positiveFieldsText.value),
          expectedAccepted: true,
          ...(mediaChecked.value
            ? {
                mediaManifest: parseSyntheticFields(positiveMediaText.value),
                expectedMediaAccepted: true,
              }
            : {}),
        },
        {
          name: '预期拒绝',
          fields: parseSyntheticFields(negativeFieldsText.value),
          expectedAccepted: false,
          ...(mediaChecked.value
            ? {
                mediaManifest: parseSyntheticFields(negativeMediaText.value),
                expectedMediaAccepted: false,
              }
            : {}),
        },
      ],
    };
  }

  /** 只构造无引用的图片规格示例；真实图片、上传和素材归属需另行验证。 */
  function setOfflineMediaChecked(enabled: boolean) {
    if (offlineRecording.value) return;
    mediaChecked.value = enabled;
    if (!enabled || !selectedRule.value) return;
    const manifest: Record<string, PlatformConfigJsonValue> = {};
    for (const rule of selectedRule.value.spec.mediaRules) {
      const mime = rule.mimeTypes.find((value) => value.startsWith('image/'));
      if (!mime) continue;
      manifest[rule.role] = Array.from(
        { length: Math.max(1, rule.minCount) },
        () => ({
          contentType: mime,
          sizeBytes: Math.min(rule.maxBytes ?? 1024, 1024),
          width: rule.minWidthPx ?? 1,
          height: rule.minHeightPx ?? 1,
        }),
      );
    }
    positiveMediaText.value = JSON.stringify(manifest, null, 2);
    const firstRole = Object.keys(manifest)[0];
    if (!firstRole) {
      negativeMediaText.value = '{"__unexpected":[]}';
      return;
    }
    const negative = structuredClone(manifest);
    const items = negative[firstRole];
    if (
      Array.isArray(items) &&
      items[0] &&
      typeof items[0] === 'object' &&
      !Array.isArray(items[0])
    )
      items[0].contentType = 'application/octet-stream';
    negativeMediaText.value = JSON.stringify(negative, null, 2);
  }

  /** 只检查当前明确场景和规则的合成字段；输入变化或切换选择时丢弃旧结果。 */
  async function checkOffline() {
    const currentScene = scene.value;
    const rule = selectedRule.value;
    if (
      !canRead.value ||
      !currentScene ||
      !rule ||
      offlineLoading.value ||
      offlineRecording.value
    )
      return;
    const scope = epoch;
    const request = ++offlineRequest;
    const positiveText = positiveFieldsText.value;
    const negativeText = negativeFieldsText.value;
    const positiveMedia = positiveMediaText.value;
    const negativeMedia = negativeMediaText.value;
    const checkMedia = mediaChecked.value;
    offlineLoading.value = true;
    offlineError.value = '';
    offlineResult.value = null;
    try {
      const result = await checkSocialPlatformRuleOffline(offlinePayload());
      if (
        scope !== epoch ||
        request !== offlineRequest ||
        scene.value?.version !== currentScene.version ||
        selectedRule.value?.ruleBundleId !== rule.ruleBundleId ||
        selectedRule.value?.version !== rule.version ||
        positiveFieldsText.value !== positiveText ||
        negativeFieldsText.value !== negativeText ||
        positiveMediaText.value !== positiveMedia ||
        negativeMediaText.value !== negativeMedia ||
        mediaChecked.value !== checkMedia
      )
        return;
      if (
        result.ruleBundleId !== rule.ruleBundleId ||
        result.ruleVersion !== rule.version ||
        result.sceneVersion !== currentScene.version ||
        result.ruleHash !== rule.ruleHash ||
        result.mediaChecked !== checkMedia
      )
        throw new Error('离线检查回执与所选规则不一致，请重新读取。');
      offlineResult.value = result;
    } catch (error) {
      if (scope === epoch && request === offlineRequest)
        offlineError.value = errorText(error);
    } finally {
      if (scope === epoch && request === offlineRequest)
        offlineLoading.value = false;
    }
  }

  /** 先固化原请求键到 URL 再写入；响应不明时只可回查，绝不自动重放。 */
  async function recordOfflineRun() {
    const currentScene = scene.value;
    const rule = selectedRule.value;
    if (
      !canEdit.value ||
      !currentScene ||
      !rule ||
      offlineRequestId.value ||
      offlineRecording.value ||
      offlineLoading.value
    )
      return;
    const scope = epoch;
    const request = ++offlineRequest;
    const key = sceneKey.value;
    const positiveText = positiveFieldsText.value;
    const negativeText = negativeFieldsText.value;
    const positiveMedia = positiveMediaText.value;
    const negativeMedia = negativeMediaText.value;
    const checkMedia = mediaChecked.value;
    offlineError.value = '';
    offlineRecoveryError.value = '';
    offlineResult.value = null;
    offlineRecord.value = null;
    offlineRecording.value = true;
    offlineResolved.value = false;
    recoveredOfflineRun.value = null;
    let submitted = false;
    try {
      const check = offlinePayload();
      const id = crypto.randomUUID();
      await router.replace({
        query: { ...route.query, offlineRunRequestId: id },
      });
      if (scope !== epoch || key !== sceneKey.value) return;
      if (offlineRequestId.value !== id)
        throw new Error('原请求键保存失败，未提交登记。');
      submitted = true;
      const result = await recordSocialPlatformRuleOffline({
        requestId: id,
        check,
      });
      if (scope !== epoch || key !== sceneKey.value) return;
      if (
        result.requestId !== id ||
        result.sceneKey !== key ||
        result.result.ruleBundleId !== rule.ruleBundleId ||
        result.result.ruleHash !== rule.ruleHash ||
        result.result.ruleVersion !== rule.version ||
        result.result.sceneVersion !== currentScene.version ||
        result.result.mediaChecked !== checkMedia
      )
        throw new Error('登记回执与原请求不一致，请只读回查。');
      offlineUncertain.value = false;
      offlineResolved.value = true;
      recoveredOfflineRun.value = result;
      if (
        request === offlineRequest &&
        selectedRule.value?.ruleBundleId === rule.ruleBundleId &&
        positiveFieldsText.value === positiveText &&
        negativeFieldsText.value === negativeText &&
        positiveMediaText.value === positiveMedia &&
        negativeMediaText.value === negativeMedia &&
        mediaChecked.value === checkMedia
      )
        offlineRecord.value = result;
      void loadOfflineRuns(rule, 1);
    } catch (error) {
      if (scope === epoch && key === sceneKey.value) {
        offlineError.value = errorText(error);
        offlineUncertain.value = submitted;
        offlineResolved.value = false;
      }
    } finally {
      if (scope === epoch) offlineRecording.value = false;
    }
  }

  /** 原请求只读恢复；查无记录仍保持结果未知，不创建新请求。 */
  async function recoverOfflineRun() {
    const id = offlineRequestId.value;
    if (!canRead.value || !id || offlineRecording.value) return;
    const request = ++offlineRecoveryRequest;
    const scope = epoch;
    const key = sceneKey.value;
    offlineRecoveryError.value = '';
    offlineRecovering.value = true;
    try {
      if (!/^[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12}$/.test(id))
        throw new Error('原请求键格式不正确。');
      const result = await getSocialPlatformRuleOfflineRun(id);
      if (
        request !== offlineRecoveryRequest ||
        scope !== epoch ||
        key !== sceneKey.value ||
        offlineRequestId.value !== id
      )
        return;
      if (result.requestId !== id || result.sceneKey !== key)
        throw new Error('回查结果与当前场景或原请求键不一致。');
      offlineUncertain.value = false;
      offlineResolved.value = true;
      recoveredOfflineRun.value = result;
      offlineRecord.value =
        scene.value?.version === result.result.sceneVersion &&
        selectedRule.value?.ruleBundleId === result.result.ruleBundleId &&
        selectedRule.value?.version === result.result.ruleVersion &&
        selectedRule.value?.ruleHash === result.result.ruleHash
          ? result
          : null;
      if (selectedRule.value?.ruleBundleId === result.result.ruleBundleId)
        void loadOfflineRuns(selectedRule.value, 1);
    } catch (error) {
      if (request === offlineRecoveryRequest && scope === epoch) {
        offlineRecoveryError.value = errorText(error);
        offlineUncertain.value = true;
        offlineResolved.value = false;
      }
    } finally {
      if (request === offlineRecoveryRequest && scope === epoch)
        offlineRecovering.value = false;
    }
  }

  /** 已查到记录后方可释放当前请求；历史仍可按版本查询。 */
  async function clearOfflineRequest() {
    if (
      offlineRecording.value ||
      offlineRecovering.value ||
      !offlineResolved.value
    )
      return;
    const id = offlineRequestId.value;
    if (!id) return;
    await router.replace({
      query: { ...route.query, offlineRunRequestId: undefined },
    });
    if (!offlineRequestId.value) {
      offlineRecord.value = null;
      recoveredOfflineRun.value = null;
      offlineResolved.value = false;
      offlineRecoveryError.value = '';
      offlineError.value = '';
    }
  }

  function toggleExportEvidence(id: string, checked: boolean) {
    const row = evidence.value.find((item) => item.id === id);
    const rule = selectedRule.value;
    if (
      !rule ||
      !row ||
      (row.ruleBundleId !== null &&
        (row.ruleBundleId !== rule.ruleBundleId ||
          row.ruleHash !== rule.ruleHash))
    )
      return;
    if (
      checked &&
      exportEvidenceIds.value.length >= 16 &&
      !exportEvidenceIds.value.includes(id)
    )
      return;
    exportEvidenceIds.value = checked
      ? [...exportEvidenceIds.value.filter((item) => item !== id), id]
      : exportEvidenceIds.value.filter((item) => item !== id);
  }

  /** 仅导出当前明确版本及所选公开引用，返回文件不是上线证明。 */
  async function exportSelectedRule() {
    const currentScene = scene.value;
    const rule = selectedRule.value;
    if (!canRead.value || !currentScene || !rule || exporting.value) return;
    const scope = epoch;
    const key = sceneKey.value;
    const evidenceIds = [...exportEvidenceIds.value];
    const selectionIsCurrent = () =>
      scope === epoch &&
      key === sceneKey.value &&
      scene.value?.version === currentScene.version &&
      selectedRule.value?.ruleBundleId === rule.ruleBundleId &&
      selectedRule.value?.version === rule.version &&
      exportEvidenceIds.value.length === evidenceIds.length &&
      exportEvidenceIds.value.every((id, index) => id === evidenceIds[index]);
    exporting.value = true;
    exportError.value = '';
    try {
      const platform = await getSocialPlatform(currentScene.platformKey);
      if (!selectionIsCurrent()) return;
      const result = await exportPlatformConfigPackage({
        platformKey: currentScene.platformKey,
        expectedPlatformVersion: platform.version,
        rules: [
          {
            ruleBundleId: rule.ruleBundleId,
            expectedSceneVersion: currentScene.version,
            expectedRuleVersion: rule.version,
            ruleHash: rule.ruleHash,
            evidenceIds,
          },
        ],
      });
      if (!selectionIsCurrent()) return;
      if (
        result.platformKey !== currentScene.platformKey ||
        !result.packageJson
      )
        throw new Error('配置包回执与所选平台不一致。');
      const url = URL.createObjectURL(
        new Blob([result.packageJson], { type: 'application/json' }),
      );
      const link = document.createElement('a');
      link.href = url;
      link.download = `${key.replaceAll(/[^a-zA-Z0-9_.-]/g, '_')}-${result.packageHash.slice(0, 12)}.json`;
      link.click();
      window.setTimeout(() => URL.revokeObjectURL(url), 1000);
    } catch (error) {
      if (scope === epoch && key === sceneKey.value)
        exportError.value = errorText(error);
    } finally {
      if (scope === epoch) exporting.value = false;
    }
  }

  function refresh() {
    if (!canRead.value) return;
    void loadScene();
    void loadRules(1);
    void loadEvidence(1);
  }

  /** 新版从所选规则复制规格，但不复制其 ID、状态或 CAS。 */
  function beginDraft(mode: 'create' | 'update') {
    if (!canEdit.value || !scene.value) return;
    if (mode === 'update' && selectedRule.value?.status !== 'draft') return;
    const seed: PlatformRuleSpec = selectedRule.value
      ? structuredClone(toRaw(selectedRule.value.spec))
      : {
          schemaVersion: 1,
          adapterKey: '',
          minAdapterVersion: 1,
          maxAdapterVersion: 1,
          connectionStrategyKey: '',
          requiredScopes: [],
          fieldsSchema: {
            type: 'object',
            properties: {},
            additionalProperties: false,
          },
          fields: [],
          mediaRules: [],
          stylePolicyKey: '',
          stylePolicyVersion: 1,
        };
    editorBaseline.value = {
      sceneVersion: scene.value.version,
      ruleBundleId:
        mode === 'update' ? (selectedRule.value?.ruleBundleId ?? null) : null,
      ruleVersion:
        mode === 'update' ? (selectedRule.value?.version ?? null) : null,
    };
    editorReference.value = selectedRule.value
      ? structuredClone(toRaw(selectedRule.value))
      : null;
    editorMode.value = mode;
    editorText.value = JSON.stringify(seed, null, 2);
    editorReason.value = '';
    editorError.value = '';
    validatedHash.value = '';
    savedRule.value = null;
    saveUncertain.value = false;
    draftRevision++;
    validating.value = false;
    editorAdapter.value = null;
    editorAdapterError.value = '';
    editorCatalog.value = [];
    editorCatalogCursor.value = null;
    editorApplications.value = [];
    editorApplicationsLoaded.value = false;
    editorApplicationsError.value = '';
    editorOpen.value = true;
    void loadEditorCatalog();
    void loadEditorApplications();
    if (seed.adapterKey) void loadEditorAdapter(seed.adapterKey);
  }

  /** 规则编辑只允许选择当前平台的启用应用；停用历史引用仍保留显示但不能保存。 */
  async function loadEditorApplications() {
    if (!editorOpen.value || !scene.value || editorApplicationsLoading.value) return;
    const current = ++editorApplicationsRequest;
    const scope = epoch;
    const platformKey = scene.value.platformKey;
    editorApplicationsLoading.value = true;
    editorApplicationsLoaded.value = false;
    editorApplicationsError.value = '';
    try {
      const result = await listPlatformApplications({
        page: 1,
        pageSize: 100,
        platformKey,
      });
      if (
        current !== editorApplicationsRequest ||
        scope !== epoch ||
        !editorOpen.value ||
        scene.value?.platformKey !== platformKey
      )
        return;
      editorApplications.value = result.records;
      editorApplicationsLoaded.value = true;
    } catch (error) {
      if (current === editorApplicationsRequest && scope === epoch)
        editorApplicationsError.value = errorText(error);
    } finally {
      if (current === editorApplicationsRequest && scope === epoch)
        editorApplicationsLoading.value = false;
    }
  }

  /** 有界读取已部署连接器键；目录只说明本 API 实例代码声明。 */
  async function loadEditorCatalog() {
    if (!editorOpen.value || editorCatalogLoading.value) return;
    const cursor = editorCatalogCursor.value ?? undefined;
    const current = ++editorCatalogRequest;
    const scope = epoch;
    editorCatalogLoading.value = true;
    editorCatalogError.value = '';
    try {
      const result = await listPublishAdapterDeclarations(cursor, PAGE_SIZE);
      if (
        current !== editorCatalogRequest ||
        scope !== epoch ||
        !editorOpen.value
      )
        return;
      editorCatalog.value = [
        ...editorCatalog.value,
        ...result.records.filter(
          (item) =>
            !editorCatalog.value.some(
              (existing) => existing.adapterKey === item.adapterKey,
            ),
        ),
      ];
      editorCatalogCursor.value = result.nextCursor;
    } catch (error) {
      if (current === editorCatalogRequest && scope === epoch)
        editorCatalogError.value = errorText(error);
    } finally {
      if (current === editorCatalogRequest && scope === epoch)
        editorCatalogLoading.value = false;
    }
  }

  async function loadEditorAdapter(adapterKey: string) {
    if (!scene.value || !editorOpen.value) return;
    const current = ++editorAdapterRequest;
    const scope = epoch;
    const platformKey = scene.value.platformKey;
    editorAdapter.value = null;
    editorAdapterError.value = '';
    editorAdapterLoading.value = true;
    try {
      const result = await getPublishAdapterPlatformDeclaration(
        adapterKey,
        platformKey,
      );
      if (
        current !== editorAdapterRequest ||
        scope !== epoch ||
        !editorOpen.value ||
        editorSpec.value?.adapterKey !== adapterKey
      )
        return;
      editorAdapter.value = result;
    } catch (error) {
      if (current === editorAdapterRequest && scope === epoch)
        editorAdapterError.value = errorText(error);
    } finally {
      if (current === editorAdapterRequest && scope === epoch)
        editorAdapterLoading.value = false;
    }
  }

  /** 结构化控件与高级 JSON 共用原文，不能绕过摘要失效与服务端校验。 */
  function changeSpec(change: (spec: PlatformRuleSpec) => void) {
    const current = editorSpec.value;
    if (!current || saving.value || saveUncertain.value) return;
    const next = structuredClone(current);
    change(next);
    updateEditorText(JSON.stringify(next, null, 2));
  }

  function selectEditorAdapter(adapterKey: string) {
    const descriptor = editorCatalog.value.find(
      (item) => item.adapterKey === adapterKey,
    );
    if (!descriptor) return;
    editorAdapter.value = null;
    changeSpec((spec) => {
      spec.adapterKey = descriptor.adapterKey;
      spec.minAdapterVersion = descriptor.version;
      spec.maxAdapterVersion = descriptor.version;
      spec.connectionStrategyKey = '';
      spec.stylePolicyKey = '';
      spec.stylePolicyVersion = 1;
    });
    void loadEditorAdapter(adapterKey);
  }

  function updateRuleIdentity(
    update: Partial<
      Pick<
        PlatformRuleSpec,
        | 'connectionStrategyKey'
        | 'requiredScopes'
        | 'stylePolicyKey'
        | 'stylePolicyVersion'
      >
    >,
  ) {
    changeSpec((spec) => Object.assign(spec, update));
  }

  /** 修改受控平台应用引用；只保存稳定键，不接受凭据、地址或脚本。 */
  function updateProtocolApplicationKey(value: string) {
    changeSpec((spec) => {
      if (!spec.protocolBinding) return;
      const applicationKey = value.trim();
      if (applicationKey) spec.protocolBinding.applicationKey = applicationKey;
      else delete spec.protocolBinding.applicationKey;
    });
  }

  function addRuleField(key: string) {
    const type = editorCombination.value?.fields[key];
    if (!type || editorSpec.value?.fields.some((field) => field.key === key))
      return;
    changeSpec((spec) => {
      const properties = rootProperties(spec);
      if (!properties) return;
      properties[key] = { type };
      spec.fields.push({
        key,
        label: key,
        source: 'user',
        userConfirmationRequired: false,
      });
    });
  }

  function updateRuleField(
    key: string,
    update: Partial<Omit<RuleField, 'key'>>,
  ) {
    changeSpec((spec) => {
      const field = spec.fields.find((item) => item.key === key);
      if (field) Object.assign(field, update);
    });
  }

  function setRuleFieldRequired(key: string, required: boolean) {
    changeSpec((spec) => {
      const values = spec.fieldsSchema.required;
      const keys = Array.isArray(values)
        ? values.filter((item): item is string => typeof item === 'string')
        : [];
      spec.fieldsSchema.required = required
        ? [...new Set([...keys, key])]
        : keys.filter((item) => item !== key);
    });
  }

  function setRuleFieldMaxLength(key: string, value: null | number) {
    changeSpec((spec) => {
      const property = rootProperties(spec)?.[key];
      if (!property || typeof property !== 'object' || Array.isArray(property))
        return;
      if (value === null) delete property.maxLength;
      else property.maxLength = value;
    });
  }

  function setRuleFieldEnum(key: string, text: string) {
    changeSpec((spec) => {
      const property = rootProperties(spec)?.[key];
      if (!property || typeof property !== 'object' || Array.isArray(property))
        return;
      const values = [
        ...new Set(text.split('\n').map((item) => item.trim())),
      ].filter(Boolean);
      if (values.length === 0) delete property.enum;
      else property.enum = values;
    });
  }

  /** 不自动清理 if/then/dependentRequired 等间接引用，结构校验会阻断悬空条件。 */
  function removeRuleField(key: string) {
    changeSpec((spec) => {
      const properties = rootProperties(spec);
      if (!properties || !(key in properties)) return;
      delete properties[key];
      spec.fields = spec.fields.filter((item) => item.key !== key);
      if (Array.isArray(spec.fieldsSchema.required))
        spec.fieldsSchema.required = spec.fieldsSchema.required.filter(
          (item) => item !== key,
        );
    });
  }

  function addMediaRule(role: string) {
    const mimes = editorCombination.value?.mediaRoles[role];
    if (
      !mimes ||
      editorSpec.value?.mediaRules.some((item) => item.role === role)
    )
      return;
    changeSpec((spec) => {
      spec.mediaRules.push({
        role,
        mimeTypes: [...mimes],
        minCount: 0,
        maxCount: 1,
        maxBytes: null,
        minWidthPx: null,
        maxWidthPx: null,
        minHeightPx: null,
        maxHeightPx: null,
      });
    });
  }

  function updateMediaRule(
    role: string,
    update: Partial<Omit<MediaRule, 'role'>>,
  ) {
    changeSpec((spec) => {
      const media = spec.mediaRules.find((item) => item.role === role);
      if (media) Object.assign(media, update);
    });
  }

  function updateMediaLimit(role: string, key: MediaLimitKey, value: unknown) {
    const next = value === null || value === undefined ? null : value;
    if (
      next !== null &&
      (typeof next !== 'number' || !Number.isSafeInteger(next))
    )
      return;
    if ((key === 'minCount' || key === 'maxCount') && next === null) return;
    updateMediaRule(role, { [key]: next });
  }

  function removeMediaRule(role: string) {
    changeSpec((spec) => {
      spec.mediaRules = spec.mediaRules.filter((item) => item.role !== role);
    });
  }

  function updateEditorText(text: string) {
    if (saving.value || saveUncertain.value) return;
    editorText.value = text;
    editorError.value = '';
    validatedHash.value = '';
    draftRevision++;
    validating.value = false;
    if (editorAdapter.value?.adapterKey !== editorSpec.value?.adapterKey) {
      editorAdapter.value = null;
      editorAdapterRequest++;
      editorAdapterLoading.value = false;
    }
  }

  /** 结构校验仅调用无副作用编译器，不宣称适配器在线或真实平台验收。 */
  async function validateDraft() {
    if (!editorOpen.value || !canRead.value || saving.value) return;
    const current = ++draftRevision;
    const scope = epoch;
    editorError.value = '';
    validatedHash.value = '';
    validating.value = true;
    try {
      const result = await validateSocialPlatformRule(
        parseSpec(editorText.value),
      );
      if (current !== draftRevision || scope !== epoch) return;
      validatedHash.value = result.ruleHash;
    } catch (error) {
      if (current === draftRevision && scope === epoch)
        editorError.value = errorText(error);
    } finally {
      if (current === draftRevision && scope === epoch)
        validating.value = false;
    }
  }

  /** 保存失败可能已提交；必须回查场景和版本，不在页面重放同一写请求。 */
  async function saveDraft() {
    const baseline = editorBaseline.value;
    if (!canSave.value || !baseline || !scene.value) return;
    const scope = epoch;
    const key = sceneKey.value;
    const hash = validatedHash.value;
    saving.value = true;
    editorError.value = '';
    try {
      const spec = parseSpec(editorText.value);
      const result = await saveSocialPlatformRuleDraft(
        editorMode.value === 'update' &&
          baseline.ruleBundleId &&
          baseline.ruleVersion
          ? {
              sceneKey: key,
              ruleBundleId: baseline.ruleBundleId,
              expectedVersion: baseline.ruleVersion,
              expectedSceneVersion: null,
              spec,
              reason: editorReason.value.trim(),
            }
          : {
              sceneKey: key,
              ruleBundleId: null,
              expectedVersion: null,
              expectedSceneVersion: baseline.sceneVersion,
              spec,
              reason: editorReason.value.trim(),
            },
      );
      if (scope !== epoch || key !== sceneKey.value) return;
      if (result.sceneKey !== key || result.ruleHash !== hash)
        throw new Error('保存回执与已校验草稿不一致，请重新读取版本。');
      savedRule.value = result;
      editorOpen.value = false;
      void loadScene();
      void loadRules(1);
    } catch (error) {
      if (scope === epoch && key === sceneKey.value) {
        editorError.value = errorText(error);
        saveUncertain.value = true;
      }
    } finally {
      if (scope === epoch) saving.value = false;
    }
  }

  function closeEditor() {
    if (saving.value) return;
    draftRevision++;
    editorAdapterRequest++;
    editorCatalogRequest++;
    editorApplicationsRequest++;
    validating.value = false;
    editorAdapterLoading.value = false;
    editorCatalogLoading.value = false;
    editorOpen.value = false;
    if (saveUncertain.value) refresh();
  }

  /** 资料只基于当前已查看场景和可选的明确规则版本登记。 */
  function beginEvidence() {
    if (!canEvidence.value || !scene.value || evidenceUncertain.value) return;
    evidenceBaseline.value = {
      scene: structuredClone(toRaw(scene.value)),
      rule: selectedRule.value
        ? structuredClone(toRaw(selectedRule.value))
        : null,
    };
    evidenceSourceType.value = 'officialDocument';
    evidenceReference.value = '';
    evidenceObservedAt.value = dayjs().format('YYYY-MM-DDTHH:mm');
    evidenceReviewDueAt.value = dayjs().add(90, 'day').format('YYYY-MM-DDTHH:mm');
    evidenceSummary.value = '';
    evidenceConflicts.value = '';
    evidenceReason.value = '';
    evidenceBindRule.value = false;
    evidenceSaveError.value = '';
    evidenceSaved.value = false;
    evidenceFormOpen.value = true;
  }

  /** 追加证据非幂等；任何不确定结果都阻止当前页面重复追加。 */
  async function appendEvidence() {
    const baseline = evidenceBaseline.value;
    if (!canAppendEvidence.value || !baseline) return;
    const observed = new Date(evidenceObservedAt.value);
    if (
      !Number.isFinite(observed.getTime()) ||
      observed.getTime() > Date.now()
    ) {
      evidenceSaveError.value = '查阅时间必须是已经发生的有效时间。';
      return;
    }
    if (evidenceBindRule.value && !baseline.rule) {
      evidenceSaveError.value = '请先选择要绑定的规则版本。';
      return;
    }
    const scope = epoch;
    const key = sceneKey.value;
    evidenceSaving.value = true;
    evidenceSaveError.value = '';
    try {
      const common = {
        sceneKey: key,
        expectedSceneVersion: baseline.scene.version,
        sourceType: evidenceSourceType.value,
        sourceReference: evidenceReference.value.trim(),
        observedAt: observed.toISOString(),
        reviewDueAt: evidenceReviewDueAt.value
          ? new Date(evidenceReviewDueAt.value).toISOString()
          : null,
        summary: evidenceSummary.value.trim(),
        conflicts: evidenceConflicts.value.trim() || null,
        reason: evidenceReason.value.trim(),
      };
      const payload: PlatformEvidenceSavePayload =
        evidenceBindRule.value && baseline.rule
          ? {
              ...common,
              ruleBundleId: baseline.rule.ruleBundleId,
              expectedRuleVersion: baseline.rule.version,
              expectedRuleHash: baseline.rule.ruleHash,
            }
          : {
              ...common,
              ruleBundleId: null,
              expectedRuleVersion: null,
              expectedRuleHash: null,
            };
      const result = await appendSocialPlatformEvidence(payload);
      if (scope !== epoch || key !== sceneKey.value) return;
      if (
        result.sceneKey !== key ||
        result.sourceReference !== evidenceReference.value.trim()
      )
        throw new Error('资料回执与本次登记不一致，请重新读取。');
      evidenceFormOpen.value = false;
      evidenceSaved.value = true;
      void loadEvidence(1);
    } catch (error) {
      if (scope === epoch && key === sceneKey.value) {
        evidenceSaveError.value = errorText(error);
        evidenceUncertain.value = true;
      }
    } finally {
      if (scope === epoch) evidenceSaving.value = false;
    }
  }

  function closeEvidence() {
    if (evidenceSaving.value) return;
    evidenceFormOpen.value = false;
    if (evidenceUncertain.value) void loadEvidence(1);
  }

  watch(sceneKey, () => {
    epoch++;
    sceneRequest++;
    ruleRequest++;
    evidenceRequest++;
    adapterRequest++;
    impactRequest++;
    editorAdapterRequest++;
    editorCatalogRequest++;
    editorApplicationsRequest++;
    draftRevision++;
    scene.value = null;
    sceneLoading.value = false;
    sceneError.value = '';
    disableOpen.value = false;
    disableSnapshot.value = null;
    disableReason.value = '';
    disableLoading.value = false;
    disableUncertain.value = false;
    disableError.value = '';
    disableSuccess.value = false;
    rules.value = [];
    ruleLoading.value = false;
    ruleError.value = '';
    rulePage.value = 1;
    ruleTotal.value = 0;
    selectedRule.value = null;
    offlineRequest++;
    offlineHistoryRequest++;
    offlineRecoveryRequest++;
    offlineLoading.value = false;
    offlineResult.value = null;
    offlineRecord.value = null;
    recoveredOfflineRun.value = null;
    offlineResolved.value = false;
    offlineRuns.value = [];
    offlineRunPage.value = 1;
    offlineRunTotal.value = 0;
    offlineHistoryLoading.value = false;
    offlineHistoryError.value = '';
    offlineRecording.value = false;
    offlineRecovering.value = false;
    offlineRecoveryError.value = '';
    offlineUncertain.value = false;
    offlineError.value = '';
    evidence.value = [];
    evidenceLoading.value = false;
    evidenceError.value = '';
    evidencePage.value = 1;
    evidenceTotal.value = 0;
    exportEvidenceIds.value = [];
    exporting.value = false;
    exportError.value = '';
    adapter.value = null;
    adapterLoading.value = false;
    adapterError.value = '';
    ruleImpact.value = null;
    impactLoading.value = false;
    impactError.value = '';
    editorOpen.value = false;
    editorAdapter.value = null;
    editorAdapterLoading.value = false;
    editorCatalogLoading.value = false;
    editorApplicationsLoading.value = false;
    editorApplicationsLoaded.value = false;
    editorApplications.value = [];
    editorApplicationsError.value = '';
    editorBaseline.value = null;
    editorReference.value = null;
    editorError.value = '';
    validatedHash.value = '';
    validating.value = false;
    saving.value = false;
    saveUncertain.value = false;
    savedRule.value = null;
    evidenceFormOpen.value = false;
    evidenceBaseline.value = null;
    evidenceSaving.value = false;
    evidenceSaveError.value = '';
    evidenceUncertain.value = false;
    evidenceSaved.value = false;
    if (!permissionReady.value) {
      void initialize();
    } else if (canRead.value) {
      refresh();
      if (offlineRequestId.value) void recoverOfflineRun();
    }
  });
  watch(monitorRuleBundleId, (value) => {
    if (!value || !rules.value.length) return;
    const match = rules.value.find((item) => item.ruleBundleId === value);
    if (match && selectedRule.value?.ruleBundleId !== value)
      selectRule(match.ruleBundleId);
  });
  onMounted(() => {
    if (epoch === 0) void initialize();
  });
  onBeforeUnmount(() => {
    epoch++;
    sceneRequest++;
    ruleRequest++;
    evidenceRequest++;
    adapterRequest++;
    impactRequest++;
    editorAdapterRequest++;
    editorCatalogRequest++;
    draftRevision++;
    offlineRequest++;
    offlineHistoryRequest++;
    offlineRecoveryRequest++;
  });

  return {
    sceneKey,
    monitorWorkspaceId,
    monitorAttemptId,
    monitorRuleBundleId,
    permissionReady,
    permissionError,
    canRead,
    canEdit,
    canResourceEdit,
    canReview,
    canVerify,
    canApprove,
    canTestOperate,
    canEvidence,
    scene,
    sceneLoading,
    sceneError,
    canEmergencyDisable,
    disableOpen,
    disableSnapshot,
    disableReason,
    disableLoading,
    disableUncertain,
    disableError,
    disableSuccess,
    canConfirmDisable,
    rules,
    rulePage,
    ruleTotal,
    ruleLoading,
    ruleError,
    selectedRule,
    positiveFieldsText,
    negativeFieldsText,
    mediaChecked,
    positiveMediaText,
    negativeMediaText,
    offlineLoading,
    offlineError,
    offlineResult,
    offlineRecord,
    recoveredOfflineRun,
    offlineResolved,
    offlineRuns,
    offlineRunPage,
    offlineRunTotal,
    offlineHistoryLoading,
    offlineHistoryError,
    offlineRecording,
    offlineRecovering,
    offlineRecoveryError,
    offlineUncertain,
    offlineRequestId,
    evidence,
    evidencePage,
    evidenceTotal,
    evidenceLoading,
    evidenceError,
    exportEvidenceIds,
    exporting,
    exportError,
    adapter,
    adapterLoading,
    adapterError,
    ruleImpact,
    impactLoading,
    impactError,
    loadImpact,
    editorOpen,
    editorMode,
    editorText,
    editorSpec,
    updateProtocolApplicationKey,
    editorReference,
    editorChanges,
    editorCatalog,
    editorCatalogCursor,
    editorCatalogLoading,
    editorCatalogError,
    editorApplications,
    editorApplicationsLoading,
    editorApplicationsLoaded,
    editorApplicationsError,
    configuredApplicationRequired,
    configuredApplicationMissing,
    configuredApplicationUnavailable,
    editorAdapter,
    editorAdapterLoading,
    editorAdapterError,
    editorCombination,
    editorReason,
    editorError,
    validatedHash,
    validating,
    saving,
    saveUncertain,
    savedRule,
    canSave,
    evidenceFormOpen,
    evidenceSourceType,
    evidenceReference,
    evidenceObservedAt,
    evidenceReviewDueAt,
    evidenceSummary,
    evidenceConflicts,
    evidenceReason,
    evidenceBindRule,
    evidenceSaving,
    evidenceSaveError,
    evidenceUncertain,
    evidenceSaved,
    evidenceBaseline,
    canAppendEvidence,
    refresh,
    beginEmergencyDisable,
    emergencyDisableScene,
    closeEmergencyDisable,
    loadRules,
    loadEvidence,
    selectRule,
    checkOffline,
    setOfflineMediaChecked,
    loadOfflineRuns,
    viewOfflineRun,
    recordOfflineRun,
    recoverOfflineRun,
    clearOfflineRequest,
    toggleExportEvidence,
    exportSelectedRule,
    beginDraft,
    loadEditorCatalog,
    selectEditorAdapter,
    updateRuleIdentity,
    addRuleField,
    updateRuleField,
    setRuleFieldRequired,
    setRuleFieldMaxLength,
    setRuleFieldEnum,
    removeRuleField,
    addMediaRule,
    updateMediaRule,
    updateMediaLimit,
    removeMediaRule,
    updateEditorText,
    validateDraft,
    saveDraft,
    closeEditor,
    beginEvidence,
    appendEvidence,
    closeEvidence,
  };
}
