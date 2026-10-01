import type { LocationQuery } from "vue-router";
import type { CreationContentType } from "@/entities/content";
import type { CreativeSourceInput } from "../api/creative-brief.api";
import type { CreationMethod, CreationMode } from "../api/creative-brief.api";

export interface CreationLaunchPreset {
  mode: CreationMode;
  method?: CreationMethod;
  contentType?: Extract<CreationContentType, "article" | "image">;
  accountId?: string;
  source?: CreativeSourceInput;
  sourceExcerpt?: string;
  intent?: string;
  notes?: string;
  hotspotItemId?: string;
  hotspotAngle?: string;
}

const methods: CreationMethod[] = ["inspiration", "replica", "material", "independent"];
const accountIdPattern = /^[1-9]\d{0,18}$/;
const MAX_SOURCE_URL = 2048;
const MAX_SOURCE_LABEL = 256;
const MAX_SOURCE_EXCERPT = 8000;
const MAX_INTENT = 8000;
const MAX_NOTES = 8000;
const MAX_HOTSPOT_ANGLE = 4000;
const MAX_ID = 9223372036854775807n;

function launchId(value: unknown): string | null {
  return typeof value === "string" && /^[1-9]\d{0,18}$/.test(value) && BigInt(value) <= MAX_ID
    ? value : null;
}

/** 仅作为本地输入校验；服务端来源读取仍独立检查 URL 和访问边界。 */
export function creationLaunchLink(value: unknown): string | null {
  if (typeof value !== "string" || !value.trim() || value.trim().length > MAX_SOURCE_URL) return null;
  try {
    const url = new URL(value.trim());
    return ["http:", "https:"].includes(url.protocol) && url.hostname && !url.username && !url.password
      && url.href.length <= MAX_SOURCE_URL ? url.href : null;
  } catch {
    return null;
  }
}

/** 启动参数只是界面预选；账号身份和场景必须由工作区重新查询。 */
export function creationLaunchPath(workspaceId: string, preset: CreationLaunchPreset): string {
  const query = new URLSearchParams({ workspaceId, launchMode: preset.mode });
  if (preset.method) query.set("launchMethod", preset.method);
  if (preset.contentType) query.set("launchContentType", preset.contentType);
  if (preset.mode === "social" && preset.accountId) query.set("launchAccountId", preset.accountId);
  if (preset.mode === "general" && preset.method === "replica" && preset.source?.kind === "link") {
    const url = creationLaunchLink(preset.source.url);
    if (url) {
      query.set("launchSourceUrl", url);
      if (preset.source.label) query.set("launchSourceLabel", preset.source.label);
      if (preset.sourceExcerpt) query.set("launchSourceExcerpt", preset.sourceExcerpt);
    }
  }
  if (preset.mode === "general" && preset.method === "independent") {
    if (preset.intent) query.set("launchIntent", preset.intent);
    if (preset.notes) query.set("launchNotes", preset.notes);
  }
  if (preset.method === "inspiration" && preset.hotspotItemId) {
    const id = launchId(preset.hotspotItemId);
    if (id) {
      query.set("launchHotspotItemId", id);
      if (preset.hotspotAngle) query.set("launchHotspotAngle", preset.hotspotAngle);
      if (preset.notes) query.set("launchNotes", preset.notes);
    }
  }
  return `/creation?${query}`;
}

/** 有持久化定位时调用方不应使用这些可修改的预选值。 */
export function readCreationLaunchPreset(query: LocationQuery): CreationLaunchPreset | null {
  const mode = query["launchMode"];
  if (mode !== "general" && mode !== "social") return null;
  const method = query["launchMethod"];
  const contentType = query["launchContentType"];
  const accountId = query["launchAccountId"];
  const sourceUrl = mode === "general" && method === "replica"
    && (contentType === "article" || contentType === "image")
    ? creationLaunchLink(query["launchSourceUrl"]) : null;
  const sourceLabel = query["launchSourceLabel"];
  const sourceExcerpt = query["launchSourceExcerpt"];
  const independent = mode === "general" && method === "independent"
    && (contentType === "article" || contentType === "image");
  const intent = query["launchIntent"];
  const notes = query["launchNotes"];
  const hotspotItemId = method === "inspiration"
    && (contentType === "article" || contentType === "image")
    ? launchId(query["launchHotspotItemId"]) : null;
  const hotspotAngle = query["launchHotspotAngle"];
  return {
    mode,
    ...(typeof method === "string" && methods.includes(method as CreationMethod)
      ? { method: method as CreationMethod } : {}),
    ...(contentType === "article" || contentType === "image" ? { contentType } : {}),
    ...(mode === "social" && typeof accountId === "string" && accountIdPattern.test(accountId)
      ? { accountId } : {}),
    ...(sourceUrl ? {
      source: {
        kind: "link" as const,
        url: sourceUrl,
        ...(typeof sourceLabel === "string" && sourceLabel.length <= MAX_SOURCE_LABEL && sourceLabel.trim()
          ? { label: sourceLabel.trim() } : {}),
      },
    } : {}),
    ...(sourceUrl && typeof sourceExcerpt === "string"
      && sourceExcerpt.length <= MAX_SOURCE_EXCERPT && sourceExcerpt.trim()
      ? { sourceExcerpt: sourceExcerpt.trim() } : {}),
    ...(independent && typeof intent === "string" && intent.length <= MAX_INTENT && intent.trim()
      ? { intent: intent.trim() } : {}),
    ...((independent || hotspotItemId) && typeof notes === "string" && notes.length <= MAX_NOTES && notes.trim()
      ? { notes: notes.trim() } : {}),
    ...(hotspotItemId ? { hotspotItemId } : {}),
    ...(hotspotItemId && typeof hotspotAngle === "string"
      && hotspotAngle.length <= MAX_HOTSPOT_ANGLE && hotspotAngle.trim()
      ? { hotspotAngle: hotspotAngle.trim() } : {}),
  };
}
