import type { PlatformConfigExportPayload } from '../api/platform-config-package.api';
import type {
  PlatformEvidence,
  PlatformRule,
  SocialPlatform,
  SocialPlatformScene,
} from '../api/social-platform.api';
import type { Ref } from 'vue';

import { computed, onBeforeUnmount, ref } from 'vue';

import { exportPlatformConfigPackage } from '../api/platform-config-package.api';
import {
  getSocialPlatform,
  listSocialPlatformEvidence,
  listSocialPlatformRules,
  listSocialPlatformScenes,
} from '../api/social-platform.api';

const PAGE_SIZE = 20;
const MAX_SCENES = 16;
const MAX_EVIDENCE = 16;

interface ExportSelection {
  scene: SocialPlatformScene;
  rule: PlatformRule;
  evidenceIds: string[];
}

function errorText(error: unknown) {
  return error instanceof Error ? error.message : '请求失败，请重新读取。';
}

/** 从当前平台的显式版本快照装配有限配置包，不读取账号或触发规则生效。 */
export function useSocialPlatformExportRuntime(platform: Ref<SocialPlatform>) {
  const open = ref(false);
  const platformSnapshot = ref<SocialPlatform | null>(null);
  const loadingPlatform = ref(false);
  const scenes = ref<SocialPlatformScene[]>([]);
  const scenePage = ref(1);
  const sceneTotal = ref(0);
  const sceneLoading = ref(false);
  const selectedScene = ref<SocialPlatformScene | null>(null);
  const rules = ref<PlatformRule[]>([]);
  const rulePage = ref(1);
  const ruleTotal = ref(0);
  const ruleLoading = ref(false);
  const selectedRule = ref<PlatformRule | null>(null);
  const evidence = ref<PlatformEvidence[]>([]);
  const evidencePage = ref(1);
  const evidenceTotal = ref(0);
  const evidenceLoading = ref(false);
  const evidenceIds = ref<string[]>([]);
  const selections = ref<ExportSelection[]>([]);
  const error = ref('');
  const exporting = ref(false);
  const canExport = computed(
    () =>
      open.value &&
      !!platformSnapshot.value &&
      !exporting.value &&
      selections.value.length > 0 &&
      selections.value.length <= MAX_SCENES,
  );
  let epoch = 0;
  let sceneRequest = 0;
  let ruleRequest = 0;
  let evidenceRequest = 0;

  async function begin() {
    if (open.value) return;
    const current = ++epoch;
    open.value = true;
    loadingPlatform.value = true;
    platformSnapshot.value = null;
    error.value = '';
    selections.value = [];
    selectedScene.value = null;
    selectedRule.value = null;
    try {
      const snapshot = await getSocialPlatform(platform.value.platformKey);
      if (current !== epoch) return;
      if (snapshot.platformKey !== platform.value.platformKey)
        throw new Error('平台回执与当前选择不一致。');
      platformSnapshot.value = snapshot;
      void loadScenes(1);
    } catch (cause) {
      if (current === epoch) error.value = errorText(cause);
    } finally {
      if (current === epoch) loadingPlatform.value = false;
    }
  }

  async function loadScenes(nextPage: number) {
    if (exporting.value) return;
    const snapshot = platformSnapshot.value;
    if (!open.value || !snapshot) return;
    const current = ++sceneRequest;
    const scope = epoch;
    sceneLoading.value = true;
    error.value = '';
    try {
      const result = await listSocialPlatformScenes({
        platformKey: snapshot.platformKey,
        page: nextPage,
        pageSize: PAGE_SIZE,
      });
      if (scope !== epoch || current !== sceneRequest) return;
      scenes.value = result.records;
      scenePage.value = nextPage;
      sceneTotal.value = result.totalCount;
    } catch (cause) {
      if (scope === epoch && current === sceneRequest)
        error.value = errorText(cause);
    } finally {
      if (scope === epoch && current === sceneRequest)
        sceneLoading.value = false;
    }
  }

  function chooseScene(sceneKey: string) {
    if (exporting.value) return;
    const scene = scenes.value.find((item) => item.sceneKey === sceneKey);
    if (
      !scene ||
      !platformSnapshot.value ||
      scene.platformKey !== platformSnapshot.value.platformKey
    )
      return;
    ruleRequest++;
    evidenceRequest++;
    selectedScene.value = scene;
    rules.value = [];
    rulePage.value = 1;
    ruleTotal.value = 0;
    evidence.value = [];
    evidenceLoading.value = false;
    evidencePage.value = 1;
    evidenceTotal.value = 0;
    const existing = selections.value.find(
      (item) => item.scene.sceneKey === sceneKey,
    );
    selectedRule.value = existing?.rule ?? null;
    evidenceIds.value = [...(existing?.evidenceIds ?? [])];
    error.value = '';
    void loadRules(1);
    if (selectedRule.value) void loadEvidence(1);
  }

  async function loadRules(nextPage: number) {
    if (exporting.value) return;
    const scene = selectedScene.value;
    if (!scene || !open.value) return;
    const current = ++ruleRequest;
    const scope = epoch;
    ruleLoading.value = true;
    error.value = '';
    try {
      const result = await listSocialPlatformRules({
        sceneKey: scene.sceneKey,
        page: nextPage,
        pageSize: PAGE_SIZE,
      });
      if (
        scope !== epoch ||
        current !== ruleRequest ||
        selectedScene.value?.sceneKey !== scene.sceneKey
      )
        return;
      rules.value = result.records;
      rulePage.value = nextPage;
      ruleTotal.value = result.totalCount;
    } catch (cause) {
      if (scope === epoch && current === ruleRequest)
        error.value = errorText(cause);
    } finally {
      if (scope === epoch && current === ruleRequest) ruleLoading.value = false;
    }
  }

  function chooseRule(ruleBundleId: string) {
    if (exporting.value) return;
    const rule = rules.value.find((item) => item.ruleBundleId === ruleBundleId);
    if (!rule || rule.sceneKey !== selectedScene.value?.sceneKey) return;
    evidenceRequest++;
    if (
      selectedRule.value?.ruleBundleId !== ruleBundleId ||
      selectedRule.value?.ruleHash !== rule.ruleHash ||
      selectedRule.value?.version !== rule.version
    )
      evidenceIds.value = [];
    selectedRule.value = rule;
    evidence.value = [];
    evidenceTotal.value = 0;
    evidencePage.value = 1;
    error.value = '';
    void loadEvidence(1);
  }

  async function loadEvidence(nextPage: number) {
    if (exporting.value) return;
    const scene = selectedScene.value;
    const rule = selectedRule.value;
    if (!scene || !rule || !open.value) return;
    const current = ++evidenceRequest;
    const scope = epoch;
    evidenceLoading.value = true;
    error.value = '';
    try {
      const result = await listSocialPlatformEvidence({
        sceneKey: scene.sceneKey,
        page: nextPage,
        pageSize: PAGE_SIZE,
      });
      if (
        scope !== epoch ||
        current !== evidenceRequest ||
        selectedScene.value?.sceneKey !== scene.sceneKey ||
        selectedRule.value?.ruleBundleId !== rule.ruleBundleId
      )
        return;
      evidence.value = result.records;
      evidencePage.value = nextPage;
      evidenceTotal.value = result.totalCount;
    } catch (cause) {
      if (scope === epoch && current === evidenceRequest)
        error.value = errorText(cause);
    } finally {
      if (scope === epoch && current === evidenceRequest)
        evidenceLoading.value = false;
    }
  }

  function toggleEvidence(id: string, checked: boolean) {
    if (exporting.value) return;
    const row = evidence.value.find((item) => item.id === id);
    const rule = selectedRule.value;
    if (
      !row ||
      !rule ||
      (row.ruleBundleId !== null &&
        (row.ruleBundleId !== rule.ruleBundleId ||
          row.ruleHash !== rule.ruleHash))
    )
      return;
    if (
      checked &&
      evidenceIds.value.length >= MAX_EVIDENCE &&
      !evidenceIds.value.includes(id)
    )
      return;
    evidenceIds.value = checked
      ? [...new Set([...evidenceIds.value, id])]
      : evidenceIds.value.filter((item) => item !== id);
  }

  function addSelection() {
    if (exporting.value) return;
    const scene = selectedScene.value;
    const rule = selectedRule.value;
    if (!scene || !rule || rule.sceneKey !== scene.sceneKey) return;
    const remaining = selections.value.filter(
      (item) => item.scene.sceneKey !== scene.sceneKey,
    );
    if (remaining.length >= MAX_SCENES) {
      error.value = `一包最多 ${MAX_SCENES} 个场景。`;
      return;
    }
    selections.value = [
      ...remaining,
      { scene, rule, evidenceIds: [...evidenceIds.value] },
    ];
    error.value = '';
  }

  function removeSelection(sceneKey: string) {
    if (exporting.value) return;
    selections.value = selections.value.filter(
      (item) => item.scene.sceneKey !== sceneKey,
    );
  }

  /** 服务端再次核对所有 CAS/hash；冲突不降级成“导出最新”。 */
  async function exportSelected() {
    const snapshot = platformSnapshot.value;
    if (!canExport.value || !snapshot) return;
    const scope = epoch;
    const payload: PlatformConfigExportPayload = {
      platformKey: snapshot.platformKey,
      expectedPlatformVersion: snapshot.version,
      rules: selections.value.map((item) => ({
        ruleBundleId: item.rule.ruleBundleId,
        expectedSceneVersion: item.scene.version,
        expectedRuleVersion: item.rule.version,
        ruleHash: item.rule.ruleHash,
        evidenceIds: [...item.evidenceIds],
      })),
    };
    exporting.value = true;
    error.value = '';
    try {
      const result = await exportPlatformConfigPackage(payload);
      if (scope !== epoch) return;
      if (result.platformKey !== snapshot.platformKey || !result.packageJson)
        throw new Error('导出回执与所选平台不一致。');
      const url = URL.createObjectURL(
        new Blob([result.packageJson], { type: 'application/json' }),
      );
      const link = document.createElement('a');
      link.href = url;
      link.download = `${snapshot.platformKey}-${result.packageHash.slice(0, 12)}.json`;
      link.click();
      window.setTimeout(() => URL.revokeObjectURL(url), 1000);
    } catch (cause) {
      if (scope === epoch) error.value = errorText(cause);
    } finally {
      if (scope === epoch) exporting.value = false;
    }
  }

  function close() {
    if (exporting.value) return;
    epoch++;
    sceneRequest++;
    ruleRequest++;
    evidenceRequest++;
    open.value = false;
    loadingPlatform.value = false;
    sceneLoading.value = false;
    ruleLoading.value = false;
    evidenceLoading.value = false;
  }

  onBeforeUnmount(() => {
    epoch++;
    sceneRequest++;
    ruleRequest++;
    evidenceRequest++;
  });

  return {
    open,
    platformSnapshot,
    loadingPlatform,
    scenes,
    scenePage,
    sceneTotal,
    sceneLoading,
    selectedScene,
    rules,
    rulePage,
    ruleTotal,
    ruleLoading,
    selectedRule,
    evidence,
    evidencePage,
    evidenceTotal,
    evidenceLoading,
    evidenceIds,
    selections,
    error,
    exporting,
    canExport,
    begin,
    close,
    loadScenes,
    chooseScene,
    loadRules,
    chooseRule,
    loadEvidence,
    toggleEvidence,
    addSelection,
    removeSelection,
    exportSelected,
  };
}
