import DOMPurify from "dompurify";
import { handoffDestination } from "@/shared/config/publishDestinations";
import type { PublishHandoffArtifact, PublishPlanResult } from "../api/publish-plan.api";

export type HandoffTarget = PublishPlanResult["targets"][number];

/** 详情、系统分享和助手使用同一组已核对的材料。图集不能缺图，文章允许纯文本。 */
export function requireHandoffTarget(data: PublishHandoffArtifact, workspace: string, plan: string, target: HandoffTarget) {
  const destination = handoffDestination(data.platformKey, data.sceneKey);
  const rich = destination?.kind === "article";
  if (data.workspaceId !== workspace || data.planId !== plan || data.planTargetId !== target.targetId
      || data.attemptId !== target.attemptId || data.jobId !== target.jobId || data.accountId !== target.accountId
      || data.platformKey !== target.platformKey || data.sceneKey !== target.sceneKey || target.deliveryAction !== "handoff"
      || data.providerVerified !== false || !/^[a-f0-9]{64}$/.test(data.artifactHash)
      || !Array.isArray(data.media) || data.media.length > 41 || !rich && !data.media.length
      || !Array.isArray(data.fields) || rich && !data.fields.some(row => row.key === "content" && row.value.trim())) {
    throw new Error("交接材料与原目标不一致，请重新读取原计划。");
  }
  if (destination) {
    const next = new Map<string, number>();
    for (const image of data.media) {
      const index = next.get(image.role) ?? 0;
      if ((rich ? !["cover", "inlineImages"].includes(image.role) : image.role !== "images")
          || image.position !== index || image.role === "cover" && index > 0)
        throw new Error("交接图片顺序与角色不一致，请重新读取。");
      next.set(image.role, index + 1);
    }
  }
}

/** 将服务端生成的 HTML 转成编辑器可用的文字，未上传的插图保留可见位置，禁止把内部引用交给站点。 */
export function handoffContent(data: Pick<PublishHandoffArtifact, "fields" | "platformKey" | "sceneKey" | "media">) {
  const source = data.fields.find(item => item.key === "content")?.value ?? "";
  const destination = handoffDestination(data.platformKey, data.sceneKey);
  if (destination?.kind !== "article") return source;
  const markdown = destination.editor === "markdown";
  if (!DOMPurify.sanitize) throw new Error("当前环境不能安全提取文章内容。");
  const doc = DOMPurify.sanitize(source, { RETURN_DOM_FRAGMENT: true, ALLOWED_ATTR: ["href", "src"],
    ALLOWED_URI_REGEXP: /^(?:https?:\/\/|pip-image:\d+$)/i });
  const images = data.media.filter(image => image.role === "inlineImages");
  const nodes = [...doc.querySelectorAll("img")];
  if (nodes.length !== images.length) throw new Error("正文与插图数量不符。");
  nodes.forEach((node, index) => {
    if (node.getAttribute("src") !== `pip-image:${images[index]?.assetId}`) throw new Error("正文与插图顺序不符。");
    node.replaceWith(`【插图 ${index + 1}】`);
  });
  function render(node: Node): string {
    if (node.nodeType === Node.TEXT_NODE) return node.textContent ?? "";
    const body = [...node.childNodes].map(render).join("");
    if (!(node instanceof Element)) return body;
    const tag = node.tagName.toLowerCase();
    if (/^h[1-6]$/.test(tag)) return (markdown ? "#".repeat(Number(tag[1])) + " " : "") + body + "\n\n";
    if (tag === "br" || tag === "tr") return body + "\n";
    if (tag === "td" || tag === "th") return body + "\t";
    if (tag === "li") return (node.parentElement?.tagName === "OL"
      ? `${[...node.parentElement.children].indexOf(node) + 1}. ` : "- ") + body.trim() + "\n";
    if (tag === "a") {
      const link = node.getAttribute("href") ?? "";
      if (/^https?:\/\//i.test(link)) return markdown ? `[${body}](${link})` : `${body}（${link}）`;
    }
    if (markdown && ["strong", "b"].includes(tag)) return "**" + body + "**";
    if (markdown && ["em", "i"].includes(tag)) return "*" + body + "*";
    if (markdown && tag === "blockquote") return "> " + body.trim().split("\n").join("\n> ") + "\n\n";
    if (markdown && tag === "pre") return "\n```\n" + body + "\n```\n";
    return ["p", "section", "div", "ul", "ol", "blockquote", "pre", "table"].includes(tag) ? body + "\n\n" : body;
  }
  const text = render(doc).replace(/\n{3,}/g, "\n\n").trim();
  if (!text) throw new Error("未能提取文章正文，请在工作台核对原稿。");
  return text;
}
