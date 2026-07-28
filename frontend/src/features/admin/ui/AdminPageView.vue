<script setup lang="ts">
import { computed, inject, ref } from "vue";
import { FlaskConical, RefreshCw, Settings2, Undo2 } from "lucide-vue-next";
import { routeLocationKey, routerKey, type RouteLocationNormalizedLoaded } from "vue-router";

import {
  AppAlert,
  AppButton,
  AppDataTable,
  AppForm,
  AppFormItem,
  AppInput,
  AppModal,
  AppPagination,
  AppSegmented,
  AppSelect,
  AppSkeleton,
  AppTag,
  AppTextarea,
  type AppDataTableColumn,
} from "@/shared/ui";
import type {
  AdminHotspotIndustryCorrectionResult,
  AdminHotspotChannel,
  AdminHotspotFailureReplayResult,
  AdminHotspotParserRuntime,
  AdminInspirationNewsConfigImpactPreviewPayload,
  AdminInspirationNewsConfigProfile,
  AdminInspirationNewsPlatform,
  AdminInspirationNewsPlatformItem,
  AdminInspirationNewsPlatformRun,
  AdminInspirationNewsSettings,
  AdminInspirationNewsSettingsEntry,
  AdminInspirationNewsSettingsSection,
  AdminPayload,
} from "../api";
import type {
  AdminHotspotIndustryCorrectionField,
  AdminHotspotIndustryCorrectionForm,
  AdminHotspotParserPolicyField,
  AdminHotspotParserPolicyForm,
  AdminInspirationNewsConfigDraftField,
  AdminInspirationNewsConfigDraftForm,
  AdminInspirationNewsPlatformFilterField,
  AdminInspirationNewsPlatformFilters,
} from "../model/runtime/useAdminPageRuntime";

defineOptions({ name: "AdminPageView", inheritAttrs: false });

type AdminPageState = {
  error: string;
  hotspotIndustryCorrectionResult: AdminHotspotIndustryCorrectionResult | null;
  hotspotIndustryCorrectionSaving: boolean;
  hotspotChannelRecoveringKey: string;
  hotspotChannels: AdminHotspotChannel[];
  hotspotChannelsError: string;
  hotspotChannelsLoading: boolean;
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
  loading: boolean;
  payload: AdminPayload | null;
};

type AdminPageViewProps = {
  hotspotIndustryCorrectionForm: AdminHotspotIndustryCorrectionForm;
  hotspotParserPolicyForm: AdminHotspotParserPolicyForm;
  inspirationNewsConfigDraftForm: AdminInspirationNewsConfigDraftForm;
  hotspotChannelHealthColor: (status: unknown) => string;
  hotspotChannelHealthLabel: (status: unknown) => string;
  hotspotChannelStatusColor: (status: unknown) => string;
  hotspotChannelStatusLabel: (status: unknown) => string;
  inspirationNewsPlatformFilters: AdminInspirationNewsPlatformFilters;
  state: AdminPageState;
};

type NewsAdminTab = "platforms" | "config";
type PlatformDetailTab = "overview" | "sources" | "items" | "runs" | "governance";

const props = defineProps<AdminPageViewProps>();
const emit = defineEmits<{
  (event: "close-inspiration-news-config-draft"): void;
  (event: "close-hotspot-failure-replay"): void;
  (event: "close-hotspot-parser-policy"): void;
  (event: "correct-hotspot-item-industries"): void;
  (event: "load-inspiration-news-platform-detail", platformKey: string): void;
  (event: "open-inspiration-news-config-draft", profile?: AdminInspirationNewsConfigProfile | null): void;
  (event: "open-hotspot-parser-policy", channel: AdminHotspotChannel): void;
  (event: "preview-inspiration-news-config-impact"): void;
  (event: "publish-inspiration-news-config-profile", profile: AdminInspirationNewsConfigProfile): void;
  (event: "recover-hotspot-channel", channel: AdminHotspotChannel): void;
  (event: "replay-hotspot-failure", channel: AdminHotspotChannel): void;
  (event: "reload-inspiration-news-platform-items", platformKey: string, offset?: number): void;
  (event: "reload-inspiration-news-platforms", offset?: number): void;
  (event: "reload-inspiration-news-platform-runs", platformKey: string, offset?: number): void;
  (event: "reload-inspiration-news-settings"): void;
  (event: "save-inspiration-news-config-draft"): void;
  (event: "rollback-inspiration-news-config-profile", profile: AdminInspirationNewsConfigProfile): void;
  (event: "rollback-hotspot-parser-policy"): void;
  (event: "save-hotspot-parser-policy"): void;
  (event: "update-hotspot-industry-correction-field", field: AdminHotspotIndustryCorrectionField, value: unknown): void;
  (event: "update-hotspot-parser-policy-field", field: AdminHotspotParserPolicyField, value: unknown): void;
  (
    event: "update-inspiration-news-config-draft-field",
    field: AdminInspirationNewsConfigDraftField,
    value: unknown
  ): void;
  (
    event: "update-inspiration-news-platform-filter",
    field: AdminInspirationNewsPlatformFilterField,
    value: unknown
  ): void;
}>();

const route = inject(routeLocationKey, {
  name: "AdminInspirationNews",
  params: {},
  path: "/admin/inspiration/news",
  query: {},
} as unknown as RouteLocationNormalizedLoaded);
const router = inject(routerKey, null);

const platformDetailTab = ref<PlatformDetailTab>("overview");

const newsAdminTabOptions = [
  { label: "资讯平台", value: "platforms" },
  { label: "基础配置", value: "config" },
];

const platformDetailTabOptions = [
  { label: "概览", value: "overview" },
  { label: "渠道配置", value: "sources" },
  { label: "热点数据", value: "items" },
  { label: "采集记录", value: "runs" },
  { label: "数据治理", value: "governance" },
];

const platformStatusOptions = [
  { label: "全部状态", value: "" },
  { label: "启用", value: "enabled" },
  { label: "降级", value: "degraded" },
  { label: "受限", value: "restricted" },
  { label: "需授权", value: "requires_auth" },
  { label: "停用", value: "disabled" },
];

const regionOptions = [
  { label: "全部区域", value: "" },
  { label: "国内", value: "domestic" },
  { label: "国际", value: "international" },
  { label: "全球", value: "global" },
];

const contentTypeOptions = [
  { label: "全部来源类型", value: "" },
  { label: "资讯媒体", value: "news" },
  { label: "社区帖子", value: "post" },
  { label: "论坛热帖", value: "forum" },
  { label: "视频热榜", value: "video_board" },
  { label: "财经行情", value: "finance" },
  { label: "开发者动态", value: "developer" },
  { label: "知识问答", value: "qa" },
];

const collectionStatusOptions = [
  { label: "全部采集状态", value: "" },
  { label: "正常", value: "normal" },
  { label: "失败", value: "failed" },
  { label: "部分失败", value: "partial_failed" },
  { label: "受限", value: "restricted" },
  { label: "有风险", value: "risk" },
  { label: "无数据", value: "no_data" },
  { label: "已停用", value: "disabled" },
];

const adapterOptions = [
  { label: "全部采集模式", value: "" },
  { label: "RSS", value: "rss" },
  { label: "JSON", value: "json" },
  { label: "HTML", value: "html" },
  { label: "Adapter", value: "adapter" },
];

const editableStatusOptions = platformStatusOptions.filter((item) => item.value);
const editableAdapterOptions = adapterOptions.filter((item) => item.value);
const collectionModeOptions = [
  { label: "热榜", value: "hot_list" },
  { label: "信息流", value: "feed" },
  { label: "搜索", value: "search" },
  { label: "专题采集", value: "curated" },
];
const mediaTypeOptions = [
  { label: "图文资讯", value: "text" },
  { label: "视频榜单", value: "video" },
  { label: "图集", value: "image" },
  { label: "混合", value: "mixed" },
];
const catalogStatusOptions = [
  { label: "候选", value: "candidate" },
  { label: "已入库", value: "listed" },
  { label: "待治理", value: "needs_review" },
  { label: "停用", value: "disabled" },
];
const runtimeStatusOptions = [
  { label: "待配置", value: "deferred" },
  { label: "就绪", value: "ready" },
  { label: "冷却", value: "cooldown" },
  { label: "失败", value: "failed" },
];
const policyOptions = [
  { label: "未知", value: "unknown" },
  { label: "允许", value: "allowed" },
  { label: "限制", value: "restricted" },
  { label: "禁止", value: "blocked" },
];

const parserPrimaryOptions = [
  { label: "ROME", value: "rome" },
  { label: "Feedparser Worker", value: "feedparser" },
  { label: "旧 DOM 应急", value: "legacy-dom" },
];

const parserOptionalOptions = computed(() => [
  { label: "不启用", value: "none" },
  ...parserPrimaryOptions.map((option) => ({
    ...option,
    disabled: option.value === props.hotspotParserPolicyForm.primaryEngine,
  })),
]);

const platformColumns: AppDataTableColumn[] = [
  { key: "platform", title: "平台", minWidth: 190 },
  { key: "sources", title: "渠道数", width: 132 },
  { key: "collection", title: "采集状态", minWidth: 190 },
  { key: "volume", title: "数据量", minWidth: 150 },
  { key: "quality", title: "数据质量", minWidth: 180 },
  { key: "heat", title: "热度能力", minWidth: 150 },
  { key: "risk", title: "异常风险", minWidth: 170 },
  { key: "actions", title: "操作", width: 110 },
];

const channelColumns: AppDataTableColumn[] = [
  { key: "source", title: "渠道", minWidth: 210 },
  { key: "status", title: "状态", width: 110 },
  { key: "adapter", title: "适配器", width: 130 },
  { key: "parser", title: "Feed 解析", minWidth: 220 },
  { key: "interval", title: "刷新决策", minWidth: 210 },
  { key: "freshness", title: "数据新鲜度", minWidth: 190 },
  { key: "activation", title: "激活/介入", minWidth: 190 },
  { key: "evidence", title: "失败证据", minWidth: 170 },
  { key: "topn", title: "TopN/权重", width: 120 },
  { key: "collectable", title: "合规采集", minWidth: 150 },
  { key: "lastRun", title: "最近运行", minWidth: 180 },
  { key: "actions", title: "操作", minWidth: 340 },
];

const itemColumns: AppDataTableColumn[] = [
  { key: "title", title: "热点", minWidth: 260 },
  { key: "rank", title: "排名", width: 90 },
  { key: "heat", title: "热度", minWidth: 170 },
  { key: "published", title: "发布时间", width: 170 },
  { key: "seen", title: "出现时间", width: 170 },
  { key: "source", title: "来源", minWidth: 180 },
];

const runColumns: AppDataTableColumn[] = [
  { key: "run", title: "采集记录", minWidth: 220 },
  { key: "status", title: "状态", width: 100 },
  { key: "counts", title: "数量", minWidth: 150 },
  { key: "time", title: "时间", minWidth: 190 },
  { key: "latency", title: "耗时", width: 100 },
  { key: "error", title: "错误", minWidth: 220 },
];

const riskColumns: AppDataTableColumn[] = [
  { key: "source", title: "来源", minWidth: 180 },
  { key: "level", title: "等级", width: 90 },
  { key: "status", title: "状态", width: 100 },
  { key: "stage", title: "阶段", minWidth: 150 },
  { key: "message", title: "错误和下一步", minWidth: 260 },
  { key: "updated", title: "更新时间", width: 160 },
  { key: "actions", title: "操作", minWidth: 250 },
];

const configProfileColumns: AppDataTableColumn[] = [
  { key: "type", title: "配置类型", minWidth: 150 },
  { key: "version", title: "版本", minWidth: 190 },
  { key: "status", title: "状态", width: 100 },
  { key: "summary", title: "摘要", minWidth: 260 },
  { key: "time", title: "时间", minWidth: 170 },
  { key: "actions", title: "操作", minWidth: 260 },
];

const configTypeOptions = [
  { label: "热度算法", value: "heat" },
  { label: "聚合去重", value: "dedup" },
  { label: "行业分类", value: "industry" },
  { label: "采集节奏", value: "collection" },
  { label: "数据保留", value: "retention" },
  { label: "质量规则", value: "quality" },
];

const activePage = computed(() => {
  if (
    route.name === "AdminInspirationNewsPlatformDetail" ||
    route.path.startsWith("/admin/inspiration/news/platforms/") ||
    route.params["platformKey"]
  ) {
    return "platformDetail";
  }
  return "news";
});

const activeNewsTab = computed<NewsAdminTab>(() =>
  String(route.query?.["tab"] || "") === "config" ? "config" : "platforms"
);
const newsPlatforms = computed(() => props.state.inspirationNewsPlatforms || []);

const platformRows = computed<Record<string, unknown>[]>(() =>
  newsPlatforms.value.map((item) => item as Record<string, unknown>)
);

const currentPlatformKey = computed(() => String(route.params["platformKey"] || ""));
const currentPlatform = computed(() => {
  const key = currentPlatformKey.value;
  return newsPlatforms.value.find((item) => String(item.platformKey || "") === key) || platformFromChannels(key);
});
const currentPlatformChannels = computed(() => {
  const key = currentPlatformKey.value;
  if (!key) return props.state.hotspotChannels;
  return props.state.hotspotChannels.filter((item) => String(item.platformKey || "") === key);
});
const currentPlatformChannelRows = computed<Record<string, unknown>[]>(() =>
  currentPlatformChannels.value.map((item) => item as Record<string, unknown>)
);
const currentPlatformItemRows = computed<Record<string, unknown>[]>(() =>
  (props.state.inspirationNewsPlatformItems || []).map((item) => item as Record<string, unknown>)
);
const currentPlatformRunRows = computed<Record<string, unknown>[]>(() =>
  (props.state.inspirationNewsPlatformRuns || []).map((item) => item as Record<string, unknown>)
);
const configProfileRows = computed<Record<string, unknown>[]>(() =>
  (props.state.inspirationNewsConfigProfiles || []).map((item) => item as Record<string, unknown>)
);
const inspirationNewsSettings = computed(() => props.state.inspirationNewsSettings);
const inspirationNewsSettingsSections = computed<AdminInspirationNewsSettingsSection[]>(
  () => inspirationNewsSettings.value?.sections || []
);

const platformSummary = computed(() => ({
  activeHotspotCount: newsPlatforms.value.reduce((total, item) => total + numberOf(item.activeHotspotCount), 0),
  openRiskCount: newsPlatforms.value.reduce((total, item) => total + numberOf(item.openRiskCount), 0),
  platformCount: props.state.inspirationNewsPlatformsTotal || newsPlatforms.value.length,
  channelCount: newsPlatforms.value.reduce((total, item) => total + numberOf(item.channelCount), 0),
}));

const pageTitle = computed(() => {
  if (activePage.value === "platformDetail")
    return currentPlatform.value?.platformName || currentPlatformKey.value || "平台详情";
  return "资讯选题";
});

const pageDesc = computed(() => {
  if (activePage.value === "platformDetail") return "查看该资讯平台下的渠道配置、采集数据、异常风险和治理入口。";
  if (activeNewsTab.value === "config") return "维护资讯选题的跨平台算法、聚合、分类、采集保留和质量规则。";
  return "按资讯平台汇总渠道状态、数据质量、热度能力和异常风险。";
});

function text(value: unknown, fallback = "-") {
  const result = String(value ?? "").trim();
  return result || fallback;
}

function recordValue(record: Record<string, unknown>, key: string) {
  return record[key];
}

function recordFirst(record: Record<string, unknown>, ...keys: string[]) {
  for (const key of keys) {
    const value = record[key];
    if (String(value ?? "").trim()) {
      return value;
    }
  }
  return "";
}

function numberOf(value: unknown) {
  const result = Number(value || 0);
  return Number.isFinite(result) ? result : 0;
}

function formatTime(value: unknown) {
  const raw = String(value || "").trim();
  if (!raw) return "-";
  return raw
    .replace("T", " ")
    .replace(/\.\d+Z?$/, "")
    .slice(0, 19);
}

function percent(value: unknown) {
  const result = Number(value || 0);
  if (!Number.isFinite(result)) return "0%";
  return `${Math.max(0, Math.min(100, Math.round(result)))}%`;
}

function durationText(value: unknown) {
  const seconds = Math.max(0, Math.round(Number(value || 0)));
  if (!Number.isFinite(seconds)) return "-";
  if (seconds < 60) return `${seconds} 秒`;
  if (seconds < 3600) return `${Math.round(seconds / 60)} 分钟`;
  if (seconds < 86400) return `${Math.round(seconds / 3600)} 小时`;
  return `${Math.round(seconds / 86400)} 天`;
}

function bytesText(value: unknown) {
  const bytes = Math.max(0, Number(value || 0));
  if (!Number.isFinite(bytes)) return "-";
  if (bytes < 1024) return `${Math.round(bytes)} B`;
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} KB`;
  return `${(bytes / 1024 / 1024).toFixed(1)} MB`;
}

function hotspotChannelRecord(record: Record<string, unknown>) {
  return record as AdminHotspotChannel;
}

function parserEngineLabel(engine: unknown) {
  const labels: Record<string, string> = {
    feedparser: "Feedparser",
    "legacy-dom": "旧 DOM",
    none: "关闭",
    rome: "ROME",
  };
  return labels[String(engine || "")] || text(engine);
}

function parserResultColor(record: Record<string, unknown>) {
  if (recordValue(record, "parserRollbackRecommended")) return "orange";
  if (recordValue(record, "parserCandidateReady")) return "green";
  if (recordValue(record, "parserFallbackSucceeded")) return "blue";
  return "";
}

function parserResultLabel(record: Record<string, unknown>) {
  if (recordValue(record, "parserRollbackRecommended")) return "建议回退";
  if (recordValue(record, "parserCandidateReady")) return "候选可切换";
  if (recordValue(record, "parserFallbackSucceeded")) return "回退成功";
  if (recordValue(record, "parserSelectedEngine")) return "最近已解析";
  return "暂无诊断";
}

function parserRuntimeStatusLabel(status: unknown) {
  const labels: Record<string, string> = {
    available: "配置可用",
    disabled: "未启用",
    misconfigured: "配置不完整",
  };
  return labels[String(status || "")] || text(status);
}

function refreshReasonLabel(reason: unknown) {
  const labels: Record<string, string> = {
    content_changed_accelerate: "内容变化加速",
    failure_backoff: "失败退避",
    hysteresis_hold: "滞回保持",
    manual_intervention_required: "等待人工介入",
    not_modified_backoff: "304 放慢",
    server_cache_hint: "上游缓存提示",
    unchanged_backoff: "连续未变化放慢",
    upstream_retry_after: "Retry-After",
  };
  return labels[String(reason || "")] || text(reason);
}

function stalenessLabel(status: unknown) {
  const labels: Record<string, string> = {
    critical: "严重陈旧",
    fresh: "新鲜",
    no_data: "暂无数据",
    stale: "已陈旧",
  };
  return labels[String(status || "")] || text(status);
}

function stalenessColor(status: unknown) {
  const value = String(status || "");
  if (value === "fresh") return "green";
  if (value === "no_data") return "blue";
  if (value === "stale") return "orange";
  if (value === "critical") return "red";
  return "";
}

function activationLabel(status: unknown) {
  const labels: Record<string, string> = {
    canceled: "已取消",
    failed: "激活失败",
    not_applicable: "不适用",
    ready: "已激活",
    running: "激活中",
    waiting_activation: "等待激活",
  };
  return labels[String(status || "")] || text(status);
}

function activationColor(status: unknown) {
  const value = String(status || "");
  if (value === "ready") return "green";
  if (value === "running") return "blue";
  if (value === "failed") return "red";
  if (value === "waiting_activation") return "orange";
  return "";
}

function prettyJson(value: unknown) {
  const raw = String(value || "{}").trim() || "{}";
  try {
    return JSON.stringify(JSON.parse(raw), null, 2);
  } catch {
    return raw;
  }
}

function handleFailureReplayModalOpen(open: boolean) {
  if (!open) emit("close-hotspot-failure-replay");
}

function handleParserPolicyModalOpen(open: boolean) {
  if (!open) emit("close-hotspot-parser-policy");
}

function platformFromChannels(platformKey: string): AdminInspirationNewsPlatform | null {
  const channel = props.state.hotspotChannels.find((item) => String(item.platformKey || "") === platformKey);
  if (!channel) return null;
  return {
    channelCount: props.state.hotspotChannelsTotal || currentPlatformChannels.value.length,
    platformKey,
    platformName: channel.platformName || platformKey,
    region: channel.region,
    language: channel.language,
  };
}

function collectionStatusLabel(status: unknown) {
  const labels: Record<string, string> = {
    disabled: "已停用",
    failed: "失败",
    no_data: "无数据",
    normal: "正常",
    partial_failed: "部分失败",
    restricted: "受限",
    risk: "有风险",
  };
  return labels[String(status || "")] || text(status);
}

function collectionStatusColor(status: unknown) {
  const value = String(status || "");
  if (value === "normal") return "green";
  if (value === "no_data") return "blue";
  if (["failed", "partial_failed", "restricted", "risk"].includes(value)) return "orange";
  return "";
}

function riskLevelColor(level: unknown) {
  const value = String(level || "");
  if (value === "low") return "green";
  if (value === "medium") return "orange";
  if (value === "high" || value === "blocked") return "orange";
  if (value === "none") return "green";
  return "";
}

function riskStatusLabel(status: unknown) {
  const labels: Record<string, string> = {
    abandoned: "已放弃",
    deferred: "后置攻关",
    open: "待处理",
    probing: "验证中",
    solved: "已解决",
  };
  return labels[String(status || "")] || text(status);
}

function riskStatusColor(status: unknown) {
  const value = String(status || "");
  if (value === "open") return "orange";
  if (value === "probing") return "blue";
  if (value === "deferred") return "default";
  if (value === "solved") return "green";
  if (value === "abandoned") return "default";
  return "";
}

function settingsStatusLabel(status: unknown) {
  const value = String(status || "");
  if (value === "published") return "当前生效";
  if (value === "draft") return "草稿";
  if (value === "archived") return "已归档";
  return text(status);
}

function settingsStatusColor(status: unknown) {
  const value = String(status || "");
  if (value === "published") return "green";
  if (value === "draft") return "orange";
  if (value === "archived") return "default";
  return "";
}

function configTypeLabel(type: unknown) {
  const value = String(type || "");
  return configTypeOptions.find((item) => item.value === value)?.label || text(type);
}

function configProfileId(profile: Record<string, unknown>) {
  return String(recordValue(profile, "profileId") || "");
}

function configImpactPreviewText() {
  const raw = props.state.inspirationNewsConfigImpactPreview?.impactPreviewJson;
  if (!raw) return "";
  try {
    return JSON.stringify(JSON.parse(raw), null, 2);
  } catch {
    return String(raw);
  }
}

function actionResultText(value: unknown) {
  const record = value as Record<string, unknown> | null | undefined;
  if (!record) return "";
  const parts = [
    record["message"],
    record["commandId"] ? `Command #${record["commandId"]}` : "",
    record["jobId"] ? `Job #${record["jobId"]}` : "",
    record["submittedCount"] !== undefined ? `提交 ${record["submittedCount"]}` : "",
    record["skippedCount"] !== undefined ? `跳过 ${record["skippedCount"]}` : "",
  ]
    .map((item) => String(item || "").trim())
    .filter(Boolean);
  return parts.join("，");
}

function settingsEntryRows(entries: AdminInspirationNewsSettingsEntry[] | undefined) {
  return entries || [];
}

function goPlatformDetail(platformKey: unknown) {
  const key = String(platformKey || "");
  if (!key) return;
  emit("load-inspiration-news-platform-detail", key);
  router?.push({ name: "AdminInspirationNewsPlatformDetail", params: { platformKey: key } });
}

function goPlatforms() {
  platformDetailTab.value = "overview";
  router?.push({ name: "AdminInspirationNews", query: { tab: "platforms" } });
}

function switchNewsTab(tab: unknown) {
  const value = String(tab || "") === "config" ? "config" : "platforms";
  router?.push({
    name: "AdminInspirationNews",
    query: value === "config" ? { tab: "config" } : { tab: "platforms" },
  });
}

function switchPlatformDetailTab(tab: unknown) {
  const value = String(tab || "overview");
  platformDetailTab.value = platformDetailTabOptions.some((item) => item.value === value)
    ? (value as PlatformDetailTab)
    : "overview";
}

function handleConfigDraftModalOpen(open: boolean) {
  if (!open) {
    emit("close-inspiration-news-config-draft");
  }
}
</script>

<template>
  <div class="admin-inspiration-page" :aria-busy="state.loading">
    <AppAlert v-if="state.error" type="error" show-icon :message="state.error" />

    <header class="admin-page-head">
      <div>
        <h1>{{ pageTitle }}</h1>
        <p>{{ pageDesc }}</p>
      </div>
      <div class="admin-page-actions">
        <AppButton v-if="activePage === 'platformDetail'" @click="goPlatforms">返回资讯平台</AppButton>
        <AppButton
          v-if="activePage === 'news' && activeNewsTab === 'platforms'"
          :loading="state.inspirationNewsPlatformsLoading"
          @click="emit('reload-inspiration-news-platforms')"
        >
          刷新数据
        </AppButton>
      </div>
    </header>

    <nav v-if="activePage === 'news'" class="admin-page-tabs" aria-label="资讯选题管理">
      <AppSegmented :options="newsAdminTabOptions" :value="activeNewsTab" @update:value="switchNewsTab" />
    </nav>

    <section v-if="activePage === 'news' && activeNewsTab === 'platforms'" class="admin-stack">
      <div class="admin-summary-strip" aria-label="资讯平台汇总">
        <span
          >平台 <strong>{{ platformSummary.platformCount }}</strong></span
        >
        <span
          >渠道 <strong>{{ platformSummary.channelCount }}</strong></span
        >
        <span
          >有效热点 <strong>{{ platformSummary.activeHotspotCount }}</strong></span
        >
        <span
          >开放风险 <strong>{{ platformSummary.openRiskCount }}</strong></span
        >
      </div>

      <section class="admin-panel">
        <div class="admin-panel-head">
          <div>
            <strong>资讯平台</strong>
            <span>一个平台聚合多个渠道。搜索和筛选只读取系统已有数据，不触发外部采集。</span>
          </div>
        </div>

        <div class="admin-filter-bar">
          <AppInput
            :value="inspirationNewsPlatformFilters.keyword"
            class="admin-search"
            placeholder="搜索平台、platformKey、渠道、channelKey"
            @update:value="emit('update-inspiration-news-platform-filter', 'keyword', $event)"
          />
          <AppSelect
            class="admin-select"
            :value="inspirationNewsPlatformFilters.region"
            :options="regionOptions"
            @update:value="emit('update-inspiration-news-platform-filter', 'region', $event)"
          />
          <AppSelect
            class="admin-select-wide"
            :value="inspirationNewsPlatformFilters.contentType"
            :options="contentTypeOptions"
            @update:value="emit('update-inspiration-news-platform-filter', 'contentType', $event)"
          />
          <AppSelect
            class="admin-select"
            :value="inspirationNewsPlatformFilters.status"
            :options="platformStatusOptions"
            @update:value="emit('update-inspiration-news-platform-filter', 'status', $event)"
          />
          <AppSelect
            class="admin-select-wide"
            :value="inspirationNewsPlatformFilters.collectionStatus"
            :options="collectionStatusOptions"
            @update:value="emit('update-inspiration-news-platform-filter', 'collectionStatus', $event)"
          />
          <AppSelect
            class="admin-select-wide"
            :value="inspirationNewsPlatformFilters.collectMode"
            :options="adapterOptions"
            @update:value="emit('update-inspiration-news-platform-filter', 'collectMode', $event)"
          />
          <AppButton
            :loading="state.inspirationNewsPlatformsLoading"
            @click="emit('reload-inspiration-news-platforms')"
          >
            查询
          </AppButton>
        </div>

        <AppAlert
          v-if="state.inspirationNewsPlatformsError"
          type="error"
          show-icon
          :message="state.inspirationNewsPlatformsError"
        />
        <AppDataTable
          :columns="platformColumns"
          empty-text="暂无资讯平台"
          :loading="state.inspirationNewsPlatformsLoading"
          :rows="platformRows"
          row-key="platformKey"
          :min-width="1260"
        >
          <template #cell-platform="{ record }">
            <div class="admin-main-cell">
              <strong>{{ text(recordValue(record, "platformName") || recordValue(record, "platformKey")) }}</strong>
              <span
                >{{ text(recordValue(record, "platformKey")) }} / {{ text(recordValue(record, "region")) }} /
                {{ text(recordValue(record, "language")) }}</span
              >
            </div>
          </template>
          <template #cell-sources="{ record }">
            <div class="admin-main-cell">
              <strong>{{ numberOf(recordValue(record, "channelCount")) }}</strong>
              <span
                >活跃 {{ numberOf(recordValue(record, "activeChannelCount")) }}，暂停
                {{ numberOf(recordValue(record, "pausedChannelCount")) }}</span
              >
              <span
                >受限 {{ numberOf(recordValue(record, "restrictedChannelCount")) }}，需授权
                {{ numberOf(recordValue(record, "authRequiredChannelCount")) }}</span
              >
            </div>
          </template>
          <template #cell-collection="{ record }">
            <div class="admin-main-cell">
              <AppTag :color="collectionStatusColor(recordValue(record, 'collectionStatus'))">
                {{ collectionStatusLabel(recordValue(record, "collectionStatus")) }}
              </AppTag>
              <span
                >最近
                {{
                  formatTime(recordValue(record, "lastRunFinishedTime") || recordValue(record, "lastRunStartedTime"))
                }}</span
              >
              <span>下次 {{ formatTime(recordValue(record, "nextCollectTime")) }}</span>
            </div>
          </template>
          <template #cell-volume="{ record }">
            <div class="admin-main-cell">
              <strong
                >{{ numberOf(recordValue(record, "fetchedCount24h")) }} /
                {{ numberOf(recordValue(record, "insertedCount24h")) }}</strong
              >
              <span>24h 抓取 / 新增，更新 {{ numberOf(recordValue(record, "updatedCount24h")) }}</span>
              <span>有效热点 {{ numberOf(recordValue(record, "activeHotspotCount")) }}</span>
            </div>
          </template>
          <template #cell-quality="{ record }">
            <div class="admin-main-cell">
              <strong
                >{{ text(recordValue(record, "qualityLevel")) }} /
                {{ text(recordValue(record, "qualityScore")) }}</strong
              >
              <span
                >封面 {{ percent(recordValue(record, "coverCoverageRate")) }}，时间
                {{ percent(recordValue(record, "publishedAtCoverageRate")) }}</span
              >
              <span>热度证据 {{ percent(recordValue(record, "heatEvidenceCoverageRate")) }}</span>
            </div>
          </template>
          <template #cell-heat="{ record }">
            <div class="admin-main-cell">
              <strong>{{ recordValue(record, "hasRankEvidence") ? "有排名" : "无排名" }}</strong>
              <span>{{ recordValue(record, "hasMetricEvidence") ? "有来源指标" : "无来源指标" }}</span>
              <span>{{ text(recordValue(record, "heatVersion"), "未计算") }}</span>
            </div>
          </template>
          <template #cell-risk="{ record }">
            <div class="admin-main-cell">
              <AppTag
                :color="
                  numberOf(recordValue(record, 'openRiskCount')) > 0
                    ? riskLevelColor(recordValue(record, 'highestRiskLevel'))
                    : 'green'
                "
              >
                {{ numberOf(recordValue(record, "openRiskCount")) }} 个风险
              </AppTag>
              <span>{{ text(recordValue(record, "latestErrorCode") || recordValue(record, "highestRiskLevel")) }}</span>
              <span>{{ text(recordValue(record, "latestErrorMessage")) }}</span>
            </div>
          </template>
          <template #cell-actions="{ record }">
            <div class="admin-row-actions">
              <AppButton size="small" @click="goPlatformDetail(recordValue(record, 'platformKey'))">详情</AppButton>
            </div>
          </template>
        </AppDataTable>
        <AppPagination
          :limit="state.inspirationNewsPlatformsLimit"
          :loading="state.inspirationNewsPlatformsLoading"
          :offset="state.inspirationNewsPlatformsOffset"
          :total="state.inspirationNewsPlatformsTotal"
          @change="emit('reload-inspiration-news-platforms', $event)"
        />
      </section>
    </section>

    <section v-else-if="activePage === 'platformDetail'" class="admin-stack">
      <section class="admin-panel">
        <div class="admin-panel-head">
          <div>
            <strong>{{ currentPlatform?.platformName || currentPlatformKey }}</strong>
            <span>{{ currentPlatformKey }}</span>
          </div>
          <div class="admin-page-actions">
            <AppTag>渠道 {{ currentPlatform?.channelCount || currentPlatformChannels.length }}</AppTag>
            <AppTag>有效热点 {{ currentPlatform?.activeHotspotCount || 0 }}</AppTag>
            <AppTag :color="numberOf(currentPlatform?.openRiskCount) > 0 ? 'orange' : 'green'">
              风险 {{ currentPlatform?.openRiskCount || 0 }}
            </AppTag>
          </div>
        </div>
        <AppSegmented
          :options="platformDetailTabOptions"
          :value="platformDetailTab"
          @update:value="switchPlatformDetailTab"
        />
      </section>

      <section v-if="platformDetailTab === 'overview'" class="admin-panel">
        <div class="admin-panel-head">
          <div>
            <strong>平台概览</strong>
            <span>用于判断平台整体是否能采、采得是否稳定、前台展示证据是否完整。</span>
          </div>
        </div>
        <div class="admin-description-grid">
          <dl>
            <dt>区域 / 语言</dt>
            <dd>{{ text(currentPlatform?.region) }} / {{ text(currentPlatform?.language) }}</dd>
            <dt>资讯来源类型</dt>
            <dd>{{ text(currentPlatform?.contentType) }}</dd>
            <dt>默认行业</dt>
            <dd>{{ text(currentPlatform?.defaultIndustry) }}</dd>
            <dt>适配方式</dt>
            <dd>{{ (currentPlatform?.collectModes || []).join(", ") || "-" }}</dd>
          </dl>
          <dl>
            <dt>最近采集</dt>
            <dd>{{ formatTime(currentPlatform?.lastRunFinishedTime || currentPlatform?.lastRunStartedTime) }}</dd>
            <dt>下次可采集</dt>
            <dd>{{ formatTime(currentPlatform?.nextCollectTime) }}</dd>
            <dt>采集状态</dt>
            <dd>{{ collectionStatusLabel(currentPlatform?.collectionStatus) }}</dd>
            <dt>最近错误</dt>
            <dd>{{ text(currentPlatform?.latestErrorMessage || currentPlatform?.latestErrorCode) }}</dd>
          </dl>
          <dl>
            <dt>封面覆盖率</dt>
            <dd>{{ percent(currentPlatform?.coverCoverageRate) }}</dd>
            <dt>发布时间覆盖率</dt>
            <dd>{{ percent(currentPlatform?.publishedAtCoverageRate) }}</dd>
            <dt>热度证据覆盖率</dt>
            <dd>{{ percent(currentPlatform?.heatEvidenceCoverageRate) }}</dd>
            <dt>质量评分</dt>
            <dd>{{ text(currentPlatform?.qualityLevel) }} / {{ text(currentPlatform?.qualityScore) }}</dd>
          </dl>
        </div>
      </section>

      <section v-else-if="platformDetailTab === 'sources'" class="admin-panel">
        <div class="admin-panel-head">
          <div>
            <strong>渠道配置</strong>
            <span>渠道拥有独立采集间隔、适配器、状态和合规标记。</span>
          </div>
        </div>
        <AppAlert v-if="state.hotspotChannelsError" type="error" show-icon :message="state.hotspotChannelsError" />
        <AppDataTable
          :columns="channelColumns"
          empty-text="暂无平台渠道"
          :loading="state.hotspotChannelsLoading"
          :rows="currentPlatformChannelRows"
          row-key="channelKey"
          :min-width="2240"
        >
          <template #cell-source="{ record }">
            <div class="admin-main-cell">
              <strong>{{ text(recordFirst(record, "channelName", "channelKey")) }}</strong>
              <span>{{ text(recordValue(record, "channelKey")) }}</span>
              <span>{{ text(recordValue(record, "homeUrl")) }}</span>
            </div>
          </template>
          <template #cell-status="{ record }">
            <AppTag :color="hotspotChannelStatusColor(recordValue(record, 'status'))">
              {{ hotspotChannelStatusLabel(recordValue(record, "status")) }}
            </AppTag>
          </template>
          <template #cell-adapter="{ record }">
            <div class="admin-main-cell">
              <strong>{{ text(recordValue(record, "collectMode")) }}</strong>
              <span>{{ text(recordValue(record, "contentType")) }}</span>
            </div>
          </template>
          <template #cell-parser="{ record }">
            <div class="admin-main-cell">
              <strong>
                {{ parserEngineLabel(recordValue(record, "parserPrimaryEngine")) }}
                <span v-if="recordValue(record, 'parserSelectedEngine')">
                  → {{ parserEngineLabel(recordValue(record, "parserSelectedEngine")) }}
                </span>
              </strong>
              <span>
                回退 {{ parserEngineLabel(recordValue(record, "parserFallbackEngine")) }} / 影子
                {{ parserEngineLabel(recordValue(record, "parserShadowEngine")) }}
              </span>
              <AppTag :color="parserResultColor(record)">
                {{ parserResultLabel(record) }}
              </AppTag>
            </div>
          </template>
          <template #cell-interval="{ record }">
            <div class="admin-main-cell">
              <strong>{{ durationText(recordValue(record, "effectiveRefreshIntervalSeconds")) }}</strong>
              <span>{{ refreshReasonLabel(recordValue(record, "refreshReasonCode")) }}</span>
              <span>下次 {{ formatTime(recordValue(record, "nextCollectTime")) }}</span>
            </div>
          </template>
          <template #cell-freshness="{ record }">
            <div class="admin-main-cell">
              <AppTag :color="stalenessColor(recordValue(record, 'dataStalenessStatus'))">
                {{ stalenessLabel(recordValue(record, "dataStalenessStatus")) }}
              </AppTag>
              <span>已过 {{ durationText(recordValue(record, "dataStalenessSeconds")) }}</span>
              <span>最近可用 {{ formatTime(recordValue(record, "dataFreshnessTime")) }}</span>
            </div>
          </template>
          <template #cell-activation="{ record }">
            <div class="admin-main-cell">
              <AppTag :color="activationColor(recordValue(record, 'activationStatus'))">
                {{ activationLabel(recordValue(record, "activationStatus")) }}
              </AppTag>
              <span v-if="recordValue(record, 'manualRequired')">需要人工介入</span>
              <span>{{ text(recordValue(record, "manualRequiredReason")) }}</span>
            </div>
          </template>
          <template #cell-evidence="{ record }">
            <div class="admin-main-cell">
              <AppTag :color="recordValue(record, 'failureEvidenceAvailable') ? 'orange' : ''">
                {{ recordValue(record, "failureEvidenceAvailable") ? "可回放" : "无证据" }}
              </AppTag>
              <span v-if="recordValue(record, 'failureEvidenceAvailable')">
                {{ text(recordValue(record, "failureEvidenceContentType")) }}
                / {{ bytesText(recordValue(record, "failureEvidenceSizeBytes")) }}
              </span>
              <span v-if="recordValue(record, 'failureEvidenceAvailable')">
                到期 {{ formatTime(recordValue(record, "failureEvidenceExpiresTime")) }}
              </span>
            </div>
          </template>
          <template #cell-topn="{ record }">
            <div class="admin-main-cell">
              <strong>{{ numberOf(recordValue(record, "sourceTopN")) || 30 }}</strong>
              <span>权重 {{ numberOf(recordValue(record, "manualWeight")) || 100 }}</span>
            </div>
          </template>
          <template #cell-collectable="{ record }">
            <div class="admin-main-cell">
              <AppTag :color="recordValue(record, 'collectable') ? 'green' : 'orange'">
                {{ recordValue(record, "collectable") ? "可采" : "后置" }}
              </AppTag>
              <span>{{ text(recordValue(record, "collectBlockReason")) }}</span>
            </div>
          </template>
          <template #cell-lastRun="{ record }">
            <div class="admin-main-cell">
              <AppTag :color="hotspotChannelHealthColor(recordValue(record, 'healthStatus'))">
                {{ hotspotChannelHealthLabel(recordValue(record, "healthStatus")) }}
              </AppTag>
              <span
                >{{ text(recordValue(record, "lastRunStatus")) }} /
                {{ formatTime(recordValue(record, "lastRunFinishedTime")) }}</span
              >
              <span
                >{{ numberOf(recordValue(record, "lastFetchedCount")) }} /
                {{ numberOf(recordValue(record, "lastInsertedCount")) }} 抓取/入库</span
              >
            </div>
          </template>
          <template #cell-actions="{ record }">
            <div class="admin-row-actions">
              <AppButton
                size="small"
                :disabled="String(recordValue(record, 'collectMode') || '') !== 'rss'"
                @click="emit('open-hotspot-parser-policy', hotspotChannelRecord(record))"
              >
                <Settings2 :size="14" aria-hidden="true" />
                解析策略
              </AppButton>
              <AppButton
                size="small"
                :disabled="!recordValue(record, 'recoveryAvailable')"
                :loading="state.hotspotChannelRecoveringKey === String(recordValue(record, 'channelKey') || '')"
                @click="emit('recover-hotspot-channel', hotspotChannelRecord(record))"
              >
                <RefreshCw :size="14" aria-hidden="true" />
                重新采集
              </AppButton>
              <AppButton
                size="small"
                :disabled="!recordValue(record, 'failureEvidenceAvailable')"
                :loading="
                  state.hotspotFailureReplayLoadingRecordId === String(recordValue(record, 'lastCollectRecordId') || '')
                "
                @click="emit('replay-hotspot-failure', hotspotChannelRecord(record))"
              >
                <FlaskConical :size="14" aria-hidden="true" />
                离线回放
              </AppButton>
            </div>
          </template>
        </AppDataTable>
      </section>

      <section v-else-if="platformDetailTab === 'items'" class="admin-panel">
        <div class="admin-panel-head">
          <div>
            <strong>热点数据</strong>
            <span>展示该平台已入库的来源命中数据，底层来源事实不因前台聚合而删除。</span>
          </div>
          <div class="admin-page-actions">
            <AppButton
              :loading="state.inspirationNewsPlatformItemsLoading"
              @click="emit('reload-inspiration-news-platform-items', currentPlatformKey)"
            >
              刷新数据
            </AppButton>
          </div>
        </div>
        <AppAlert
          v-if="state.inspirationNewsPlatformItemsError"
          type="error"
          show-icon
          :message="state.inspirationNewsPlatformItemsError"
        />
        <AppDataTable
          :columns="itemColumns"
          empty-text="暂无热点数据"
          :loading="state.inspirationNewsPlatformItemsLoading"
          :rows="currentPlatformItemRows"
          row-key="channelItemId"
          :min-width="1120"
        >
          <template #cell-title="{ record }">
            <div class="admin-main-cell">
              <strong>{{ text(recordValue(record, "title")) }}</strong>
              <span>{{ text(recordValue(record, "author")) }}</span>
              <a
                v-if="recordValue(record, 'sourceUrl')"
                :href="String(recordValue(record, 'sourceUrl'))"
                target="_blank"
                rel="noreferrer"
              >
                原文链接
              </a>
            </div>
          </template>
          <template #cell-rank="{ record }"> #{{ text(recordValue(record, "latestRank")) }} </template>
          <template #cell-heat="{ record }">
            <div class="admin-main-cell">
              <strong>{{ text(recordValue(record, "heatScore"), "未计算") }}</strong>
              <span>{{
                text(recordValue(record, "latestRawHotText") || recordValue(record, "latestRawHotValue"))
              }}</span>
              <span>{{ text(recordValue(record, "heatVersion")) }}</span>
            </div>
          </template>
          <template #cell-published="{ record }">
            {{ formatTime(recordValue(record, "publishedTime") || recordValue(record, "publishedAt")) }}
          </template>
          <template #cell-seen="{ record }">
            <div class="admin-main-cell">
              <span>首次 {{ formatTime(recordValue(record, "firstSeenTime")) }}</span>
              <span>最近 {{ formatTime(recordValue(record, "lastSeenTime")) }}</span>
            </div>
          </template>
          <template #cell-source="{ record }">
            <div class="admin-main-cell">
              <strong>{{ text(recordValue(record, "channelKey")) }}</strong>
              <span>{{ text(recordValue(record, "metricType")) }} {{ text(recordValue(record, "metricUnit")) }}</span>
            </div>
          </template>
        </AppDataTable>
        <AppPagination
          :limit="state.inspirationNewsPlatformItemsLimit"
          :loading="state.inspirationNewsPlatformItemsLoading"
          :offset="state.inspirationNewsPlatformItemsOffset"
          :total="state.inspirationNewsPlatformItemsTotal"
          @change="emit('reload-inspiration-news-platform-items', currentPlatformKey, $event)"
        />
      </section>

      <section v-else-if="platformDetailTab === 'runs'" class="admin-panel">
        <div class="admin-panel-head">
          <div>
            <strong>采集记录</strong>
            <span>展示该平台各来源的采集运行摘要，用于排查失败、空结果和耗时异常。</span>
          </div>
          <div class="admin-page-actions">
            <AppButton
              :loading="state.inspirationNewsPlatformRunsLoading"
              @click="emit('reload-inspiration-news-platform-runs', currentPlatformKey)"
            >
              刷新数据
            </AppButton>
          </div>
        </div>
        <AppAlert
          v-if="state.inspirationNewsPlatformRunsError"
          type="error"
          show-icon
          :message="state.inspirationNewsPlatformRunsError"
        />
        <AppDataTable
          :columns="runColumns"
          empty-text="暂无采集记录"
          :loading="state.inspirationNewsPlatformRunsLoading"
          :rows="currentPlatformRunRows"
          row-key="runId"
          :min-width="1120"
        >
          <template #cell-run="{ record }">
            <div class="admin-main-cell">
              <strong>{{ text(recordValue(record, "channelKey")) }}</strong>
              <span>{{ text(recordValue(record, "triggerType")) }} / {{ text(recordValue(record, "batchId")) }}</span>
            </div>
          </template>
          <template #cell-status="{ record }">
            <AppTag :color="String(recordValue(record, 'status')) === 'success' ? 'green' : 'orange'">
              {{ text(recordValue(record, "status")) }}
            </AppTag>
          </template>
          <template #cell-counts="{ record }">
            <div class="admin-main-cell">
              <strong
                >{{ numberOf(recordValue(record, "fetchedCount")) }} /
                {{ numberOf(recordValue(record, "insertedCount")) }}</strong
              >
              <span
                >更新 {{ numberOf(recordValue(record, "updatedCount")) }}，失败
                {{ numberOf(recordValue(record, "failedCount")) }}</span
              >
            </div>
          </template>
          <template #cell-time="{ record }">
            <div class="admin-main-cell">
              <span>开始 {{ formatTime(recordValue(record, "startedTime")) }}</span>
              <span>结束 {{ formatTime(recordValue(record, "finishedTime")) }}</span>
            </div>
          </template>
          <template #cell-latency="{ record }"> {{ numberOf(recordValue(record, "latencyMillis")) }}ms </template>
          <template #cell-error="{ record }">
            <div class="admin-main-cell">
              <strong>{{ text(recordValue(record, "errorCode")) }}</strong>
              <span>{{ text(recordValue(record, "errorMessage")) }}</span>
            </div>
          </template>
        </AppDataTable>
        <AppPagination
          :limit="state.inspirationNewsPlatformRunsLimit"
          :loading="state.inspirationNewsPlatformRunsLoading"
          :offset="state.inspirationNewsPlatformRunsOffset"
          :total="state.inspirationNewsPlatformRunsTotal"
          @change="emit('reload-inspiration-news-platform-runs', currentPlatformKey, $event)"
        />
      </section>

      <section v-else-if="platformDetailTab === 'governance'" class="admin-panel">
        <div class="admin-panel-head">
          <div>
            <strong>数据治理</strong>
            <span>修正资讯选题展示层结果，不删除底层来源事实；所有写动作进入受控后台接口。</span>
          </div>
        </div>
        <div class="admin-governance-grid">
          <section class="admin-governance-block">
            <h3>行业修正</h3>
            <div class="admin-form-grid admin-form-grid--compact">
              <AppFormItem label="热点 ID">
                <AppInput
                  :value="hotspotIndustryCorrectionForm.itemId"
                  placeholder="itemId"
                  @update:value="emit('update-hotspot-industry-correction-field', 'itemId', $event)"
                />
              </AppFormItem>
              <AppFormItem label="行业 key">
                <AppInput
                  :value="hotspotIndustryCorrectionForm.industryKeysText"
                  placeholder="ai, tech"
                  @update:value="emit('update-hotspot-industry-correction-field', 'industryKeysText', $event)"
                />
              </AppFormItem>
            </div>
            <AppButton
              size="small"
              type="primary"
              :loading="state.hotspotIndustryCorrectionSaving"
              @click="emit('correct-hotspot-item-industries')"
            >
              保存行业修正
            </AppButton>
            <span v-if="state.hotspotIndustryCorrectionResult">{{
              actionResultText(state.hotspotIndustryCorrectionResult)
            }}</span>
          </section>
        </div>
      </section>
    </section>

    <section v-else-if="activePage === 'news' && activeNewsTab === 'config'" class="admin-stack">
      <div class="admin-summary-strip" aria-label="资讯选题基础配置汇总">
        <span
          >配置版本 <strong>{{ inspirationNewsSettings?.activeVersion || "-" }}</strong></span
        >
        <span
          >热度算法 <strong>{{ inspirationNewsSettings?.heatVersion || "-" }}</strong></span
        >
        <span
          >公共热点保留 <strong>{{ inspirationNewsSettings?.publicHotspotRetentionDays ?? "-" }} 天</strong></span
        >
        <span
          >单渠道 TopN <strong>{{ inspirationNewsSettings?.sourceTopNDefault ?? "-" }}</strong></span
        >
      </div>

      <section class="admin-panel">
        <div class="admin-panel-head">
          <div>
            <strong>配置版本</strong>
            <span>草稿、发布、回滚和影响预览都走后台 Command；刷新只查询数据库和服务配置，不触发采集。</span>
          </div>
          <div class="admin-page-actions">
            <AppTag :color="settingsStatusColor(inspirationNewsSettings?.status)">{{
              settingsStatusLabel(inspirationNewsSettings?.status)
            }}</AppTag>
            <AppTag>已发布 {{ state.inspirationNewsConfigProfilesPublishedCount }}</AppTag>
            <AppTag>草稿 {{ state.inspirationNewsConfigProfilesDraftCount }}</AppTag>
            <AppButton size="small" @click="emit('open-inspiration-news-config-draft')"> 新建草稿 </AppButton>
            <AppButton
              size="small"
              :loading="state.inspirationNewsSettingsLoading"
              @click="emit('reload-inspiration-news-settings')"
            >
              刷新配置
            </AppButton>
          </div>
        </div>
        <AppAlert
          v-if="state.inspirationNewsSettingsError"
          type="error"
          show-icon
          :message="state.inspirationNewsSettingsError"
        />
        <AppAlert
          v-if="state.inspirationNewsConfigProfilesError"
          type="error"
          show-icon
          :message="state.inspirationNewsConfigProfilesError"
        />
        <AppDataTable
          :columns="configProfileColumns"
          empty-text="暂无配置版本"
          :loading="state.inspirationNewsConfigProfilesLoading"
          :rows="configProfileRows"
          row-key="profileId"
          :min-width="1100"
        >
          <template #cell-type="{ record }">
            <div class="admin-main-cell">
              <strong>{{ configTypeLabel(recordValue(record, "configType")) }}</strong>
              <span>{{ text(recordValue(record, "configType")) }}</span>
            </div>
          </template>
          <template #cell-version="{ record }">
            <div class="admin-main-cell">
              <strong>{{ text(recordValue(record, "configVersion")) }}</strong>
              <span>操作人 {{ text(recordValue(record, "operatorUserId")) }}</span>
            </div>
          </template>
          <template #cell-status="{ record }">
            <AppTag :color="settingsStatusColor(recordValue(record, 'status'))">{{
              settingsStatusLabel(recordValue(record, "status"))
            }}</AppTag>
          </template>
          <template #cell-summary="{ record }">
            <div class="admin-main-cell">
              <strong>{{ text(recordValue(record, "title")) }}</strong>
              <span>{{ text(recordValue(record, "summary")) }}</span>
            </div>
          </template>
          <template #cell-time="{ record }">
            <div class="admin-main-cell">
              <strong>{{
                formatTime(recordValue(record, "publishedTime") || recordValue(record, "updateTime"))
              }}</strong>
              <span v-if="recordValue(record, 'archivedTime')"
                >归档 {{ formatTime(recordValue(record, "archivedTime")) }}</span
              >
            </div>
          </template>
          <template #cell-actions="{ record }">
            <div class="admin-row-actions">
              <AppButton
                size="small"
                variant="secondary"
                @click="emit('open-inspiration-news-config-draft', record as AdminInspirationNewsConfigProfile)"
              >
                {{ recordValue(record, "status") === "draft" ? "编辑草稿" : "复制草稿" }}
              </AppButton>
              <AppButton
                v-if="recordValue(record, 'status') === 'draft'"
                size="small"
                :loading="state.inspirationNewsConfigPublishingId === configProfileId(record)"
                @click="emit('publish-inspiration-news-config-profile', record as AdminInspirationNewsConfigProfile)"
              >
                发布
              </AppButton>
              <AppButton
                v-else
                size="small"
                variant="secondary"
                :loading="state.inspirationNewsConfigRollingBackId === configProfileId(record)"
                @click="emit('rollback-inspiration-news-config-profile', record as AdminInspirationNewsConfigProfile)"
              >
                回滚
              </AppButton>
            </div>
          </template>
        </AppDataTable>
      </section>

      <section v-if="inspirationNewsSettingsSections.length" class="admin-config-grid" aria-label="资讯选题基础配置">
        <section
          v-for="section in inspirationNewsSettingsSections"
          :key="section.key || section.title"
          class="admin-panel"
        >
          <div class="admin-panel-head">
            <div>
              <strong>{{ section.title }}</strong>
              <span>{{ section.summary }}</span>
            </div>
            <AppTag :color="settingsStatusColor(section.status)">{{ section.version || "-" }}</AppTag>
          </div>
          <div class="admin-config-list">
            <span v-for="entry in settingsEntryRows(section.entries)" :key="entry.key || entry.label">
              <strong>{{ entry.label }}：{{ entry.value }}</strong>
              <em>{{ entry.description }}</em>
            </span>
          </div>
          <div v-if="section.principles?.length" class="admin-config-principles">
            <span v-for="principle in section.principles" :key="principle">{{ principle }}</span>
          </div>
        </section>
      </section>
      <AppAlert
        v-else-if="!state.inspirationNewsSettingsLoading"
        type="info"
        show-icon
        message="暂无基础配置快照"
        description="请刷新配置，或检查后端 /admin/inspiration/news/settings 接口。"
      />
    </section>

    <AppModal
      :open="state.hotspotParserPolicyOpen"
      title="Feed 解析策略"
      :description="`${hotspotParserPolicyForm.channelName || hotspotParserPolicyForm.channelKey} · 只影响后续 RSS/Feed 解析，不修改历史热点事实。`"
      size="lg"
      @update:open="handleParserPolicyModalOpen"
    >
      <AppAlert
        v-if="state.hotspotParserPolicyError"
        type="error"
        show-icon
        :message="state.hotspotParserPolicyError"
      />
      <AppForm layout="vertical">
        <section class="admin-form-section">
          <h3>渠道策略</h3>
          <div class="admin-form-grid admin-form-grid--parser">
            <AppFormItem label="主解析器">
              <AppSelect
                :value="hotspotParserPolicyForm.primaryEngine"
                :options="parserPrimaryOptions"
                @update:value="emit('update-hotspot-parser-policy-field', 'primaryEngine', $event)"
              />
            </AppFormItem>
            <AppFormItem label="失败回退">
              <AppSelect
                :value="hotspotParserPolicyForm.fallbackEngine"
                :options="parserOptionalOptions"
                @update:value="emit('update-hotspot-parser-policy-field', 'fallbackEngine', $event)"
              />
            </AppFormItem>
            <AppFormItem label="影子解析">
              <AppSelect
                :value="hotspotParserPolicyForm.shadowEngine"
                :options="parserOptionalOptions"
                @update:value="emit('update-hotspot-parser-policy-field', 'shadowEngine', $event)"
              />
            </AppFormItem>
          </div>
        </section>

        <section class="admin-form-section">
          <h3>Worker 配置</h3>
          <AppSkeleton v-if="state.hotspotParserRuntimeLoading" active :paragraph="{ rows: 2 }" />
          <AppAlert
            v-else-if="state.hotspotParserRuntimeError"
            type="warning"
            show-icon
            :message="state.hotspotParserRuntimeError"
          />
          <div v-else-if="state.hotspotParserRuntime" class="admin-summary-strip">
            <span>
              状态
              <strong>{{ parserRuntimeStatusLabel(state.hotspotParserRuntime.configurationStatus) }}</strong>
            </span>
            <span>
              并发
              <strong>{{ numberOf(state.hotspotParserRuntime.maxConcurrentRequests) }}</strong>
            </span>
            <span>
              解析超时
              <strong>{{ numberOf(state.hotspotParserRuntime.responseTimeoutMillis) }}ms</strong>
            </span>
            <span>
              每日预算
              <strong>{{ numberOf(state.hotspotParserRuntime.dailyRequestBudget) }}</strong>
            </span>
            <span>
              旧 DOM 应急
              <strong>{{ state.hotspotParserRuntime.legacyEmergencyFallbackEnabled ? "允许" : "关闭" }}</strong>
            </span>
          </div>
        </section>

        <section class="admin-form-section">
          <h3>最近解析诊断</h3>
          <div v-if="state.hotspotParserPolicyChannel?.parserSelectedEngine" class="admin-summary-strip">
            <span>
              实际引擎
              <strong>
                {{ parserEngineLabel(state.hotspotParserPolicyChannel.parserSelectedEngine) }}
                {{ text(state.hotspotParserPolicyChannel.parserSelectedEngineVersion, "") }}
              </strong>
            </span>
            <span>
              回退
              <strong>
                {{
                  state.hotspotParserPolicyChannel.parserFallbackAttempted
                    ? state.hotspotParserPolicyChannel.parserFallbackSucceeded
                      ? "成功"
                      : "失败"
                    : "未触发"
                }}
              </strong>
            </span>
            <span>
              影子差异
              <strong>
                {{ numberOf(state.hotspotParserPolicyChannel.parserShadowDifferenceCount) }}
                / 严重 {{ numberOf(state.hotspotParserPolicyChannel.parserShadowSevereDifferenceCount) }}
              </strong>
            </span>
            <span>
              候选状态
              <strong>{{ state.hotspotParserPolicyChannel.parserCandidateReady ? "可切换" : "未就绪" }}</strong>
            </span>
          </div>
          <AppAlert
            v-else
            type="info"
            show-icon
            message="暂无解析诊断"
            description="保存策略后，下一次渠道采集会生成实际引擎、回退和影子差分诊断。"
          />
          <AppAlert
            v-if="state.hotspotParserPolicyChannel?.parserRollbackRecommended"
            type="warning"
            show-icon
            message="最近诊断建议回退"
            description="当前实际解析结果与影子基线存在严重差异，可使用下方按钮恢复 ROME 单引擎。"
          />
        </section>
      </AppForm>
      <template #footer>
        <AppButton @click="emit('close-hotspot-parser-policy')">取消</AppButton>
        <AppButton
          :loading="state.hotspotParserPolicyRollingBack"
          :disabled="state.hotspotParserPolicySaving"
          @click="emit('rollback-hotspot-parser-policy')"
        >
          <Undo2 :size="14" aria-hidden="true" />
          回退 ROME
        </AppButton>
        <AppButton
          type="primary"
          :loading="state.hotspotParserPolicySaving"
          :disabled="state.hotspotParserPolicyRollingBack"
          @click="emit('save-hotspot-parser-policy')"
        >
          保存策略
        </AppButton>
      </template>
    </AppModal>

    <AppModal
      :open="state.hotspotFailureReplayOpen"
      title="失败证据离线回放"
      description="只读取短期脱敏证据，不访问外部网络，也不会写入热点事实。"
      size="lg"
      @update:open="handleFailureReplayModalOpen"
    >
      <AppAlert
        v-if="state.hotspotFailureReplayError"
        type="error"
        show-icon
        :message="state.hotspotFailureReplayError"
      />
      <template v-else-if="state.hotspotFailureReplayResult">
        <div class="admin-summary-strip">
          <span
            >渠道 <strong>{{ text(state.hotspotFailureReplayResult.channelKey) }}</strong></span
          >
          <span
            >模式 <strong>{{ text(state.hotspotFailureReplayResult.collectMode) }}</strong></span
          >
          <span
            >解析器 <strong>{{ text(state.hotspotFailureReplayResult.parserVersion) }}</strong></span
          >
          <span
            >条目 <strong>{{ numberOf(state.hotspotFailureReplayResult.itemCount) }}</strong></span
          >
          <span
            >网络访问 <strong>{{ state.hotspotFailureReplayResult.networkAccessed ? "异常" : "无" }}</strong></span
          >
        </div>
        <AppAlert
          :type="state.hotspotFailureReplayResult.success ? 'success' : 'warning'"
          show-icon
          :message="state.hotspotFailureReplayResult.success ? '离线回放成功' : '离线回放未形成可用结果'"
          :description="text(state.hotspotFailureReplayResult.errorMessage, '固定证据已完成解析。')"
        />
        <section v-if="state.hotspotFailureReplayResult.sampleTitles?.length" class="admin-form-section">
          <h3>样例标题</h3>
          <ol class="admin-replay-titles">
            <li v-for="title in state.hotspotFailureReplayResult.sampleTitles" :key="title">{{ title }}</li>
          </ol>
        </section>
        <section class="admin-form-section">
          <h3>结构化诊断</h3>
          <pre class="admin-json-preview">{{ prettyJson(state.hotspotFailureReplayResult.diagnosticJson) }}</pre>
        </section>
      </template>
      <template #footer>
        <AppButton @click="emit('close-hotspot-failure-replay')">关闭</AppButton>
      </template>
    </AppModal>

    <AppModal
      :open="state.inspirationNewsConfigDraftOpen"
      title="配置草稿"
      description="保存后仍是草稿；发布后才会替换同类型当前生效配置。"
      size="xl"
      ok-text="保存草稿"
      :confirm-loading="state.inspirationNewsConfigDraftSaving"
      @update:open="handleConfigDraftModalOpen"
      @ok="emit('save-inspiration-news-config-draft')"
    >
      <AppForm layout="vertical">
        <section class="admin-form-section">
          <h3>基本信息</h3>
          <div class="admin-form-grid">
            <AppFormItem label="配置类型">
              <AppSelect
                :value="inspirationNewsConfigDraftForm.configType"
                :options="configTypeOptions"
                @update:value="emit('update-inspiration-news-config-draft-field', 'configType', $event)"
              />
            </AppFormItem>
            <AppFormItem label="版本号">
              <AppInput
                :value="inspirationNewsConfigDraftForm.configVersion"
                placeholder="留空由系统生成"
                @update:value="emit('update-inspiration-news-config-draft-field', 'configVersion', $event)"
              />
            </AppFormItem>
            <AppFormItem label="标题">
              <AppInput
                :value="inspirationNewsConfigDraftForm.title"
                placeholder="热度算法"
                @update:value="emit('update-inspiration-news-config-draft-field', 'title', $event)"
              />
            </AppFormItem>
            <AppFormItem label="变更原因">
              <AppInput
                :value="inspirationNewsConfigDraftForm.changeReason"
                placeholder="说明为什么调整该配置"
                @update:value="emit('update-inspiration-news-config-draft-field', 'changeReason', $event)"
              />
            </AppFormItem>
          </div>
          <AppFormItem label="摘要">
            <AppTextarea
              :value="inspirationNewsConfigDraftForm.summary"
              :rows="2"
              placeholder="面向管理员的配置摘要"
              @update:value="emit('update-inspiration-news-config-draft-field', 'summary', $event)"
            />
          </AppFormItem>
          <AppFormItem label="配置 JSON">
            <AppTextarea
              :value="inspirationNewsConfigDraftForm.configJson"
              :rows="10"
              placeholder='{"rankBuckets":[]}'
              @update:value="emit('update-inspiration-news-config-draft-field', 'configJson', $event)"
            />
          </AppFormItem>
        </section>
        <section v-if="state.inspirationNewsConfigImpactPreview" class="admin-form-section">
          <h3>影响预览</h3>
          <div class="admin-placeholder-grid">
            <span>配置类型：{{ configTypeLabel(state.inspirationNewsConfigImpactPreview.configType) }}</span>
            <span>风险等级：{{ text(state.inspirationNewsConfigImpactPreview.riskLevel) }}</span>
            <span>Command：{{ text(state.inspirationNewsConfigImpactPreview.commandId) }}</span>
          </div>
          <pre class="admin-json-preview">{{ configImpactPreviewText() }}</pre>
        </section>
      </AppForm>
      <template #footer>
        <AppButton @click="emit('close-inspiration-news-config-draft')">取消</AppButton>
        <AppButton
          :loading="state.inspirationNewsConfigPreviewing"
          @click="emit('preview-inspiration-news-config-impact')"
        >
          影响预览
        </AppButton>
        <AppButton
          type="primary"
          :loading="state.inspirationNewsConfigDraftSaving"
          @click="emit('save-inspiration-news-config-draft')"
        >
          保存草稿
        </AppButton>
      </template>
    </AppModal>
  </div>
</template>

<style scoped>
.admin-inspiration-page,
.admin-stack {
  display: grid;
  gap: 16px;
  min-width: 0;
}

.admin-page-head,
.admin-panel-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 16px;
}

.admin-page-head h1 {
  margin: 0;
  color: rgb(29 29 31);
  font-size: 24px;
  font-weight: 600;
  line-height: 32px;
}

.admin-page-head p,
.admin-panel-head span,
.admin-main-cell span,
.admin-result-panel span,
.admin-result-panel a {
  color: rgb(103 103 112);
  font-size: 12px;
  line-height: 16px;
}

.admin-page-head p {
  margin: 4px 0 0;
  font-size: 14px;
  line-height: 20px;
}

.admin-page-actions,
.admin-filter-bar,
.admin-row-actions {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: flex-end;
  gap: 8px;
}

.admin-page-tabs {
  display: flex;
  align-items: center;
}

.admin-summary-strip,
.admin-panel,
.admin-result-panel {
  border: 1px solid rgb(227 229 235);
  border-radius: 8px;
  background: rgb(255 255 255);
}

.admin-summary-strip {
  display: flex;
  flex-wrap: wrap;
  gap: 14px;
  padding: 12px 14px;
  color: rgb(103 103 112);
  font-size: 14px;
  line-height: 20px;
}

.admin-summary-strip strong {
  margin-left: 4px;
  color: rgb(29 29 31);
  font-weight: 600;
}

.admin-panel {
  display: grid;
  gap: 14px;
  padding: 16px;
  min-width: 0;
}

.admin-panel-head > div:first-child {
  display: grid;
  gap: 3px;
  min-width: 0;
}

.admin-panel-head strong,
.admin-result-panel strong {
  color: rgb(29 29 31);
  font-size: 16px;
  font-weight: 600;
  line-height: 24px;
}

.admin-filter-bar {
  justify-content: flex-start;
}

.admin-search {
  width: min(100%, 280px);
}

.admin-select {
  width: 132px;
}

.admin-select-wide {
  width: 168px;
}

.admin-main-cell {
  display: grid;
  gap: 2px;
  min-width: 0;
}

.admin-main-cell strong {
  color: rgb(29 29 31);
  font-size: 14px;
  font-weight: 500;
  line-height: 20px;
}

.admin-main-cell span {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.admin-row-actions {
  justify-content: flex-start;
}

.admin-description-grid,
.admin-config-grid {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 14px;
}

.admin-description-grid dl {
  overflow: hidden;
  margin: 0;
  border: 1px solid rgb(232 234 239);
  border-radius: 8px;
}

.admin-description-grid dt,
.admin-description-grid dd {
  border-bottom: 1px solid rgb(232 234 239);
  margin: 0;
  padding: 10px 12px;
  font-size: 14px;
  line-height: 20px;
}

.admin-description-grid dt {
  background: rgb(248 249 252);
  color: rgb(95 95 105);
  font-weight: 500;
}

.admin-description-grid dd {
  color: rgb(45 45 52);
}

.admin-description-grid dt:last-of-type,
.admin-description-grid dd:last-of-type {
  border-bottom: 0;
}

.admin-config-grid {
  grid-template-columns: repeat(2, minmax(0, 1fr));
}

.admin-replay-titles {
  display: grid;
  gap: 6px;
  margin: 0;
  padding-left: 20px;
  color: rgb(45 45 52);
  font-size: 13px;
  line-height: 20px;
}

.admin-config-list,
.admin-placeholder-grid,
.admin-governance-block,
.admin-result-panel {
  display: grid;
  gap: 8px;
}

.admin-config-list,
.admin-governance-block,
.admin-placeholder-grid {
  color: rgb(65 65 72);
  font-size: 14px;
  line-height: 20px;
}

.admin-config-list span {
  position: relative;
  padding-left: 12px;
}

.admin-config-list strong,
.admin-config-list em {
  display: block;
  font-style: normal;
}

.admin-config-list strong {
  color: rgb(31 31 36);
  font-weight: 600;
}

.admin-config-list em {
  margin-top: 2px;
  color: rgb(105 105 116);
  font-size: 13px;
  line-height: 18px;
}

.admin-config-list span::before {
  position: absolute;
  top: 9px;
  left: 0;
  width: 4px;
  height: 4px;
  border-radius: 999px;
  background: rgb(104 111 130);
  content: "";
}

.admin-config-actions,
.admin-config-principles {
  display: grid;
  gap: 8px;
  margin-top: 12px;
}

.admin-config-action,
.admin-config-principles span {
  border: 1px solid rgb(232 234 239);
  border-radius: 8px;
  background: rgb(248 249 252);
}

.admin-config-action {
  display: grid;
  grid-template-columns: auto minmax(90px, 140px) minmax(0, 1fr);
  align-items: center;
  gap: 10px;
  padding: 10px 12px;
  color: rgb(65 65 72);
  font-size: 13px;
  line-height: 18px;
}

.admin-config-action strong {
  color: rgb(31 31 36);
  font-size: 14px;
}

.admin-config-principles span {
  padding: 8px 10px;
  color: rgb(75 75 84);
  font-size: 13px;
  line-height: 18px;
}

.admin-result-panel {
  padding: 12px;
  background: rgb(248 249 252);
}

.admin-result-panel a {
  text-decoration: none;
}

.admin-form-section {
  display: grid;
  gap: 12px;
}

.admin-form-section + .admin-form-section {
  margin-top: 16px;
  padding-top: 16px;
  border-top: 1px solid rgb(232 234 240);
}

.admin-form-section h3 {
  margin: 0;
  color: rgb(29 29 31);
  font-size: 16px;
  font-weight: 600;
  line-height: 24px;
}

.admin-form-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 12px;
}

.admin-form-grid--compact {
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 10px;
}

.admin-form-grid--parser {
  grid-template-columns: repeat(3, minmax(0, 1fr));
}

.admin-form-span {
  grid-column: span 4;
}

.admin-form-span-compact {
  grid-column: span 2;
}

.admin-governance-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 14px;
}

.admin-governance-block {
  align-content: start;
  border: 1px solid rgb(232 234 239);
  border-radius: 8px;
  padding: 14px;
}

.admin-governance-block h3 {
  margin: 0;
  color: rgb(29 29 31);
  font-size: 16px;
  font-weight: 600;
  line-height: 24px;
}

.admin-inline-input {
  width: 160px;
}

.admin-wide-control {
  width: 100%;
}

.admin-json-preview {
  max-height: 260px;
  overflow: auto;
  border: 1px solid rgb(226 228 235);
  border-radius: 8px;
  background: rgb(248 249 252);
  color: rgb(45 45 52);
  font-size: 12px;
  line-height: 18px;
  margin: 0;
  padding: 12px;
  white-space: pre-wrap;
}

@media (max-width: 1080px) {
  .admin-page-head,
  .admin-panel-head {
    display: grid;
  }

  .admin-page-actions,
  .admin-row-actions {
    justify-content: flex-start;
  }

  .admin-select,
  .admin-select-wide,
  .admin-search {
    width: min(100%, 280px);
  }

  .admin-description-grid,
  .admin-config-grid,
  .admin-governance-grid,
  .admin-form-grid {
    grid-template-columns: minmax(0, 1fr);
  }

  .admin-form-span,
  .admin-form-span-compact {
    grid-column: auto;
  }
}
</style>
