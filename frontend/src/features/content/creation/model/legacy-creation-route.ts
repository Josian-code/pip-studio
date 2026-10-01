import type { CreationContentType } from "@/entities/content";
import { creationLaunchLink } from "./creation-launch";

const MAX_ID = 9223372036854775807n;
const MIGRATION_KEYS = new Set(["workspaceId", "contentItemId", "contentBodyId"]);
const LINK_KEYS = new Set(["workspaceId", "sourceType", "sourceUrl", "title", "summary"]);
const IMAGE_LINK_KEYS = new Set([...LINK_KEYS, "url", "sourceExcerpt"]);
const TITLE_KEYS = new Set(["workspaceId", "sourceType", "title", "keyPoints"]);
const IMAGE_TITLE_KEYS = new Set([...TITLE_KEYS, "hotspot", "keywords"]);
const HOTSPOT_KEYS = new Set(["workspaceId", "sourceType", "hotspotId", "hotspot", "title"]);
const IMAGE_HOTSPOT_KEYS = new Set(["workspaceId", "sourceType", "hotspotId", "hotspot"]);
const MANUAL_KEYS = new Set(["workspaceId", "sourceType"]);
const EXPANDED_HOTSPOT_KEYS = new Set([
  "workspaceId", "sourceType", "hotspotId", "hotspotItemId", "title", "hotspot", "contentForm",
  "coreViewpoint", "outline", "referenceLinks", "riskTips", "targetAccountId", "targetPlatformKey",
]);

function stableId(value: unknown): string | null {
  if (typeof value !== "string" || !/^[1-9]\d{0,18}$/.test(value)) return null;
  return BigInt(value) <= MAX_ID ? value : null;
}

/** 纯作品键可用当前空间只读核对；显式空间、混合来源或任务身份不得改写。 */
export function legacyContentMigrationRoute(query: Record<string, unknown>) {
  if (Object.keys(query).some((key) => !MIGRATION_KEYS.has(key))) return null;
  const workspace = query["workspaceId"];
  const workspaceId = workspace === undefined ? null : stableId(workspace);
  const contentItemId = stableId(query["contentItemId"]);
  if (workspace !== undefined && !workspaceId || !contentItemId) return null;
  const contentBodyId = query["contentBodyId"];
  if (contentBodyId !== undefined && !stableId(contentBodyId)) return null;
  return {
    path: "/creation/migrate",
    query: {
      ...(workspaceId ? { workspaceId } : {}),
      contentItemId,
      ...(contentBodyId === undefined ? {} : { contentBodyId: contentBodyId as string }),
    },
    replace: true,
  };
}

/** 用户补充摘录作为独立文字来源保留，不冒充服务端已读取的网页正文。 */
export function legacyLinkCreationRoute(
  query: Record<string, unknown>,
  contentType: Extract<CreationContentType, "article" | "image">
) {
  const allowedKeys = contentType === "image" ? IMAGE_LINK_KEYS : LINK_KEYS;
  if (Object.keys(query).some((key) => !allowedKeys.has(key)) || query["sourceType"] !== "link") return null;
  if ("url" in query && "sourceUrl" in query) return null;
  if ("summary" in query && "sourceExcerpt" in query) return null;
  const url = creationLaunchLink(query[contentType === "image" && "url" in query ? "url" : "sourceUrl"]);
  if (!url) return null;
  const workspace = query["workspaceId"];
  const workspaceId = workspace === undefined ? null : stableId(workspace);
  if (workspace !== undefined && !workspaceId) return null;
  const title = query["title"];
  if (title !== undefined && (typeof title !== "string" || title.length > 256)) return null;
  const excerpt = query["summary"] ?? query["sourceExcerpt"];
  if (excerpt !== undefined && (typeof excerpt !== "string" || excerpt.length > 8000)) return null;
  return {
    path: "/creation",
    query: {
      ...(workspaceId ? { workspaceId } : {}),
      launchMode: "general",
      launchMethod: "replica",
      launchContentType: contentType,
      launchSourceUrl: url,
      ...(typeof title === "string" && title.trim() ? { launchSourceLabel: title.trim() } : {}),
      ...(typeof excerpt === "string" && excerpt.trim() ? { launchSourceExcerpt: excerpt.trim() } : {}),
    },
    replace: true,
  };
}

/** 旧空白文章没有作品或外部任务身份；仅此情形直接进入中立独立创作。 */
export function legacyManualCreationRoute(query: Record<string, unknown>) {
  if (Object.keys(query).some((key) => !MANUAL_KEYS.has(key)) || query["sourceType"] !== "manual") return null;
  const workspace = query["workspaceId"];
  const workspaceId = workspace === undefined ? null : stableId(workspace);
  if (workspace !== undefined && !workspaceId) return null;
  return {
    path: "/creation",
    query: {
      ...(workspaceId ? { workspaceId } : {}),
      launchMode: "general",
      launchMethod: "independent",
      launchContentType: "article",
    },
    replace: true,
  };
}

/** 仅迁标题/要点明确的空白创作，不接管手工正文或上传中的文件。 */
export function legacyTitleCreationRoute(
  query: Record<string, unknown>,
  contentType: Extract<CreationContentType, "article" | "image">
) {
  const allowedKeys = contentType === "image" ? IMAGE_TITLE_KEYS : TITLE_KEYS;
  if (Object.keys(query).some((key) => !allowedKeys.has(key)) || query["sourceType"] !== "title") return null;
  if (contentType === "article" && query["keyPoints"] !== undefined) return null;
  if (("title" in query && "hotspot" in query) || ("keyPoints" in query && "keywords" in query)) return null;
  const title = query[contentType === "image" && "hotspot" in query ? "hotspot" : "title"];
  const points = query[contentType === "image" && "keywords" in query ? "keywords" : "keyPoints"];
  if (title !== undefined && (typeof title !== "string" || title.length > 8000)) return null;
  if (points !== undefined && (typeof points !== "string" || points.length > 8000)) return null;
  const intent = typeof title === "string" ? title.trim() : "";
  const notes = typeof points === "string" ? points.trim() : "";
  if (!intent && !notes) return null;
  const workspace = query["workspaceId"];
  const workspaceId = workspace === undefined ? null : stableId(workspace);
  if (workspace !== undefined && !workspaceId) return null;
  return {
    path: "/creation",
    query: {
      ...(workspaceId ? { workspaceId } : {}),
      launchMode: "general",
      launchMethod: "independent",
      launchContentType: contentType,
      launchIntent: intent || notes,
      ...(intent && notes ? { launchNotes: notes } : {}),
    },
    replace: true,
  };
}

/** 只预选明确 ID 的原热点；旧候选、标题替代值和未决任务不在路由层猜测。 */
export function legacyHotspotCreationRoute(
  query: Record<string, unknown>,
  contentType: Extract<CreationContentType, "article" | "image">
) {
  const allowedKeys = contentType === "image" ? IMAGE_HOTSPOT_KEYS : HOTSPOT_KEYS;
  if (Object.keys(query).some((key) => !allowedKeys.has(key)) || query["sourceType"] !== "hotspot") return null;
  const hotspotItemId = stableId(query["hotspotId"]);
  if (!hotspotItemId) return null;
  const sourceLabel = query["hotspot"];
  const customTitle = query["title"];
  if ((sourceLabel !== undefined && (typeof sourceLabel !== "string" || sourceLabel.length > 256))
      || (customTitle !== undefined && (typeof customTitle !== "string" || customTitle.length > 256)))
    return null;
  const notes = [
    ...(typeof sourceLabel === "string" && sourceLabel.trim()
      ? [`旧链接来源标题（待核对）：${sourceLabel.trim()}`] : []),
    ...(typeof customTitle === "string" && customTitle.trim()
      ? [`原自拟标题：${customTitle.trim()}`] : []),
  ].join("\n");
  const workspace = query["workspaceId"];
  const workspaceId = workspace === undefined ? null : stableId(workspace);
  if (workspace !== undefined && !workspaceId) return null;
  return {
    path: "/creation",
    query: {
      ...(workspaceId ? { workspaceId } : {}),
      launchMode: "general",
      launchMethod: "inspiration",
      launchContentType: contentType,
      launchHotspotItemId: hotspotItemId,
      ...(notes ? { launchNotes: notes } : {}),
    },
    replace: true,
  };
}

function legacyText(value: unknown, maxLength: number): string | null {
  if (value === undefined) return "";
  if (typeof value === "string") return value.length <= maxLength ? value.trim() : null;
  return null;
}

/** 旧方向是待审阅的 URL 文本；只继承条件，来源与账号仍由服务端重新核对。 */
export function legacyExpandedHotspotCreationRoute(query: Record<string, unknown>) {
  if (Object.keys(query).some((key) => !EXPANDED_HOTSPOT_KEYS.has(key))
      || query["sourceType"] !== "hotspot_expansion") return null;
  const firstId = query["hotspotItemId"];
  const secondId = query["hotspotId"];
  if (firstId !== undefined && secondId !== undefined && firstId !== secondId) return null;
  const hotspotItemId = stableId(firstId ?? secondId);
  if (!hotspotItemId) return null;
  const workspace = query["workspaceId"];
  const workspaceId = workspace === undefined ? null : stableId(workspace);
  if (workspace !== undefined && !workspaceId) return null;
  const target = query["targetAccountId"];
  const accountId = target === undefined || target === "" ? null : stableId(target);
  if (target !== undefined && target !== "" && !accountId) return null;
  const title = legacyText(query["title"], 256);
  const alias = legacyText(query["hotspot"], 256);
  const angle = legacyText(query["coreViewpoint"], 4000);
  if (title === null || alias === null || angle === null || !angle || title && alias && title !== alias) return null;
  const fields = [
    ["旧链接来源标题（待核对）", title || alias],
    ["原内容形式提示", legacyText(query["contentForm"], 1000)],
    ["原提纲", legacyText(query["outline"], 4000)],
    ["原参考链接", legacyText(query["referenceLinks"], 4000)],
    ["原风险提示", legacyText(query["riskTips"], 4000)],
    ["原目标平台提示（未校验）", legacyText(query["targetPlatformKey"], 256)],
  ] as const;
  if (fields.some(([, value]) => value === null)) return null;
  const notes = fields.filter(([, value]) => value).map(([label, value]) => `${label}：${value}`).join("\n");
  if (notes.length > 8000) return null;
  return {
    path: "/creation",
    query: {
      ...(workspaceId ? { workspaceId } : {}),
      launchMode: accountId ? "social" : "general",
      launchMethod: "inspiration",
      launchContentType: "article",
      ...(accountId ? { launchAccountId: accountId } : {}),
      launchHotspotItemId: hotspotItemId,
      launchHotspotAngle: angle,
      ...(notes ? { launchNotes: notes } : {}),
    },
    replace: true,
  };
}

const LEGACY_INPUT_KEYS = new Set([
  ...MIGRATION_KEYS, ...IMAGE_LINK_KEYS, ...IMAGE_TITLE_KEYS, ...IMAGE_HOTSPOT_KEYS,
  ...EXPANDED_HOTSPOT_KEYS, "commandId", "taskId", "sourceContentItemId", "sourceBodyId",
  "expectedSourceHash", "hotspotTitle", "contentType",
]);

type LegacyLocation = { path: string; query: Record<string, string>; replace: boolean };

export type LegacyCreationDecision =
  | { kind: "recoverOriginalTask"; location: LegacyLocation }
  | { kind: "migrateReviewedWork"; location: LegacyLocation }
  | { kind: "adoptLegacySource"; location: LegacyLocation }
  | { kind: "launchNewIntent"; location: LegacyLocation }
  | { kind: "blocked"; reason: "invalidIdentity" | "ambiguousIdentity" | "unsupportedInput" };

/** 旧路径只决定唯一去向；数据库关联、权限和旧正文Hash仍由对应Owner核对。 */
export function resolveLegacyCreationRoute(query: Record<string, unknown>, contentType: "article" | "image"):
  LegacyCreationDecision {
  const blocked = (reason: Extract<LegacyCreationDecision, { kind: "blocked" }>["reason"]): LegacyCreationDecision =>
    ({ kind: "blocked", reason });
  if (Object.keys(query).some((key) => !LEGACY_INPUT_KEYS.has(key))
      || Object.values(query).some((value) => Array.isArray(value) || value === null))
    return blocked("unsupportedInput");
  const ids = ["workspaceId", "commandId", "taskId", "contentItemId", "contentBodyId",
    "sourceContentItemId", "sourceBodyId", "hotspotId", "hotspotItemId", "targetAccountId"];
  if (ids.some((key) => query[key] !== undefined && query[key] !== "" && !stableId(query[key])))
    return blocked("invalidIdentity");
  if (query["workspaceId"] === "" || query["commandId"] === "" || query["taskId"] === ""
      || query["contentItemId"] === "" || query["sourceContentItemId"] === "")
    return blocked("invalidIdentity");
  if (query["expectedSourceHash"] !== undefined
      && (typeof query["expectedSourceHash"] !== "string"
        || !/^[a-f0-9]{64}$/.test(query["expectedSourceHash"]))) return blocked("invalidIdentity");
  if (query["contentBodyId"] !== undefined && query["contentItemId"] === undefined
      || query["sourceBodyId"] !== undefined && query["sourceContentItemId"] === undefined
      || query["expectedSourceHash"] !== undefined && query["sourceContentItemId"] === undefined)
    return blocked("invalidIdentity");
  const workspace = typeof query["workspaceId"] === "string" ? { workspaceId: query["workspaceId"] } : {};
  if (query["taskId"] !== undefined || query["commandId"] !== undefined) {
    const location: LegacyLocation = { path: "/creation/legacy-recovery", query: {
      ...workspace, legacyOrigin: contentType,
      ...(typeof query["taskId"] === "string" ? { taskId: query["taskId"] } : {}),
      ...(typeof query["commandId"] === "string" ? { commandId: query["commandId"] } : {}),
    }, replace: true };
    return { kind: "recoverOriginalTask", location };
  }
  if (query["contentItemId"] !== undefined && query["sourceContentItemId"] !== undefined)
    return blocked("ambiguousIdentity");
  if (query["contentItemId"] !== undefined && Object.keys(query).some((key) => !MIGRATION_KEYS.has(key)))
    return blocked("ambiguousIdentity");
  if (query["sourceContentItemId"] !== undefined && Object.keys(query).some((key) =>
    !["workspaceId", "sourceContentItemId", "sourceBodyId", "expectedSourceHash", "sourceType", "contentType"].includes(key)))
    return blocked("ambiguousIdentity");
  if (query["contentItemId"] !== undefined) {
    const location = legacyContentMigrationRoute({ ...workspace, contentItemId: query["contentItemId"],
      ...(query["contentBodyId"] !== undefined ? { contentBodyId: query["contentBodyId"] } : {}) });
    return location ? { kind: "migrateReviewedWork", location } : blocked("invalidIdentity");
  }
  if (query["sourceContentItemId"] !== undefined) {
    if (query["sourceType"] !== undefined && query["sourceType"] !== "material")
      return blocked("ambiguousIdentity");
    if (query["contentType"] !== undefined && query["contentType"] !== contentType)
      return blocked("ambiguousIdentity");
    const location: LegacyLocation = { path: "/creation/legacy-source", query: {
      ...workspace, sourceContentItemId: query["sourceContentItemId"] as string,
      ...(typeof query["sourceBodyId"] === "string" ? { sourceBodyId: query["sourceBodyId"] } : {}),
      ...(typeof query["expectedSourceHash"] === "string"
        ? { expectedSourceHash: query["expectedSourceHash"] } : {}),
      contentType,
    }, replace: true };
    return { kind: "adoptLegacySource", location };
  }

  const location = Object.keys(query).length === 0 || Object.keys(query).every((key) => key === "workspaceId")
    ? { path: "/creation", query: { ...workspace, launchMode: "general", launchMethod: "independent",
      launchContentType: contentType }, replace: true as const }
    : legacyExpandedHotspotCreationRoute(query)
      ?? legacyHotspotCreationRoute(query, contentType)
      ?? legacyLinkCreationRoute(query, contentType)
      ?? legacyTitleCreationRoute(query, contentType)
      ?? (legacyManualCreationRoute(query) ? {
        path: "/creation", query: { ...workspace, launchMode: "general", launchMethod: "independent",
          launchContentType: contentType }, replace: true as const,
      } : null);
  if (!location) return blocked("unsupportedInput");
  return { kind: "launchNewIntent", location: contentType === "image" ? {
    ...location, query: { ...location.query, launchContentType: "image" },
  } : location };
}
