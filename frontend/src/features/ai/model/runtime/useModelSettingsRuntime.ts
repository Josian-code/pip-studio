import { computed, onBeforeUnmount, reactive, ref } from "vue";
import { providerForProfile } from '../../config';
import { apiGet } from "@/shared/api/request";
import { buildPublicAssetUrl } from "@/shared/config";

import {
  fetchModelCatalog,
  getModelProfileDetail,
  IMAGE_PROTOCOL_OPTIONS as imageProtocolOptions,
  PROTOCOL_OPTIONS as protocolOptions,
  buildModelProfilePayload,
  createClientProfileId,
  createDefaultImageProfile,
  createDefaultLlmProfile,
  hydrateModelProfiles,
  listModelProfiles,
  normalizeImageProfile,
  normalizeLlmProfile,
  saveModelProfiles,
  testModelConnection,
} from "@/features/ai";
import type { ModelProfileListResult, ModelProfilePayload, ModelProfileSavePayload } from "@/features/ai";
import type { ModelCatalogItemPayload, ModelProviderPreset } from "@/features/ai";

const noopRefreshSession = async () => {};
const noopNotify = {
  error: () => {},
  info: () => {},
  success: () => {},
  warning: () => {},
};

type NotifyMethod = (content: string) => unknown;

type ModelSettingsNotify = {
  error: NotifyMethod;
  info?: NotifyMethod | undefined;
  success: NotifyMethod;
  warning: NotifyMethod;
};

type ModelSettingsRuntimeOptions = {
  notify?: ModelSettingsNotify | undefined;
  refreshShellSession?: (() => Promise<unknown> | unknown) | undefined;
  onProfilesSaved?: () => void;
  workspaceId?: string | number | null | undefined;
};

type ModelProfileType = "llm" | "image";
type ModelModalProfileField = "apiFormat" | "apiKey" | "apiSecret" | "baseUrl" | "model" | "name" | "provider" | "websiteUrl";
type LlmRole = "strategy" | "executor";

type ModelState = {
  activeImageProfileId: string;
  activeLlmProfileId: string;
  executorLlmProfileId: string;
  imageProfiles: ModelProfilePayload[];
  llmProfiles: ModelProfilePayload[];
  strategyLlmProfileId: string;
};

type ModelModalProfile = ModelProfilePayload & {
  apiFormat: string;
  apiKey: string;
  apiSecret: string;
  baseUrl: string;
  id: string;
  model: string;
  name: string;
  provider: string;
  websiteUrl: string;
};

type ModelModal = {
  mode: string;
  open: boolean;
  profile: ModelModalProfile;
  type: ModelProfileType;
};

type PendingModelDelete = {
  open: boolean;
  profileId: string;
  type: ModelProfileType | "";
};

type CancelModelTestOptions = {
  silent?: boolean | undefined;
};

function createModelState(): ModelState {
  return {
    llmProfiles: [],
    imageProfiles: [],
    activeLlmProfileId: "",
    strategyLlmProfileId: "",
    executorLlmProfileId: "",
    activeImageProfileId: "",
  };
}

function createModelModal(): ModelModal {
  return {
    open: false,
    type: "llm",
    mode: "new",
    profile: {
      id: "",
      name: "",
      provider: "openai",
      apiFormat: "openai",
      websiteUrl: "",
      baseUrl: "",
      model: "",
      apiKey: "",
      apiSecret: "",
    },
  };
}

function modelProfilePayload(profile: ModelProfilePayload): ModelProfilePayload {
  return {
    presetKey: profile.presetKey,
    apiKey: profile.apiKey,
    apiSecret: profile.apiSecret,
    apiFormat: profile.apiFormat,
    baseUrl: profile.baseUrl,
    id: profile.id,
    model: profile.model,
    name: profile.name,
    provider: profile.provider,
    websiteUrl: profile.websiteUrl,
  };
}

function errorMessage(error: unknown): string {
  return error instanceof Error ? error.message : "";
}

function abortReasonSilent(signal: AbortSignal): boolean {
  const reason = signal.reason;
  return Boolean(reason && typeof reason === "object" && "silent" in reason && reason.silent);
}

function modelTestFailureMessage(
  result: { message?: string | undefined; providerResponse?: string | undefined } | null | undefined
): string {
  const providerResponse = String(result?.providerResponse || "").trim();
  if (providerResponse) {
    return providerResponse.startsWith("测试失败") ? providerResponse : `测试失败：${providerResponse}`;
  }
  return String(result?.message || "测试失败").trim();
}

function modelTestSuccessMessage(
  result: { latencyMs?: number | undefined; message?: string | undefined } | null | undefined
): string {
  if (typeof result?.latencyMs === "number") {
    return `测试成功，响应耗时 ${result.latencyMs}ms。`;
  }
  return String(result?.message || "测试成功").trim();
}

function modelTestErrorMessage(message: string): string {
  const text = message.trim();
  if (!text) {
    return "测试失败";
  }
  return text.startsWith("测试失败") ? text : `测试失败：${text}`;
}

function workspaceIdValue(value: string | number | null | undefined) {
  return typeof value === "string" || typeof value === "number" ? value : null;
}

function isHttpUrl(value: string): boolean {
  try {
    const url = new URL(value.trim());
    return url.protocol === "http:" || url.protocol === "https:";
  } catch {
    return false;
  }
}

function hasMaskedSecret(profile: ModelProfilePayload): boolean {
  return String(profile.apiKey || "").includes("***") || String(profile.apiSecret || "").includes("***");
}

export function useModelSettingsRuntime(options: ModelSettingsRuntimeOptions = {}) {
  const refreshShellSession = options.refreshShellSession || noopRefreshSession;
  const notify: ModelSettingsNotify = options.notify || noopNotify;
  const modelState = reactive<ModelState>(createModelState());
  const modelModal = reactive<ModelModal>(createModelModal());
  const pendingModelDelete = reactive<PendingModelDelete>({
    open: false,
    profileId: "",
    type: "",
  });
  const loading = ref(true);
  const saving = ref(false);
  const error = ref("");
  const testingModelKey = ref("");
  const fetchingModelCatalog = ref(false);
  const fetchedModelOptions = ref<Array<{ label: string; value: string }>>([]);
  const modelCatalogOpenToken = ref(0);
  let modelTestController: AbortController | null = null;

  const modelModalTitle = computed(() => {
    const target = modelModal.type === "llm" ? "文本模型" : "图片模型";
    return `${modelModal.mode === "new" ? "新增" : "编辑"}${target}`;
  });
  const modelModalProtocolOptions = computed(() =>
    modelModal.type === "llm" ? protocolOptions : imageProtocolOptions
  );
  const providerCatalog = ref<ModelProviderPreset[]>([]);
  const modelModalProviderPresets = computed(() => providerCatalog.value.filter(preset => preset.type === modelModal.type));
  const selectedProviderPresetKey = computed(() => modelModal.profile.presetKey || '');
  let modalRevision = 0;
  const selectedProviderPreset = computed(() =>
    modelModalProviderPresets.value.find((preset) => preset.key === selectedProviderPresetKey.value) || null
  );

  function applyModalProfile(profile: ModelProfilePayload) {
    const normalized = modelModal.type === "llm" ? normalizeLlmProfile(profile) : normalizeImageProfile(profile);
    Object.assign(modelModal.profile, {
      presetKey: normalized.presetKey || providerForProfile(providerCatalog.value, modelModal.type, normalized)?.key || modelModalProviderPresets.value.find(p => p.custom)?.key || '',
      id: normalized.id,
      name: normalized.name,
      provider: normalized.provider,
      apiFormat: normalized.apiFormat || normalized.provider || "openai",
      websiteUrl: normalized.websiteUrl || "",
      baseUrl: normalized.baseUrl,
      model: normalized.model,
      apiKey: normalized.apiKey,
      apiSecret: normalized.apiSecret || "",
    });
  }

  async function loadEditableProfile(type: ModelProfileType, profile: ModelProfilePayload) {
    const normalized = type === "llm" ? normalizeLlmProfile(profile) : normalizeImageProfile(profile);
    if (!normalized.id) {
      return normalized;
    }
    const detail = await getModelProfileDetail(type, normalized.id, workspaceIdValue(options.workspaceId));
    return type === "llm" ? normalizeLlmProfile(detail) : normalizeImageProfile(detail);
  }

  function applyModelProfiles(models: ModelProfileListResult = {}) {
    Object.assign(modelState, hydrateModelProfiles(models));
  }

  async function readProviders() {
    const catalog = await apiGet<ModelProviderPreset[]>('/ai/providers');
    return catalog.map(preset => ({ ...preset, key: preset.bindingKey ?? preset.key, icon: preset.icon.startsWith("/") ? preset.icon : buildPublicAssetUrl(preset.icon) }));
  }

  async function loadModelProfiles() {
    loading.value = true;
    error.value = "";
    try {
      const [models, catalog] = await Promise.all([listModelProfiles(workspaceIdValue(options.workspaceId)), readProviders()]);
      providerCatalog.value = catalog;
      applyModelProfiles(models);
    } catch (loadError) {
      error.value = errorMessage(loadError) || "模型配置加载失败";
    } finally {
      loading.value = false;
    }
  }

  async function saveModelProfileSettings(payload: ModelProfileSavePayload) {
    await saveModelProfiles({
      workspaceId: workspaceIdValue(options.workspaceId),
      activeImageProfileId: payload.activeImageProfileId,
      activeLlmProfileId: payload.activeLlmProfileId,
      executorLlmProfileId: payload.executorLlmProfileId,
      imageProfiles: (payload.imageProfiles || []).map(modelProfilePayload),
      llmProfiles: (payload.llmProfiles || []).map(modelProfilePayload),
      strategyLlmProfileId: payload.strategyLlmProfileId,
    });
    // 模型列表整体保存。已有助手只需重新读取可用模型名称和费用来源。
    options.onProfilesSaved?.();
    const models = await listModelProfiles(workspaceIdValue(options.workspaceId));
    applyModelProfiles(models);
    return models;
  }

  async function persistModels(successText = "模型配置已保存") {
    saving.value = true;
    try {
      await saveModelProfileSettings(buildModelProfilePayload(modelState));
      await refreshShellSession();
      notify.success(successText);
      return true;
    } catch (persistError) {
      notify.error(errorMessage(persistError) || "保存模型配置失败");
      return false;
    } finally {
      saving.value = false;
    }
  }

  function createCustomModalProfile(type: ModelProfileType): ModelModalProfile {
    const baseProfile = type === "llm" ? createDefaultLlmProfile() : createDefaultImageProfile();
    return {
      ...baseProfile,
      name: "自定义配置",
      provider: "openai",
      apiFormat: "openai",
      websiteUrl: "",
      baseUrl: "",
      model: "",
      apiKey: "",
      apiSecret: "",
    };
  }

  async function openModelProfile(type: ModelProfileType, profile: ModelProfilePayload | null = null) {
    const revision = ++modalRevision;
    try {
      const catalog = await readProviders();
      if (revision !== modalRevision) return;
      providerCatalog.value = catalog;
    } catch (loadError) {
      notify.error(errorMessage(loadError) || '模型厂商加载失败');
      return;
    }
    if (!providerCatalog.value.some(row => row.type === type)) { notify.warning('暂无可用模型厂商'); return; }
    const isLlm = type === "llm";
    const normalized = profile
      ? isLlm
        ? normalizeLlmProfile(profile)
        : normalizeImageProfile(profile)
      : createCustomModalProfile(type);
    Object.assign(modelModal, {
      open: true,
      type,
      mode: profile ? "edit" : "new",
    });
    applyModalProfile(normalized);
    fetchedModelOptions.value = [];
    if (!profile) {
      const first = modelModalProviderPresets.value.find(row => row.custom) ?? modelModalProviderPresets.value[0];
      if (first) selectProviderPreset(first);
      return;
    }
    try {
      const detail = await loadEditableProfile(type, normalized);
      if (revision !== modalRevision || !modelModal.open || modelModal.type !== type || modelModal.profile.id !== normalized.id) {
        return;
      }
      applyModalProfile(detail);
    } catch (detailError) {
      notify.warning(errorMessage(detailError) || "完整模型配置加载失败，保存或测试时会沿用已保存密钥");
    }
  }

  function closeModelModal() {
    modalRevision++;
    modelModal.open = false;
  }

  function updateModelModalProfileField(field: ModelModalProfileField, value: unknown) {
    modalRevision++;
    modelModal.profile[field] = String(value ?? "");
    if (field === "apiFormat" && modelModal.type === "llm") {
      modelModal.profile.provider = String(value ?? "");
    }
    if (field === "baseUrl" || field === "apiKey") {
      fetchedModelOptions.value = [];
    }
  }

  function selectProviderPreset(preset: ModelProviderPreset) {
    modalRevision++;
    if (modelModal.profile.presetKey !== preset.key) {
      modelModal.profile.apiKey = '';
      modelModal.profile.apiSecret = '';
    }
    modelModal.profile.presetKey = preset.key;
    modelModal.profile.provider = preset.protocol;
    modelModal.profile.apiFormat = preset.apiFormat;
    modelModal.profile.websiteUrl = preset.websiteUrl;
    modelModal.profile.baseUrl = preset.baseUrl;
    modelModal.profile.model = preset.model;
    modelModal.profile.name = preset.label;
    fetchedModelOptions.value = [];
  }

  async function fetchModalModelCatalog() {
    const profile = modelModal.profile;
    const revision = modalRevision;
    if (!profile.baseUrl.trim() || !profile.apiKey.trim()) {
      notify.warning("请先填写请求地址和 API Key");
      return;
    }
    if (!isHttpUrl(profile.baseUrl)) {
      notify.warning("请求地址必须是以 http:// 或 https:// 开头的完整 URL");
      return;
    }
    fetchingModelCatalog.value = true;
    try {
      const models = await fetchModelCatalog({
        workspaceId: workspaceIdValue(options.workspaceId),
        apiFormat: profile.apiFormat || profile.provider,
        apiKey: profile.apiKey,
        baseUrl: profile.baseUrl,
        modelsUrl: selectedProviderPreset.value?.baseUrl === profile.baseUrl ? selectedProviderPreset.value.modelsUrl || "" : "",
      });
      if (revision !== modalRevision || !modelModal.open) return;
      fetchedModelOptions.value = (models || [])
        .map((item: ModelCatalogItemPayload) => String(item.id || "").trim())
        .filter(Boolean)
        .map((id) => ({ label: id, value: id }));
      if (!fetchedModelOptions.value.length) {
        notify.warning("没有获取到可用模型");
        return;
      }
      modelCatalogOpenToken.value += 1;
      notify.success(`已获取 ${fetchedModelOptions.value.length} 个模型`);
    } catch (fetchError) {
      notify.error(errorMessage(fetchError) || "获取模型列表失败");
    } finally {
      fetchingModelCatalog.value = false;
    }
  }

  async function saveModelProfile() {
    const profile = { ...modelModal.profile };
    if (!profile.name.trim()) {
      notify.warning("请先给这个模型配置起个名字");
      return;
    }
    if (!profile.baseUrl.trim() || !profile.model.trim()) {
      notify.warning("Base URL 和模型名称都要填写");
      return;
    }
    const isLlm = modelModal.type === "llm";
    const listKey = isLlm ? "llmProfiles" : "imageProfiles";
    const activeKey = isLlm ? "activeLlmProfileId" : "activeImageProfileId";
    const normalized = isLlm ? normalizeLlmProfile(profile) : normalizeImageProfile(profile);
    const normalizedId = normalized.id;
    const index = modelState[listKey].findIndex((item) => item.id === normalized.id);
    if (index >= 0) {
      modelState[listKey].splice(index, 1, normalized);
    } else {
      modelState[listKey].push(normalized);
    }
    if (!modelState[activeKey]) {
      modelState[activeKey] = normalizedId;
    }
    if (isLlm) {
      if (!modelState.strategyLlmProfileId) {
        modelState.strategyLlmProfileId = normalizedId;
      }
      if (!modelState.executorLlmProfileId) {
        modelState.executorLlmProfileId = normalizedId;
        modelState.activeLlmProfileId = normalizedId;
      }
    }
    const saved = await persistModels("模型配置已保存");
    if (saved) closeModelModal();
  }

  async function setActiveModelProfile(type: ModelProfileType, profileId: string) {
    if (type === "llm") {
      modelState.activeLlmProfileId = profileId;
    } else {
      modelState.activeImageProfileId = profileId;
    }
    await persistModels(type === "llm" ? "已切换当前文本模型" : "已切换当前图片模型");
  }

  async function setLlmRoleProfile(role: LlmRole, profileId: string) {
    if (role === "strategy") {
      modelState.strategyLlmProfileId = profileId;
    } else {
      modelState.executorLlmProfileId = profileId;
      modelState.activeLlmProfileId = profileId;
    }
    await persistModels(role === "strategy" ? "已切换策略模型" : "已切换执笔模型");
  }

  async function reorderModelProfiles(type: ModelProfileType, profileIds: string[]) {
    const listKey = type === "llm" ? "llmProfiles" : "imageProfiles";
    const currentProfiles = [...modelState[listKey]];
    const profileById = new Map(currentProfiles.map((item) => [String(item.id || ""), item]));
    const nextProfiles = profileIds
      .map((profileId) => profileById.get(profileId))
      .filter((item): item is ModelProfilePayload => Boolean(item));
    if (nextProfiles.length !== currentProfiles.length) return;

    modelState[listKey] = nextProfiles;
    const saved = await persistModels("模型排序已保存");
    if (!saved) {
      modelState[listKey] = currentProfiles;
    }
  }

  function deleteModelProfile(type: ModelProfileType, profileId: string) {
    const listKey = type === "llm" ? "llmProfiles" : "imageProfiles";
    if (modelState[listKey].length <= 1) {
      notify.warning("至少保留一个模型配置");
      return;
    }
    Object.assign(pendingModelDelete, {
      open: true,
      profileId,
      type,
    });
  }

  function duplicateName(name: string): string {
    const source = name.trim() || "未命名配置";
    return source.endsWith("副本") ? `${source} 2` : `${source} 副本`;
  }

  async function duplicateModelProfile(type: ModelProfileType, profile: ModelProfilePayload) {
    const isLlm = type === "llm";
    const listKey = isLlm ? "llmProfiles" : "imageProfiles";
    let normalized = isLlm ? normalizeLlmProfile(profile) : normalizeImageProfile(profile);
    try {
      normalized = await loadEditableProfile(type, normalized);
    } catch (detailError) {
      if (hasMaskedSecret(normalized)) {
        notify.error(errorMessage(detailError) || "完整模型配置加载失败，暂时不能复制这个配置");
        return;
      }
    }
    const duplicated: ModelProfilePayload = {
      ...normalized,
      id: createClientProfileId(isLlm ? "llm" : "image"),
      name: duplicateName(normalized.name),
    };
    modelState[listKey].push(duplicated);
    const saved = await persistModels("模型配置已复制");
    if (!saved) {
      modelState[listKey] = modelState[listKey].filter((item) => item.id !== duplicated.id);
    }
  }

  function cancelModelProfileDelete() {
    Object.assign(pendingModelDelete, {
      open: false,
      profileId: "",
      type: "",
    });
  }

  async function confirmModelProfileDelete() {
    const type = pendingModelDelete.type;
    const profileId = pendingModelDelete.profileId;
    if (!type || !profileId) {
      cancelModelProfileDelete();
      return;
    }
    const listKey = type === "llm" ? "llmProfiles" : "imageProfiles";
    const activeKey = type === "llm" ? "activeLlmProfileId" : "activeImageProfileId";
    modelState[listKey] = modelState[listKey].filter((item) => item.id !== profileId);
    if (modelState[activeKey] === profileId) {
      modelState[activeKey] = modelState[listKey][0]?.id || "";
    }
    if (type === "llm") {
      if (modelState.strategyLlmProfileId === profileId) {
        modelState.strategyLlmProfileId = modelState[listKey][0]?.id || "";
      }
      if (modelState.executorLlmProfileId === profileId) {
        modelState.executorLlmProfileId = modelState[listKey][0]?.id || "";
        modelState.activeLlmProfileId = modelState.executorLlmProfileId || modelState.activeLlmProfileId;
      }
    }
    const saved = await persistModels("模型配置已删除");
    if (saved) cancelModelProfileDelete();
  }

  async function testTextModelProfile(profile: ModelProfilePayload, source = "card") {
    const image = source === "modal" && modelModal.type === "image";
    const normalized = image ? normalizeImageProfile(profile || {}) : normalizeLlmProfile(profile || {});
    if (!normalized.baseUrl.trim() || !normalized.model.trim() || !normalized.apiKey.trim()) {
      notify.warning("测试前需要填写 Base URL、模型名称和 API Key");
      return;
    }
    const key = source === "modal" ? "modal-llm" : normalized.id;
    if (testingModelKey.value === key) {
      cancelModelTest();
      return;
    }
    cancelModelTest({ silent: true });
    const controller = new AbortController();
    modelTestController = controller;
    testingModelKey.value = key;
    try {
      if (image) {
        const models = await fetchModelCatalog({
          workspaceId: workspaceIdValue(options.workspaceId),
          apiFormat: normalized.apiFormat || "openai",
          baseUrl: normalized.baseUrl,
          apiKey: normalized.apiKey,
          modelsUrl: selectedProviderPreset.value?.baseUrl === normalized.baseUrl ? selectedProviderPreset.value.modelsUrl || "" : "",
        }, { signal: controller.signal });
        if (models.some((item) => item.id === normalized.model.trim())) {
          notify.success("目录可访问，已找到该图片模型，未生成图片");
        } else {
          notify.warning("已连接，但厂商目录中未找到该图片模型");
        }
        return;
      }
      const result = await testModelConnection(
        {
          workspaceId: workspaceIdValue(options.workspaceId),
          type: "llm",
          profileId: normalized.id,
          profile: {
            apiFormat: normalized.apiFormat,
            apiKey: normalized.apiKey,
            baseUrl: normalized.baseUrl,
            id: normalized.id,
            model: normalized.model,
            name: normalized.name,
            provider: normalized.provider,
            websiteUrl: normalized.websiteUrl,
          },
        },
        {
          signal: controller.signal,
        }
      );
      if (!result.ok) {
        notify.error(modelTestFailureMessage(result));
      } else if (result.status === "degraded") {
        notify.warning(modelTestSuccessMessage(result));
      } else {
        notify.success(modelTestSuccessMessage(result));
      }
    } catch (testError) {
      if (controller.signal.aborted || (testError instanceof Error && testError.name === "AbortError")) {
        if (!abortReasonSilent(controller.signal)) {
          notify.info?.("已取消模型连通测试");
        }
        return;
      }
      const message = errorMessage(testError);
      notify.error(modelTestErrorMessage(message));
    } finally {
      if (modelTestController === controller) {
        testingModelKey.value = "";
        modelTestController = null;
      }
    }
  }

  function cancelModelTest(options: CancelModelTestOptions = {}) {
    if (!modelTestController) return;
    modelTestController.abort({ silent: Boolean(options.silent) });
  }


  onBeforeUnmount(() => {
    cancelModelTest({ silent: true });
  });

  return {
    cancelModelProfileDelete,
    cancelModelTest,
    closeModelModal,
    confirmModelProfileDelete,
    deleteModelProfile,
    duplicateModelProfile,
    error,
    fetchedModelOptions,
    fetchingModelCatalog,
    fetchModalModelCatalog,
    imageProtocolOptions,
    loadModelProfiles,
    loading,
    modelModal,
    modelModalProviderPresets,
    providerCatalog,
    modelModalProtocolOptions,
    modelModalTitle,
    modelCatalogOpenToken,
    modelState,
    openModelProfile,
    pendingModelDelete,
    protocolOptions,
    saveModelProfile,
    saving,
    selectProviderPreset,
    selectedProviderPresetKey,
    reorderModelProfiles,
    setActiveModelProfile,
    setLlmRoleProfile,
    testingModelKey,
    testTextModelProfile,
    updateModelModalProfileField,
  };
}
