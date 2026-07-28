import { onMounted, reactive } from "vue";
import { useRouter } from "vue-router";

import {
  correctAdminHotspotItemIndustries,
  getAdminHotspotAuditDetail,
  getAdminHotspotParserRuntime,
  getAdminInspirationNewsSettings,
  listAdminInspirationNewsConfigProfiles,
  getAdminPayload,
  listAdminInspirationNewsPlatformItems,
  listAdminInspirationNewsPlatforms,
  listAdminInspirationNewsPlatformRuns,
  listAdminHotspotAudits,
  listAdminHotspotChannels,
  previewAdminInspirationNewsConfigImpact,
  publishAdminInspirationNewsConfigProfile,
  recoverAdminHotspotChannel,
  replayAdminHotspotFailure,
  rollbackAdminHotspotParserPolicy,
  rollbackAdminInspirationNewsConfigProfile,
  requeueAdminTasks,
  saveAdminChannel,
  saveAdminInspirationNewsConfigDraft,
  saveQueueSettings as saveQueueSettingsApi,
  updateAdminHotspotParserPolicy,
} from "../../api/admin.api";
import type {
  AdminChannel,
  AdminHotspotAudit,
  AdminHotspotAuditQuery,
  AdminHotspotIndustryCorrectionResult,
  AdminHotspotChannel,
  AdminHotspotChannelQuery,
  AdminHotspotFailureReplayResult,
  AdminHotspotParserRuntime,
  AdminInspirationNewsConfigImpactPreviewPayload,
  AdminInspirationNewsConfigProfile,
  AdminInspirationNewsConfigProfilePayload,
  AdminInspirationNewsPlatform,
  AdminInspirationNewsPlatformItem,
  AdminInspirationNewsPlatformRun,
  AdminInspirationNewsPlatformQuery,
  AdminInspirationNewsSettings,
  AdminPayload,
} from "../../api/admin.api";

const INSPIRATION_NEWS_PLATFORM_DEFAULT_LIMIT = 20;
const INSPIRATION_NEWS_PLATFORM_DETAIL_SOURCE_LIMIT = 200;
const HOTSPOT_CHANNEL_DEFAULT_LIMIT = 20;
const HOTSPOT_AUDIT_DEFAULT_LIMIT = 20;

export type AdminQueueForm = {
  defaultTimeoutSeconds: number;
  dispatchEnabled: boolean;
  generalReservedPercent: number;
  graceTimeoutSeconds: number;
  hotspotReservedPercent: number;
  maxConcurrency: number;
  pollIntervalSeconds: number;
};

export type AdminHotspotChannelFilters = {
  collectMode: string;
  keyword: string;
  limit: number;
  offset: number;
  platformKey: string;
  region: string;
  status: string;
};

export type AdminHotspotChannelFilterField = keyof AdminHotspotChannelFilters;

export type AdminInspirationNewsPlatformFilters = {
  collectMode: string;
  collectionStatus: string;
  contentType: string;
  keyword: string;
  limit: number;
  offset: number;
  platformKey: string;
  region: string;
  status: string;
};

export type AdminInspirationNewsPlatformFilterField = keyof AdminInspirationNewsPlatformFilters;

export type AdminHotspotAuditFilters = {
  commandType: string;
  keyword: string;
  limit: number;
  offset: number;
  status: string;
};

export type AdminHotspotAuditFilterField = keyof AdminHotspotAuditFilters;

export type AdminHotspotIndustryCorrectionForm = {
  industryKeysText: string;
  itemId: string;
};

export type AdminHotspotIndustryCorrectionField = keyof AdminHotspotIndustryCorrectionForm;

export type AdminHotspotParserPolicyForm = {
  channelId: string;
  channelKey: string;
  channelName: string;
  fallbackEngine: string;
  primaryEngine: string;
  shadowEngine: string;
};

export type AdminHotspotParserPolicyField = keyof Pick<
  AdminHotspotParserPolicyForm,
  "fallbackEngine" | "primaryEngine" | "shadowEngine"
>;

export type AdminInspirationNewsConfigDraftForm = {
  changeReason: string;
  configJson: string;
  configType: string;
  configVersion: string;
  profileId: string;
  summary: string;
  title: string;
};

export type AdminInspirationNewsConfigDraftField = keyof AdminInspirationNewsConfigDraftForm;

type AdminRuntimeState = {
  error: string;
  inspirationNewsPlatforms: AdminInspirationNewsPlatform[];
  inspirationNewsPlatformsError: string;
  inspirationNewsPlatformsLimit: number;
  inspirationNewsPlatformsLoading: boolean;
  inspirationNewsPlatformsOffset: number;
  inspirationNewsPlatformsTotal: number;
  inspirationNewsPlatformItems: AdminInspirationNewsPlatformItem[];
  inspirationNewsPlatformItemsError: string;
  inspirationNewsPlatformItemsLimit: number;
  inspirationNewsPlatformItemsLoading: boolean;
  inspirationNewsPlatformItemsOffset: number;
  inspirationNewsPlatformItemsTotal: number;
  inspirationNewsPlatformRuns: AdminInspirationNewsPlatformRun[];
  inspirationNewsPlatformRunsError: string;
  inspirationNewsPlatformRunsLimit: number;
  inspirationNewsPlatformRunsLoading: boolean;
  inspirationNewsPlatformRunsOffset: number;
  inspirationNewsPlatformRunsTotal: number;
  inspirationNewsSettings: AdminInspirationNewsSettings | null;
  inspirationNewsSettingsError: string;
  inspirationNewsSettingsLoading: boolean;
  inspirationNewsConfigDraftOpen: boolean;
  inspirationNewsConfigDraftSaving: boolean;
  inspirationNewsConfigImpactPreview: AdminInspirationNewsConfigImpactPreviewPayload | null;
  inspirationNewsConfigPreviewing: boolean;
  inspirationNewsConfigProfiles: AdminInspirationNewsConfigProfile[];
  inspirationNewsConfigProfilesArchivedCount: number;
  inspirationNewsConfigProfilesDraftCount: number;
  inspirationNewsConfigProfilesError: string;
  inspirationNewsConfigProfilesLoading: boolean;
  inspirationNewsConfigProfilesPublishedCount: number;
  inspirationNewsConfigProfilesTotal: number;
  inspirationNewsConfigPublishingId: string;
  inspirationNewsConfigRollingBackId: string;
  hotspotAuditDetail: AdminHotspotAudit | null;
  hotspotAuditDetailError: string;
  hotspotAuditDetailLoading: boolean;
  hotspotAudits: AdminHotspotAudit[];
  hotspotAuditsError: string;
  hotspotAuditsLimit: number;
  hotspotAuditsLoading: boolean;
  hotspotAuditsOffset: number;
  hotspotAuditsTotal: number;
  hotspotIndustryCorrectionResult: AdminHotspotIndustryCorrectionResult | null;
  hotspotIndustryCorrectionSaving: boolean;
  hotspotChannelRecoveringKey: string;
  hotspotChannels: AdminHotspotChannel[];
  hotspotChannelsError: string;
  hotspotChannelsLimit: number;
  hotspotChannelsLoading: boolean;
  hotspotChannelsOffset: number;
  hotspotChannelsTotal: number;
  hotspotFailureReplayError: string;
  hotspotFailureReplayLoadingRecordId: string;
  hotspotFailureReplayOpen: boolean;
  hotspotFailureReplayResult: AdminHotspotFailureReplayResult | null;
  hotspotParserPolicyChannel: AdminHotspotChannel | null;
  hotspotParserPolicyError: string;
  hotspotParserPolicyOpen: boolean;
  hotspotParserPolicyRollingBack: boolean;
  hotspotParserPolicySaving: boolean;
  hotspotParserRuntime: AdminHotspotParserRuntime | null;
  hotspotParserRuntimeError: string;
  hotspotParserRuntimeLoading: boolean;
  loading: boolean;
  payload: AdminPayload | null;
  requeueMode: string;
  savingQueue: boolean;
};

type RouterLike = {
  push: (to: unknown) => unknown;
  replace: (to: unknown) => unknown;
};

type NotifyLike = {
  error?: ((message: string) => void) | undefined;
  success?: ((message: string) => void) | undefined;
};

type AdminPageRuntimeOptions = {
  notify?: NotifyLike | undefined;
  refreshShellSession?: (() => Promise<unknown> | unknown) | undefined;
  router?: RouterLike | undefined;
};

interface AdminRuntimeRecord {
  [key: string]: unknown;
}

function isRecord(value: unknown): value is AdminRuntimeRecord {
  return value !== null && typeof value === "object";
}

function getRedirectTo(error: unknown) {
  return isRecord(error) ? error["redirectTo"] : "";
}

function getMessage(error: unknown, fallback: string) {
  if (!isRecord(error)) return fallback;
  return String(error["message"] || fallback);
}

function defaultInspirationNewsConfigDraftForm(configType = "heat"): AdminInspirationNewsConfigDraftForm {
  return {
    changeReason: "",
    configJson: "{}",
    configType,
    configVersion: "",
    profileId: "",
    summary: "",
    title: "",
  };
}

export function useAdminPageRuntime(options: AdminPageRuntimeOptions = {}) {
  const router = options.router || useRouter();
  const refreshShellSession = options.refreshShellSession || (async () => {});
  const notify = options.notify || {};

  const state = reactive<AdminRuntimeState>({
    loading: true,
    error: "",
    payload: null,
    savingQueue: false,
    requeueMode: "",
    inspirationNewsPlatforms: [],
    inspirationNewsPlatformsError: "",
    inspirationNewsPlatformsLimit: INSPIRATION_NEWS_PLATFORM_DEFAULT_LIMIT,
    inspirationNewsPlatformsLoading: false,
    inspirationNewsPlatformsOffset: 0,
    inspirationNewsPlatformsTotal: 0,
    inspirationNewsPlatformItems: [],
    inspirationNewsPlatformItemsError: "",
    inspirationNewsPlatformItemsLimit: INSPIRATION_NEWS_PLATFORM_DETAIL_SOURCE_LIMIT,
    inspirationNewsPlatformItemsLoading: false,
    inspirationNewsPlatformItemsOffset: 0,
    inspirationNewsPlatformItemsTotal: 0,
    inspirationNewsPlatformRuns: [],
    inspirationNewsPlatformRunsError: "",
    inspirationNewsPlatformRunsLimit: INSPIRATION_NEWS_PLATFORM_DETAIL_SOURCE_LIMIT,
    inspirationNewsPlatformRunsLoading: false,
    inspirationNewsPlatformRunsOffset: 0,
    inspirationNewsPlatformRunsTotal: 0,
    inspirationNewsSettings: null,
    inspirationNewsSettingsError: "",
    inspirationNewsSettingsLoading: false,
    inspirationNewsConfigDraftOpen: false,
    inspirationNewsConfigDraftSaving: false,
    inspirationNewsConfigImpactPreview: null,
    inspirationNewsConfigPreviewing: false,
    inspirationNewsConfigProfiles: [],
    inspirationNewsConfigProfilesArchivedCount: 0,
    inspirationNewsConfigProfilesDraftCount: 0,
    inspirationNewsConfigProfilesError: "",
    inspirationNewsConfigProfilesLoading: false,
    inspirationNewsConfigProfilesPublishedCount: 0,
    inspirationNewsConfigProfilesTotal: 0,
    inspirationNewsConfigPublishingId: "",
    inspirationNewsConfigRollingBackId: "",
    hotspotAuditDetail: null,
    hotspotAuditDetailError: "",
    hotspotAuditDetailLoading: false,
    hotspotAudits: [],
    hotspotAuditsError: "",
    hotspotAuditsLimit: HOTSPOT_AUDIT_DEFAULT_LIMIT,
    hotspotAuditsLoading: false,
    hotspotAuditsOffset: 0,
    hotspotAuditsTotal: 0,
    hotspotIndustryCorrectionResult: null,
    hotspotIndustryCorrectionSaving: false,
    hotspotChannelRecoveringKey: "",
    hotspotChannelsLoading: false,
    hotspotChannelsError: "",
    hotspotChannels: [],
    hotspotChannelsTotal: 0,
    hotspotChannelsLimit: HOTSPOT_CHANNEL_DEFAULT_LIMIT,
    hotspotChannelsOffset: 0,
    hotspotFailureReplayError: "",
    hotspotFailureReplayLoadingRecordId: "",
    hotspotFailureReplayOpen: false,
    hotspotFailureReplayResult: null,
    hotspotParserPolicyChannel: null,
    hotspotParserPolicyError: "",
    hotspotParserPolicyOpen: false,
    hotspotParserPolicyRollingBack: false,
    hotspotParserPolicySaving: false,
    hotspotParserRuntime: null,
    hotspotParserRuntimeError: "",
    hotspotParserRuntimeLoading: false,
  });

  const queueForm = reactive<AdminQueueForm>({
    dispatchEnabled: true,
    maxConcurrency: 16,
    hotspotReservedPercent: 25,
    generalReservedPercent: 25,
    pollIntervalSeconds: 1,
    defaultTimeoutSeconds: 300,
    graceTimeoutSeconds: 10,
  });

  const hotspotChannelFilters = reactive<AdminHotspotChannelFilters>({
    collectMode: "",
    keyword: "",
    limit: HOTSPOT_CHANNEL_DEFAULT_LIMIT,
    offset: 0,
    platformKey: "",
    region: "",
    status: "",
  });

  const inspirationNewsPlatformFilters = reactive<AdminInspirationNewsPlatformFilters>({
    collectMode: "",
    collectionStatus: "",
    contentType: "",
    keyword: "",
    limit: INSPIRATION_NEWS_PLATFORM_DEFAULT_LIMIT,
    offset: 0,
    platformKey: "",
    region: "",
    status: "",
  });

  const hotspotAuditFilters = reactive<AdminHotspotAuditFilters>({
    commandType: "",
    keyword: "",
    limit: HOTSPOT_AUDIT_DEFAULT_LIMIT,
    offset: 0,
    status: "",
  });

  const inspirationNewsConfigDraftForm = reactive<AdminInspirationNewsConfigDraftForm>(
    defaultInspirationNewsConfigDraftForm(),
  );

  const hotspotIndustryCorrectionForm = reactive<AdminHotspotIndustryCorrectionForm>({
    industryKeysText: "",
    itemId: "",
  });

  const hotspotParserPolicyForm = reactive<AdminHotspotParserPolicyForm>({
    channelId: "",
    channelKey: "",
    channelName: "",
    fallbackEngine: "feedparser",
    primaryEngine: "rome",
    shadowEngine: "none",
  });

  function taskStatusColor(status: unknown) {
    if (status === "completed") return "green";
    if (status === "running") return "processing";
    if (status === "queued") return "gold";
    if (status === "failed") return "red";
    if (status === "canceled") return "default";
    return "default";
  }

  function roleLabel(role: unknown): string {
    if (role === "admin") return "管理员";
    if (role === "user") return "普通用户";
    return String(role || "-");
  }

  function hotspotChannelStatusLabel(status: unknown): string {
    if (status === "enabled") return "已启用";
    if (status === "candidate") return "候选";
    if (status === "degraded") return "降级";
    if (status === "disabled") return "已停用";
    if (status === "requires_auth") return "需授权";
    if (status === "restricted") return "受限";
    return String(status || "-");
  }

  function hotspotChannelStatusColor(status: unknown) {
    if (status === "enabled") return "green";
    if (status === "candidate") return "blue";
    if (status === "degraded") return "gold";
    if (status === "disabled") return "default";
    if (status === "requires_auth") return "purple";
    if (status === "restricted") return "red";
    return "default";
  }

  function hotspotChannelHealthLabel(status: unknown): string {
    if (status === "healthy") return "健康";
    if (status === "degraded") return "降级";
    if (status === "failed") return "失败";
    if (status === "unknown") return "未知";
    return String(status || "-");
  }

  function hotspotChannelHealthColor(status: unknown) {
    if (status === "healthy") return "green";
    if (status === "degraded") return "gold";
    if (status === "failed") return "red";
    return "default";
  }

  function hydrate(payload: AdminPayload, syncForms = true) {
    state.payload = payload;
    if (!syncForms) return;
    Object.assign(queueForm, payload.queueSettings || {});
  }

  function inspirationNewsPlatformQuery(): AdminInspirationNewsPlatformQuery {
    return {
      collectMode: inspirationNewsPlatformFilters.collectMode,
      collectionStatus: inspirationNewsPlatformFilters.collectionStatus,
      contentType: inspirationNewsPlatformFilters.contentType,
      keyword: inspirationNewsPlatformFilters.keyword,
      limit: inspirationNewsPlatformFilters.limit,
      offset: inspirationNewsPlatformFilters.offset,
      platformKey: inspirationNewsPlatformFilters.platformKey,
      region: inspirationNewsPlatformFilters.region,
      status: inspirationNewsPlatformFilters.status,
    };
  }

  async function loadInspirationNewsPlatforms(offset = inspirationNewsPlatformFilters.offset) {
    inspirationNewsPlatformFilters.offset = Number(offset || 0);
    state.inspirationNewsPlatformsLoading = true;
    state.inspirationNewsPlatformsError = "";
    try {
      const result = await listAdminInspirationNewsPlatforms(inspirationNewsPlatformQuery());
      state.inspirationNewsPlatforms = result.items || [];
      state.inspirationNewsPlatformsTotal = Number(result.total || 0);
      state.inspirationNewsPlatformsLimit = Number(result.limit || inspirationNewsPlatformFilters.limit);
      state.inspirationNewsPlatformsOffset = Number(result.offset || 0);
    } catch (error) {
      state.inspirationNewsPlatformsError = getMessage(error, "资讯平台加载失败");
    } finally {
      state.inspirationNewsPlatformsLoading = false;
    }
  }

  async function updateInspirationNewsPlatformFilter(field: AdminInspirationNewsPlatformFilterField, value: unknown) {
    if (field === "limit" || field === "offset") {
      inspirationNewsPlatformFilters[field] = Number(value || 0);
    } else {
      inspirationNewsPlatformFilters[field] = String(value || "");
    }
    if (field !== "offset") {
      inspirationNewsPlatformFilters.offset = 0;
    }
    await loadInspirationNewsPlatforms(inspirationNewsPlatformFilters.offset);
  }

  function patchInspirationNewsPlatform(platform: AdminInspirationNewsPlatform | null | undefined) {
    const key = String(platform?.platformKey || "");
    if (!key || !platform) return;
    const index = state.inspirationNewsPlatforms.findIndex((item) => String(item.platformKey || "") === key);
    if (index >= 0) {
      state.inspirationNewsPlatforms[index] = { ...state.inspirationNewsPlatforms[index], ...platform };
      return;
    }
    state.inspirationNewsPlatforms.unshift(platform);
  }

  async function loadInspirationNewsPlatformDetail(platformKey: string) {
    const key = platformKey.trim();
    if (!key) return;
    await Promise.all([
      (async () => {
        try {
          const result = await listAdminInspirationNewsPlatforms({ platformKey: key, limit: 1, offset: 0 });
          patchInspirationNewsPlatform(result.items?.[0]);
        } catch (error) {
          state.inspirationNewsPlatformsError = getMessage(error, "资讯平台详情加载失败");
        }
      })(),
      loadHotspotChannelsByPlatform(key),
      loadInspirationNewsPlatformItems(key),
      loadInspirationNewsPlatformRuns(key),
    ]);
  }

  async function loadInspirationNewsPlatformItems(
    platformKey: string,
    offset = state.inspirationNewsPlatformItemsOffset,
  ) {
    const key = platformKey.trim();
    if (!key) return;
    state.inspirationNewsPlatformItemsLoading = true;
    state.inspirationNewsPlatformItemsError = "";
    try {
      const result = await listAdminInspirationNewsPlatformItems({
        limit: state.inspirationNewsPlatformItemsLimit || INSPIRATION_NEWS_PLATFORM_DETAIL_SOURCE_LIMIT,
        offset: Number(offset || 0),
        platformKey: key,
      });
      state.inspirationNewsPlatformItems = result.items || [];
      state.inspirationNewsPlatformItemsTotal = Number(result.total || 0);
      state.inspirationNewsPlatformItemsLimit = Number(result.limit || INSPIRATION_NEWS_PLATFORM_DETAIL_SOURCE_LIMIT);
      state.inspirationNewsPlatformItemsOffset = Number(result.offset || 0);
    } catch (error) {
      state.inspirationNewsPlatformItemsError = getMessage(error, "平台热点数据加载失败");
    } finally {
      state.inspirationNewsPlatformItemsLoading = false;
    }
  }

  async function loadInspirationNewsPlatformRuns(
    platformKey: string,
    offset = state.inspirationNewsPlatformRunsOffset,
  ) {
    const key = platformKey.trim();
    if (!key) return;
    state.inspirationNewsPlatformRunsLoading = true;
    state.inspirationNewsPlatformRunsError = "";
    try {
      const result = await listAdminInspirationNewsPlatformRuns({
        limit: state.inspirationNewsPlatformRunsLimit || INSPIRATION_NEWS_PLATFORM_DETAIL_SOURCE_LIMIT,
        offset: Number(offset || 0),
        platformKey: key,
      });
      state.inspirationNewsPlatformRuns = result.items || [];
      state.inspirationNewsPlatformRunsTotal = Number(result.total || 0);
      state.inspirationNewsPlatformRunsLimit = Number(result.limit || INSPIRATION_NEWS_PLATFORM_DETAIL_SOURCE_LIMIT);
      state.inspirationNewsPlatformRunsOffset = Number(result.offset || 0);
    } catch (error) {
      state.inspirationNewsPlatformRunsError = getMessage(error, "平台采集记录加载失败");
    } finally {
      state.inspirationNewsPlatformRunsLoading = false;
    }
  }

  async function loadInspirationNewsSettings() {
    state.inspirationNewsSettingsLoading = true;
    state.inspirationNewsSettingsError = "";
    try {
      state.inspirationNewsSettings = await getAdminInspirationNewsSettings();
    } catch (error) {
      state.inspirationNewsSettingsError = getMessage(error, "资讯选题基础配置加载失败");
    } finally {
      state.inspirationNewsSettingsLoading = false;
    }
  }

  async function loadInspirationNewsConfigProfiles() {
    state.inspirationNewsConfigProfilesLoading = true;
    state.inspirationNewsConfigProfilesError = "";
    try {
      const result = await listAdminInspirationNewsConfigProfiles();
      state.inspirationNewsConfigProfiles = result.items || [];
      state.inspirationNewsConfigProfilesTotal = Number(result.total || 0);
      state.inspirationNewsConfigProfilesPublishedCount = Number(result.publishedCount || 0);
      state.inspirationNewsConfigProfilesDraftCount = Number(result.draftCount || 0);
      state.inspirationNewsConfigProfilesArchivedCount = Number(result.archivedCount || 0);
    } catch (error) {
      state.inspirationNewsConfigProfilesError = getMessage(error, "资讯选题配置版本加载失败");
    } finally {
      state.inspirationNewsConfigProfilesLoading = false;
    }
  }

  async function loadInspirationNewsConfig() {
    await Promise.all([loadInspirationNewsSettings(), loadInspirationNewsConfigProfiles()]);
  }

  function inspirationNewsConfigProfileId(profile: AdminInspirationNewsConfigProfile | string | number | null | undefined) {
    if (profile === null || profile === undefined) return "";
    if (typeof profile === "object") return profile.profileId || "";
    return profile;
  }

  function inspirationNewsConfigDraftFromProfile(
    profile: AdminInspirationNewsConfigProfile | null | undefined,
  ): AdminInspirationNewsConfigDraftForm {
    const isDraft = profile?.status === "draft";
    return {
      ...defaultInspirationNewsConfigDraftForm(profile?.configType || "heat"),
      changeReason: profile?.changeReason || "",
      configJson: profile?.configJson || "{}",
      configType: profile?.configType || "heat",
      configVersion: isDraft ? profile?.configVersion || "" : "",
      profileId: isDraft && profile?.profileId !== undefined && profile?.profileId !== null ? String(profile.profileId) : "",
      summary: profile?.summary || "",
      title: profile?.title || "",
    };
  }

  function openInspirationNewsConfigDraft(profile?: AdminInspirationNewsConfigProfile | null) {
    Object.assign(inspirationNewsConfigDraftForm, inspirationNewsConfigDraftFromProfile(profile));
    state.inspirationNewsConfigImpactPreview = null;
    state.inspirationNewsConfigDraftOpen = true;
  }

  function closeInspirationNewsConfigDraft() {
    state.inspirationNewsConfigDraftOpen = false;
    state.inspirationNewsConfigImpactPreview = null;
    Object.assign(inspirationNewsConfigDraftForm, defaultInspirationNewsConfigDraftForm());
  }

  function updateInspirationNewsConfigDraftField(field: AdminInspirationNewsConfigDraftField, value: unknown) {
    inspirationNewsConfigDraftForm[field] = String(value ?? "");
  }

  function inspirationNewsConfigDraftPayload(): AdminInspirationNewsConfigProfilePayload {
    return {
      changeReason: inspirationNewsConfigDraftForm.changeReason.trim(),
      configJson: inspirationNewsConfigDraftForm.configJson.trim() || "{}",
      configType: inspirationNewsConfigDraftForm.configType.trim(),
      configVersion: inspirationNewsConfigDraftForm.configVersion.trim(),
      profileId: inspirationNewsConfigDraftForm.profileId.trim() || undefined,
      summary: inspirationNewsConfigDraftForm.summary.trim(),
      title: inspirationNewsConfigDraftForm.title.trim(),
    };
  }

  async function saveInspirationNewsConfigDraft() {
    const payload = inspirationNewsConfigDraftPayload();
    if (!payload.configType) {
      notify.error?.("配置类型不能为空");
      return;
    }
    state.inspirationNewsConfigDraftSaving = true;
    try {
      const result = await saveAdminInspirationNewsConfigDraft(payload);
      notify.success?.(getMessage(result, "基础配置草稿已保存"));
      Object.assign(inspirationNewsConfigDraftForm, inspirationNewsConfigDraftFromProfile(result.profile));
      await loadInspirationNewsConfigProfiles();
    } catch (error) {
      notify.error?.(getMessage(error, "保存基础配置草稿失败"));
    } finally {
      state.inspirationNewsConfigDraftSaving = false;
    }
  }

  async function previewInspirationNewsConfigImpact() {
    const payload = inspirationNewsConfigDraftPayload();
    if (!payload.configType) {
      notify.error?.("配置类型不能为空");
      return;
    }
    state.inspirationNewsConfigPreviewing = true;
    try {
      state.inspirationNewsConfigImpactPreview = await previewAdminInspirationNewsConfigImpact(payload);
      notify.success?.("影响预览已生成");
    } catch (error) {
      notify.error?.(getMessage(error, "生成影响预览失败"));
    } finally {
      state.inspirationNewsConfigPreviewing = false;
    }
  }

  async function publishInspirationNewsConfigProfile(
    profileOrId: AdminInspirationNewsConfigProfile | string | number | null | undefined,
  ) {
    const profileId = inspirationNewsConfigProfileId(profileOrId);
    if (!profileId) {
      notify.error?.("配置版本 ID 为空，不能发布");
      return;
    }
    state.inspirationNewsConfigPublishingId = String(profileId);
    try {
      const result = await publishAdminInspirationNewsConfigProfile(profileId);
      notify.success?.(getMessage(result, "基础配置已发布"));
      await loadInspirationNewsConfig();
    } catch (error) {
      notify.error?.(getMessage(error, "发布基础配置失败"));
    } finally {
      state.inspirationNewsConfigPublishingId = "";
    }
  }

  async function rollbackInspirationNewsConfigProfile(
    profileOrId: AdminInspirationNewsConfigProfile | string | number | null | undefined,
  ) {
    const profileId = inspirationNewsConfigProfileId(profileOrId);
    if (!profileId) {
      notify.error?.("配置版本 ID 为空，不能回滚");
      return;
    }
    state.inspirationNewsConfigRollingBackId = String(profileId);
    try {
      const result = await rollbackAdminInspirationNewsConfigProfile({
        reason: "管理员从后台回滚配置",
        targetProfileId: profileId,
      });
      notify.success?.(getMessage(result, "基础配置已回滚"));
      await loadInspirationNewsConfig();
    } catch (error) {
      notify.error?.(getMessage(error, "回滚基础配置失败"));
    } finally {
      state.inspirationNewsConfigRollingBackId = "";
    }
  }

  async function load() {
    state.loading = true;
    state.error = "";
    try {
      const data = await getAdminPayload();
      hydrate(data);
      await refreshShellSession();
      await loadInspirationNewsPlatforms();
    } catch (error) {
      const redirect = getRedirectTo(error);
      if (redirect) {
        router.replace(redirect);
        return;
      }
      state.error = getMessage(error, "管理后台加载失败");
    } finally {
      state.loading = false;
    }
  }

  function hotspotChannelQuery(): AdminHotspotChannelQuery {
    return {
      collectMode: hotspotChannelFilters.collectMode,
      keyword: hotspotChannelFilters.keyword,
      limit: hotspotChannelFilters.limit,
      offset: hotspotChannelFilters.offset,
      platformKey: hotspotChannelFilters.platformKey,
      region: hotspotChannelFilters.region,
      status: hotspotChannelFilters.status,
    };
  }

  async function loadHotspotChannels(offset = hotspotChannelFilters.offset) {
    hotspotChannelFilters.offset = Number(offset || 0);
    state.hotspotChannelsLoading = true;
    state.hotspotChannelsError = "";
    try {
      const result = await listAdminHotspotChannels(hotspotChannelQuery());
      state.hotspotChannels = result.items || [];
      state.hotspotChannelsTotal = Number(result.total || 0);
      state.hotspotChannelsLimit = Number(result.limit || hotspotChannelFilters.limit);
      state.hotspotChannelsOffset = Number(result.offset || 0);
    } catch (error) {
      state.hotspotChannelsError = getMessage(error, "热点渠道加载失败");
    } finally {
      state.hotspotChannelsLoading = false;
    }
  }

  async function loadHotspotChannelsByPlatform(platformKey: string) {
    const key = platformKey.trim();
    if (!key) return;
    state.hotspotChannelsLoading = true;
    state.hotspotChannelsError = "";
    try {
      const result = await listAdminHotspotChannels({
        limit: INSPIRATION_NEWS_PLATFORM_DETAIL_SOURCE_LIMIT,
        offset: 0,
        platformKey: key,
      });
      state.hotspotChannels = result.items || [];
      state.hotspotChannelsTotal = Number(result.total || 0);
      state.hotspotChannelsLimit = Number(result.limit || INSPIRATION_NEWS_PLATFORM_DETAIL_SOURCE_LIMIT);
      state.hotspotChannelsOffset = Number(result.offset || 0);
    } catch (error) {
      state.hotspotChannelsError = getMessage(error, "平台渠道加载失败");
    } finally {
      state.hotspotChannelsLoading = false;
    }
  }

  async function recoverHotspotChannel(channel: AdminHotspotChannel) {
    const channelKey = String(channel?.channelKey || "").trim();
    if (!channelKey) return;
    state.hotspotChannelRecoveringKey = channelKey;
    try {
      const result = await recoverAdminHotspotChannel({ channelKey });
      notify.success?.(getMessage(result, "渠道恢复采集任务已提交"));
      const platformKey = String(channel?.platformKey || "").trim();
      if (platformKey) {
        await Promise.all([
          loadHotspotChannelsByPlatform(platformKey),
          loadInspirationNewsPlatformRuns(platformKey),
        ]);
      } else {
        await loadHotspotChannels();
      }
    } catch (error) {
      notify.error?.(getMessage(error, "渠道恢复采集失败"));
    } finally {
      state.hotspotChannelRecoveringKey = "";
    }
  }

  async function replayHotspotFailure(channel: AdminHotspotChannel) {
    const collectRecordId = channel?.lastCollectRecordId;
    if (!collectRecordId) return;
    state.hotspotFailureReplayLoadingRecordId = String(collectRecordId);
    state.hotspotFailureReplayError = "";
    state.hotspotFailureReplayResult = null;
    try {
      state.hotspotFailureReplayResult = await replayAdminHotspotFailure({
        collectRecordId,
        parserVersion: "current",
      });
      state.hotspotFailureReplayOpen = true;
    } catch (error) {
      state.hotspotFailureReplayError = getMessage(error, "失败证据离线回放失败");
      state.hotspotFailureReplayOpen = true;
    } finally {
      state.hotspotFailureReplayLoadingRecordId = "";
    }
  }

  function closeHotspotFailureReplay() {
    state.hotspotFailureReplayOpen = false;
    state.hotspotFailureReplayError = "";
    state.hotspotFailureReplayResult = null;
  }

  async function loadHotspotParserRuntime() {
    state.hotspotParserRuntimeLoading = true;
    state.hotspotParserRuntimeError = "";
    try {
      state.hotspotParserRuntime = await getAdminHotspotParserRuntime();
    } catch (error) {
      state.hotspotParserRuntime = null;
      state.hotspotParserRuntimeError = getMessage(error, "Feedparser Worker 配置加载失败");
    } finally {
      state.hotspotParserRuntimeLoading = false;
    }
  }

  function openHotspotParserPolicy(channel: AdminHotspotChannel) {
    if (String(channel?.collectMode || "") !== "rss") {
      notify.error?.("只有 RSS/Feed 渠道可以配置 Feed 解析策略");
      return;
    }
    state.hotspotParserPolicyChannel = channel;
    state.hotspotParserPolicyError = "";
    state.hotspotParserPolicyOpen = true;
    Object.assign(hotspotParserPolicyForm, {
      channelId: String(channel.channelId || ""),
      channelKey: String(channel.channelKey || ""),
      channelName: String(channel.channelName || channel.channelKey || ""),
      fallbackEngine: String(channel.parserFallbackEngine || "feedparser"),
      primaryEngine: String(channel.parserPrimaryEngine || "rome"),
      shadowEngine: String(channel.parserShadowEngine || "none"),
    });
    void loadHotspotParserRuntime();
  }

  function closeHotspotParserPolicy() {
    state.hotspotParserPolicyOpen = false;
    state.hotspotParserPolicyError = "";
    state.hotspotParserPolicyChannel = null;
  }

  function updateHotspotParserPolicyField(field: AdminHotspotParserPolicyField, value: unknown) {
    const nextValue = String(value || "");
    hotspotParserPolicyForm[field] = nextValue;
    if (field === "primaryEngine") {
      if (hotspotParserPolicyForm.fallbackEngine === nextValue) {
        hotspotParserPolicyForm.fallbackEngine = "none";
      }
      if (hotspotParserPolicyForm.shadowEngine === nextValue) {
        hotspotParserPolicyForm.shadowEngine = "none";
      }
    }
    state.hotspotParserPolicyError = "";
  }

  async function reloadHotspotParserChannel() {
    const platformKey = String(state.hotspotParserPolicyChannel?.platformKey || "").trim();
    if (platformKey) {
      await loadHotspotChannelsByPlatform(platformKey);
    } else {
      await loadHotspotChannels();
    }
  }

  function validateHotspotParserPolicy() {
    if (hotspotParserPolicyForm.primaryEngine === hotspotParserPolicyForm.fallbackEngine) {
      return "失败回退解析器不能与主解析器相同";
    }
    if (hotspotParserPolicyForm.primaryEngine === hotspotParserPolicyForm.shadowEngine) {
      return "影子解析器不能与主解析器相同";
    }
    return "";
  }

  async function saveHotspotParserPolicy() {
    if (!hotspotParserPolicyForm.channelId) {
      state.hotspotParserPolicyError = "渠道 ID 为空，不能保存解析策略";
      return;
    }
    const validationError = validateHotspotParserPolicy();
    if (validationError) {
      state.hotspotParserPolicyError = validationError;
      return;
    }
    state.hotspotParserPolicySaving = true;
    state.hotspotParserPolicyError = "";
    try {
      const result = await updateAdminHotspotParserPolicy({
        channelId: hotspotParserPolicyForm.channelId,
        fallbackEngine: hotspotParserPolicyForm.fallbackEngine,
        primaryEngine: hotspotParserPolicyForm.primaryEngine,
        shadowEngine: hotspotParserPolicyForm.shadowEngine,
      });
      notify.success?.(getMessage(result, "Feed 解析策略已更新"));
      await reloadHotspotParserChannel();
      closeHotspotParserPolicy();
    } catch (error) {
      state.hotspotParserPolicyError = getMessage(error, "Feed 解析策略更新失败");
    } finally {
      state.hotspotParserPolicySaving = false;
    }
  }

  async function rollbackHotspotParserPolicy() {
    if (!hotspotParserPolicyForm.channelId) {
      state.hotspotParserPolicyError = "渠道 ID 为空，不能回退解析策略";
      return;
    }
    state.hotspotParserPolicyRollingBack = true;
    state.hotspotParserPolicyError = "";
    try {
      const result = await rollbackAdminHotspotParserPolicy({
        channelId: hotspotParserPolicyForm.channelId,
      });
      Object.assign(hotspotParserPolicyForm, {
        fallbackEngine: String(result.fallbackEngine || "none"),
        primaryEngine: String(result.primaryEngine || "rome"),
        shadowEngine: String(result.shadowEngine || "none"),
      });
      if (state.hotspotParserPolicyChannel) {
        state.hotspotParserPolicyChannel = {
          ...state.hotspotParserPolicyChannel,
          parserFallbackEngine: String(result.fallbackEngine || "none"),
          parserPrimaryEngine: String(result.primaryEngine || "rome"),
          parserRollbackRecommended: false,
          parserShadowEngine: String(result.shadowEngine || "none"),
        };
      }
      notify.success?.(getMessage(result, "Feed 解析策略已回退到 ROME"));
      await reloadHotspotParserChannel();
    } catch (error) {
      state.hotspotParserPolicyError = getMessage(error, "Feed 解析策略回退失败");
    } finally {
      state.hotspotParserPolicyRollingBack = false;
    }
  }

  async function updateHotspotChannelFilter(field: AdminHotspotChannelFilterField, value: unknown) {
    if (field === "limit" || field === "offset") {
      hotspotChannelFilters[field] = Number(value || 0);
    } else {
      hotspotChannelFilters[field] = String(value || "");
    }
    if (field !== "offset") {
      hotspotChannelFilters.offset = 0;
    }
    await loadHotspotChannels(hotspotChannelFilters.offset);
  }

  function hotspotAuditQuery(): AdminHotspotAuditQuery {
    return {
      commandType: hotspotAuditFilters.commandType,
      keyword: hotspotAuditFilters.keyword,
      limit: hotspotAuditFilters.limit,
      offset: hotspotAuditFilters.offset,
      status: hotspotAuditFilters.status,
    };
  }

  async function loadHotspotAudits(offset = hotspotAuditFilters.offset) {
    hotspotAuditFilters.offset = Number(offset || 0);
    state.hotspotAuditsLoading = true;
    state.hotspotAuditsError = "";
    try {
      const result = await listAdminHotspotAudits(hotspotAuditQuery());
      state.hotspotAudits = result.items || [];
      state.hotspotAuditsTotal = Number(result.total || 0);
      state.hotspotAuditsLimit = Number(result.limit || hotspotAuditFilters.limit);
      state.hotspotAuditsOffset = Number(result.offset || 0);
    } catch (error) {
      state.hotspotAuditsError = getMessage(error, "热点审计加载失败");
    } finally {
      state.hotspotAuditsLoading = false;
    }
  }

  function hotspotAuditCommandId(itemOrCommandId: AdminHotspotAudit | string | number | null | undefined) {
    if (itemOrCommandId === null || itemOrCommandId === undefined) return "";
    if (typeof itemOrCommandId === "object") return itemOrCommandId.commandId || "";
    return itemOrCommandId;
  }

  async function loadHotspotAuditDetail(itemOrCommandId: AdminHotspotAudit | string | number | null | undefined) {
    const commandId = hotspotAuditCommandId(itemOrCommandId);
    if (!commandId) {
      notify.error?.("Command ID 为空，不能查看审计详情");
      return;
    }
    state.hotspotAuditDetailLoading = true;
    state.hotspotAuditDetailError = "";
    try {
      state.hotspotAuditDetail = await getAdminHotspotAuditDetail(commandId);
    } catch (error) {
      const message = getMessage(error, "热点审计详情加载失败");
      state.hotspotAuditDetailError = message;
      notify.error?.(message);
    } finally {
      state.hotspotAuditDetailLoading = false;
    }
  }

  async function updateHotspotAuditFilter(field: AdminHotspotAuditFilterField, value: unknown) {
    if (field === "limit" || field === "offset") {
      hotspotAuditFilters[field] = Number(value || 0);
    } else {
      hotspotAuditFilters[field] = String(value || "");
    }
    if (field !== "offset") {
      hotspotAuditFilters.offset = 0;
    }
    await loadHotspotAudits(hotspotAuditFilters.offset);
  }

  function updateHotspotIndustryCorrectionField(field: AdminHotspotIndustryCorrectionField, value: unknown) {
    hotspotIndustryCorrectionForm[field] = String(value ?? "");
  }

  function parseIndustryKeys(value: string) {
    return value
      .split(/[\s,，]+/)
      .map((item) => item.trim())
      .filter(Boolean);
  }

  async function correctHotspotItemIndustries() {
    const itemId = hotspotIndustryCorrectionForm.itemId.trim();
    const industryKeys = parseIndustryKeys(hotspotIndustryCorrectionForm.industryKeysText);
    if (!itemId || industryKeys.length === 0) {
      notify.error?.("热点 ID 和行业 key 不能为空");
      return;
    }
    state.hotspotIndustryCorrectionSaving = true;
    try {
      const result = await correctAdminHotspotItemIndustries(itemId, { industryKeys });
      state.hotspotIndustryCorrectionResult = result;
      notify.success?.(getMessage(result, "热点行业已修正"));
    } catch (error) {
      notify.error?.(getMessage(error, "热点行业修正失败"));
    } finally {
      state.hotspotIndustryCorrectionSaving = false;
    }
  }

  async function saveChannel(channel: AdminChannel) {
    try {
      const result = await saveAdminChannel(channel.id, {
        enabled: channel.enabled,
        weight: channel.weight,
        description: channel.description,
      });
      hydrate(result);
      notify.success?.(getMessage(result, "热点渠道已更新"));
    } catch (error) {
      notify.error?.(getMessage(error, "保存渠道失败"));
    }
  }

  async function saveQueueSettings() {
    state.savingQueue = true;
    try {
      const result = await saveQueueSettingsApi({ ...queueForm });
      hydrate(result);
      notify.success?.(getMessage(result, "队列配置已更新"));
    } catch (error) {
      notify.error?.(getMessage(error, "更新队列配置失败"));
    } finally {
      state.savingQueue = false;
    }
  }

  async function requeue(mode: string) {
    state.requeueMode = mode;
    try {
      const result = await requeueAdminTasks({ mode });
      hydrate(result, false);
      notify.success?.(getMessage(result, "任务操作已执行"));
    } catch (error) {
      notify.error?.(getMessage(error, "任务操作失败"));
    } finally {
      state.requeueMode = "";
    }
  }

  function openTask(item: { id?: unknown } | null | undefined) {
    if (!item?.id) return;
    router.push({ path: "/tasks/detail", query: { jobId: String(item.id) } });
  }

  onMounted(load);
  return {
    closeInspirationNewsConfigDraft,
    closeHotspotFailureReplay,
    closeHotspotParserPolicy,
    correctHotspotItemIndustries,
    hotspotIndustryCorrectionForm,
    hotspotParserPolicyForm,
    hotspotAuditFilters,
    inspirationNewsPlatformFilters,
    inspirationNewsConfigDraftForm,
    hotspotChannelFilters,
    hotspotChannelHealthColor,
    hotspotChannelHealthLabel,
    hotspotChannelStatusColor,
    hotspotChannelStatusLabel,
    loadHotspotAuditDetail,
    loadHotspotAudits,
    loadInspirationNewsPlatformDetail,
    loadInspirationNewsPlatformItems,
    loadInspirationNewsPlatforms,
    loadInspirationNewsPlatformRuns,
    loadInspirationNewsConfig,
    loadInspirationNewsConfigProfiles,
    loadInspirationNewsSettings,
    loadHotspotChannels,
    openInspirationNewsConfigDraft,
    openHotspotParserPolicy,
    openTask,
    previewInspirationNewsConfigImpact,
    publishInspirationNewsConfigProfile,
    queueForm,
    rollbackInspirationNewsConfigProfile,
    rollbackHotspotParserPolicy,
    requeue,
    recoverHotspotChannel,
    replayHotspotFailure,
    roleLabel,
    saveChannel,
    saveInspirationNewsConfigDraft,
    saveHotspotParserPolicy,
    saveQueueSettings,
    state,
    taskStatusColor,
    updateHotspotAuditFilter,
    updateInspirationNewsPlatformFilter,
    updateInspirationNewsConfigDraftField,
    updateHotspotIndustryCorrectionField,
    updateHotspotParserPolicyField,
    updateHotspotChannelFilter,
  };
}
