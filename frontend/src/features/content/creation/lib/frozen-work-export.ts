import type { RichTextNode } from "@/entities/content";
import { neutralImageIds, neutralRichTextHtml } from "@/features/content/rich-editor";
import { getImmutableImage, readImmutableImage } from "@/features/material";
import type { ContentRevision } from "../api/content-revision.api";
import { creativeArticlePreview } from "./creative-article-preview";
import { contentWorkspaceRegistry } from "../model/content-workspace-registry";
import { createZipBlob, type ZipFileEntry } from "@/shared/lib/zip";

const MAX_EXPORT_BYTES = 100_000_000;

function safeFileName(title: string): string {
  return (
    Array.from(title, (character) => (character.charCodeAt(0) < 32 ? "_" : character))
      .join("")
      .replace(/[\\/:*?"<>|]/g, "_")
      .slice(0, 80) || "作品"
  );
}

/**
 * 只读取服务端冻结行与有归属的原图，不创建发布包、占用平台名额或写入发布状态。
 * 归档完全就绪后才交给浏览器下载；不完整的图片组不导出。
 */
export async function exportFrozenWork(
  workspaceId: string,
  revision: ContentRevision,
  signal?: AbortSignal,
  checkContext: () => void = () => {}
): Promise<{ blob: Blob; fileName: string }> {
  if (revision.workspaceId !== workspaceId || revision.status !== "frozen")
    throw new Error("只能导出当前工作空间的已保存定稿。");
  const original = revision.document;
  const registration = contentWorkspaceRegistry.resolve(original);
  if (!registration?.exportKind)
    throw new Error("当前内容形式暂不支持导出。");
  const document = new DOMParser().parseFromString("<!doctype html><html lang='zh-CN'><head></head><body></body></html>", "text/html");
  const meta = document.createElement("meta");
  meta.setAttribute("charset", "utf-8");
  document.head.appendChild(meta);
  const title = document.createElement("title");
  title.textContent = original.title;
  document.head.appendChild(title);
  const heading = document.createElement("h1");
  heading.textContent = original.title;
  document.body.appendChild(heading);
  if (original.summary) {
    const summary = document.createElement("p");
    summary.textContent = original.summary;
    document.body.appendChild(summary);
  }

  const files: ZipFileEntry[] = [{ path: "original.json", data: JSON.stringify(revision, null, 2) }];
  const imagePaths = new Map<string, string>();
  let totalBytes = 0;
  if (original.media.length > 20) throw new Error("作品图片超过导出上限。");
  for (const [index, media] of original.media.entries()) {
    checkContext();
    const { image, assetId } = media;
    if (!/^[1-9]\d{0,18}$/.test(assetId) || !["image/jpeg", "image/png"].includes(image.contentType))
      throw new Error("图片证据不完整，请重新读取作品。");
    const detail = await getImmutableImage({ workspaceId, assetId }, signal);
    checkContext();
    if (
      detail.checksum !== image.checksum ||
      detail.sizeBytes !== image.sizeBytes ||
      detail.contentType !== image.contentType ||
      detail.width !== image.width ||
      detail.height !== image.height
    ) throw new Error("原图证据已变化，无法导出完整作品。");
    if (imagePaths.has(assetId)) continue;
    totalBytes += image.sizeBytes;
    if (totalBytes > MAX_EXPORT_BYTES) throw new Error("原图总量超过 100 MB，请减少图片后再导出。");
    const blob = await readImmutableImage(detail, signal);
    checkContext();
    const path = `images/${String(index + 1).padStart(3, "0")}.${image.contentType === "image/png" ? "png" : "jpg"}`;
    files.push({ path, data: blob });
    imagePaths.set(assetId, path);
  }

  if (registration.exportKind === "gallery" && original.schemaVersion === 4) {
    for (const [index, media] of original.media.entries()) {
      if (media.role !== "gallery") throw new Error("图片组引用不完整。");
      const image = document.createElement("img");
      image.src = imagePaths.get(media.assetId)!;
      image.alt = `图片 ${index + 1}`;
      document.body.appendChild(image);
    }
  } else if (registration.exportKind === "article" && original.schemaVersion === 1) {
    const section = document.createElement("section");
    section.innerHTML = creativeArticlePreview(original.markdown);
    if (original.markdown && !section.innerHTML)
      throw new Error("图文原稿超出安全预览上限，无法生成完整离线页面。");
    document.body.appendChild(section);
    files.push({ path: "article.md", data: `# ${original.title}\n\n${original.markdown}` });
  } else if (registration.exportKind === "article" && original.contentType === "article" && original.schemaVersion !== 1) {
    const richText = structuredClone(original.richText);
    const ids = neutralImageIds(richText);
    const inline = original.media.filter((media) => media.role === "inline");
    if (ids.length !== inline.length || ids.some((id, index) => id !== inline[index]?.assetId))
      throw new Error("正文图片与原图清单不一致，无法导出。");
    const tokens = new Map<string, { assetId: string; alt: string }>();
    const visit = (node: RichTextNode) => {
      if (node.type === "image") {
        const token = `PIP_EXPORT_${crypto.randomUUID().replace(/-/g, "")}`;
        tokens.set(token, { assetId: String(node.attrs?.["assetId"]), alt: String(node.attrs?.["alt"] ?? "") });
        node.attrs = { ...node.attrs, alt: token };
      }
      node.content?.forEach(visit);
    };
    visit(richText);
    const section = document.createElement("section");
    section.innerHTML = neutralRichTextHtml(richText, original.schemaVersion === 3);
    const walker = document.createTreeWalker(section, NodeFilter.SHOW_TEXT);
    const replace: Text[] = [];
    while (walker.nextNode()) {
      if (tokens.has(walker.currentNode.textContent ?? "")) replace.push(walker.currentNode as Text);
    }
    if (replace.length !== tokens.size) throw new Error("正文图片定位失败，无法导出。");
    for (const text of replace) {
      const entry = tokens.get(text.textContent ?? "")!;
      const image = document.createElement("img");
      image.src = imagePaths.get(entry.assetId)!;
      image.alt = entry.alt;
      text.replaceWith(image);
    }
    document.body.appendChild(section);
  } else {
    throw new Error("当前文档格式没有可用的导出实现。");
  }
  const cover = original.media.find((media) => media.role === "cover");
  if (cover) {
    const label = document.createElement("h2");
    label.textContent = "封面";
    document.body.appendChild(label);
    const image = document.createElement("img");
    image.src = imagePaths.get(cover.assetId)!;
    image.alt = "封面";
    document.body.appendChild(image);
  }
  checkContext();
  files.push({ path: "index.html", data: `<!doctype html>\n${document.documentElement.outerHTML}` });
  const blob = await createZipBlob(files);
  checkContext();
  return { blob, fileName: `${safeFileName(original.title)}-${revision.contentBodyId}.zip` };
}
