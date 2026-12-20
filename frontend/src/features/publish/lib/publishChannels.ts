import { handoffDestination } from "@/shared/config/publishDestinations";
import type { PlatformAccountSummary, WorkspacePlatformSummary } from "@/features/account";
import type { ContentRevision } from "@/features/content/creation";
import type { PublishCapabilityCheck, PublishCapabilityDetail, PublishSceneCapability } from "../api/publish-capability.api";

export type PublishAccount = Pick<PlatformAccountSummary, "id" | "platformKey" | "platformName" | "name" | "audienceSummary">;
export type SelectedTarget = { account: PublishAccount; scene: PublishSceneCapability; identityVersion: number };
export interface ChannelChoice {
  scenes: PublishSceneCapability[];
  identityVersion: number;
  blocker: string;
  total: number;
}

export function deliveryLabel(action: string) {
  return ({ saveDraft: "存入草稿箱", submit: "提交平台", handoff: "准备交接材料", export: "导出" })[action] ?? action;
}

/** 目录只负责展示和建档。授权、试投及灰度资格按账号重新查询。 */
export function platformBlocker(platform: WorkspacePlatformSummary, contentType: string) {
  if (!platform.catalogAvailable) return "平台目录不可用";
  if (platform.status !== "active") return "平台已停用";
  if (platform.declaredContentTypes?.length && !platform.declaredContentTypes.includes(contentType)) {
    return contentType === "image" ? "不支持图片作品" : "不支持图文作品";
  }
  if (!platform.accountCount) {
    return platform.allowPrepare && platform.allowSubmit ? "尚未添加账号" : "暂未开放发布";
  }
  if ((!platform.allowPrepare || !platform.allowSubmit) && !platform.canaryCandidate) return "暂未开放发布";
  return "";
}

/** 准备前仅放行发布包自身才能消除的条件。创作模型设置不决定定稿的发送资格。 */
function phaseBlocker(check: PublishCapabilityCheck, submit: boolean) {
  if (check.blockedReasons.length || check.status === "blocked") {
    return check.blockedReasons[0]?.message || "当前账号无法使用此渠道";
  }
  if (check.status === "ready") return "";
  if (check.status !== "conditional" || !check.conditions.length) return "尚未确认发布条件";
  const other = check.conditions.find(({ code }) => code !== "contentValidationPending"
    && !(submit && code === "packageConfirmationRequired"));
  return other ? other.message || "尚未满足平台要求" : "";
}

/** 只允许能展示真实最终预览且已部署准备、执行两端的场景。 */
export function sceneBlocker(scene: PublishSceneCapability, revision: ContentRevision, platformKey = "") {
  const doc = revision.document;
  // disabled 为全局开关，受控账号与灰度的实际资格由 prepare 和 submit 分别给出。
  if (scene.contentType !== doc.contentType || scene.presentationSubtype !== doc.presentationSubtype) {
    return "作品形式与平台要求不符";
  }
  const reason = phaseBlocker(scene.prepare, false) || phaseBlocker(scene.submit, true);
  if (reason) return reason;
  if (!scene.sceneVersion || !scene.adapter?.preparationIntegrated || !scene.adapter.submissionIntegrated) {
    return "当前渠道尚未接入";
  }
  const server = scene.deliveryMode === "serverApi" && ["submit", "saveDraft"].includes(scene.deliveryAction);
  const handoff = scene.deliveryMode === "clientHandoff" && scene.deliveryAction === "handoff";
  if (doc.contentType === "article" && server && scene.sceneKey === "telegram.article.submit"
    && scene.adapter.adapterKey === "telegram_article_adapter" && scene.deliveryAction === "submit") {
    if (doc.media.length) return "文字消息不支持封面和插图";
    if (doc.schemaVersion === 1) {
      return /!\[|<(?:img|picture|video|audio|iframe|object|embed|svg)\b/i.test(doc.markdown)
        ? "文字消息不支持内嵌图片或媒体" : "";
    }
    const simple = doc.richText.content.every((block) => block.type === "paragraph" && !Object.keys(block.attrs ?? {}).length
      && (block.content ?? []).every((node) => (node.type === "hardBreak" || node.type === "text") && !node.marks?.length));
    return simple ? "" : "文字消息只支持纯文字段落";
  }
  if (doc.contentType === "article" && scene.adapter.articleHtmlPreviewSupported && (server || handoff
    && scene.adapter.adapterKey === "article_handoff_adapter"
    && handoffDestination(platformKey, scene.sceneKey)?.kind === "article")) return "";
  if (doc.contentType !== "image" || doc.presentationSubtype !== "imageGallery" || !(server || handoff)) {
    return "暂不支持此作品的发布预览";
  }
  if (scene.adapter.adapterKey === "telegram_gallery_adapter" && doc.media.some(({ image }) =>
    image && (image.width + image.height > 10000 || Math.max(image.width, image.height) > 20 * Math.min(image.width, image.height)))) {
    return "图片宽高之和超过 10000 或长短边比例超过 20";
  }
  const rule = scene.mediaPolicies?.find((item) => item.role === "images");
  if (rule?.minCount != null && doc.media.length < rule.minCount) return `至少需要 ${rule.minCount} 张图片`;
  if (rule?.maxCount != null && doc.media.length > rule.maxCount) return `最多支持 ${rule.maxCount} 张图片`;
  if (!rule) return "";
  let types: unknown = null;
  if (rule.mimeTypesJson) {
    try {
      types = JSON.parse(rule.mimeTypesJson);
      if (!Array.isArray(types) || !types.length || types.some((v) => typeof v !== "string")) return "平台图片格式配置异常";
    } catch {
      return "平台图片格式配置异常";
    }
  }
  for (const [index, { image }] of doc.media.entries()) {
    if (!image) continue;
    const name = `第 ${index + 1} 张图片`;
    if (Array.isArray(types) && !types.includes(image.contentType)) return `${name}的格式不支持`;
    if (rule.maxBytes != null && image.sizeBytes > rule.maxBytes) return `${name}超过单张大小限制`;
    if (rule.minWidthPx != null && image.width < rule.minWidthPx) return `${name}宽度不足 ${rule.minWidthPx} 像素`;
    if (rule.maxWidthPx != null && image.width > rule.maxWidthPx) return `${name}宽度超过 ${rule.maxWidthPx} 像素`;
    if (rule.minHeightPx != null && image.height < rule.minHeightPx) return `${name}高度不足 ${rule.minHeightPx} 像素`;
    if (rule.maxHeightPx != null && image.height > rule.maxHeightPx) return `${name}高度超过 ${rule.maxHeightPx} 像素`;
  }
  return "";
}

/** 防止跨账号、跨空间和上一版成品的响应混入当前候选。 */
export function channelChoice(detail: PublishCapabilityDetail, account: PublishAccount, revision: ContentRevision): ChannelChoice {
  if (detail.workspaceId !== revision.workspaceId || detail.platformKey !== account.platformKey
    || detail.accountId !== account.id || detail.content?.contentBodyId !== revision.contentBodyId
    || detail.content.contentType !== revision.document.contentType || detail.identityVersion < 1
    || !Number.isSafeInteger(detail.identityVersion)) throw new Error("账号或作品已变化，请重新读取");
  const directory = detail.directoryBlockers[0]?.message;
  const items = detail.records.map((scene) => ({ scene, reason: sceneBlocker(scene, revision, detail.platformKey) }));
  const scenes = directory ? [] : items.filter((item) => !item.reason).map(({ scene }) => scene);
  return {
    scenes, total: detail.totalCount, identityVersion: detail.identityVersion,
    blocker: scenes.length ? "" : directory || items[0]?.reason || "尚未接入此类作品的发布",
  };
}
