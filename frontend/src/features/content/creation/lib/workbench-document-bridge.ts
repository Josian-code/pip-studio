import { generateHTML, getSchema } from "@tiptap/core";
import { DOMParser as ProseMirrorDOMParser } from "@tiptap/pm/model";
import DOMPurify from "dompurify";
import type { RichTextDocument } from "@/entities/content";
import { stripPreviewEditingAttrs } from "@/features/content/rich-editor";
import {
  createNeutralRichExtensions,
  creationStyleAllowed,
  NEUTRAL_RICH_LIMITS,
  WORKBENCH_CONTENT_ATTRIBUTES,
  neutralImageIds,
  neutralLinkAllowed,
  readNeutralRichText,
} from "@/features/content/rich-editor/engine/neutral/neutralRichText";
import { NeutralImage } from "@/features/content/rich-editor/engine/neutral/neutralImage";
import type { ContentDocument, ContentMediaRef } from "../api/content-revision.api";

export type WorkbenchDocument = Extract<ContentDocument, { schemaVersion: 2 | 3 }>;
export type WorkbenchImageUrls = ReadonlyMap<string, string>;
const EMPTY_IMAGES: WorkbenchImageUrls = new Map();
const IMAGE_ID = "data-pip-asset-id";
const ATTRIBUTES = ["style", "href", "target", "rel", "title", "class", "start", "colspan", "rowspan", "align",
  "src", "alt", IMAGE_ID, "data-color", "data-quote-bg", "data-quote-accent", "data-header-bg",
  "data-template-block", "data-ww-source", "data-template-asset-id", "data-template-component-origin",
  "data-template-component-root", "data-template-component-wrapper", ...WORKBENCH_CONTENT_ATTRIBUTES];
const allowedAttributes = new Set(ATTRIBUTES);
const unsupported = () => new Error("正文含当前不能无损保存的格式，请保留原稿后调整。");

function requireDocument(value: ContentDocument): asserts value is WorkbenchDocument {
  if (value.contentType !== "article" || value.schemaVersion === 1)
    throw new Error("请先通过正文转换功能将原稿转为富文本，再进入原创作工作台。");
}

function imageRegistry(urls: WorkbenchImageUrls) {
  const idsByUrl = new Map<string, string>();
  for (const [id, url] of urls) {
    if (!/^[1-9]\d{0,18}$/.test(id) || BigInt(id) > 9223372036854775807n
      || !/^blob:[^\s<>]+$/.test(url) || idsByUrl.has(url))
      throw new Error("图片展示地址无效或重复，请重新读取原图。");
    idsByUrl.set(url, id);
  }
  return idsByUrl;
}

function bridgeSchema(urls: WorkbenchImageUrls) {
  const images = NeutralImage.extend({
    parseHTML: () => [{ tag: `img[${IMAGE_ID}]`, getAttrs: (element) => ({
      assetId: element.getAttribute(IMAGE_ID), alt: element.getAttribute("alt") ?? "",
    }) }],
    renderHTML: ({ node, HTMLAttributes }) => {
      const id = String(node.attrs["assetId"]);
      const src = urls.get(id);
      if (!src) throw new Error("正文原图尚未加载，无法打开完整编辑稿。");
      const attrs: Record<string, string> = { ...HTMLAttributes, [IMAGE_ID]: id, src, alt: String(node.attrs["alt"] ?? "") };
      delete attrs["assetId"];
      return ["img", attrs];
    },
  });
  const extensions = createNeutralRichExtensions({ images: true }).map((extension) =>
    extension.name === "image" ? images : extension);
  const schema = getSchema(extensions);
  const tags = new Set(["thead", "tbody", "colgroup", "col"]);
  for (const type of [...Object.values(schema.nodes), ...Object.values(schema.marks)]) {
    for (const rule of type.spec.parseDOM ?? []) {
      if ("tag" in rule && rule.tag) tags.add(rule.tag.split(/[\s.#[:]/)[0]!.toLowerCase());
    }
  }
  return { extensions, schema, tags };
}

function inertRoot(html: string): HTMLElement {
  const template = document.createElement("template");
  template.innerHTML = html;
  const root = template.content.ownerDocument.createElement("div");
  root.append(template.content);
  return root;
}

function validateHtml(root: HTMLElement, tags: Set<string>) {
  stripPreviewEditingAttrs(root);
  for (const element of root.querySelectorAll<HTMLElement>("*")) {
    if (!tags.has(element.localName)) throw unsupported();
    for (const { name, value } of element.attributes) {
      if (!allowedAttributes.has(name) || ["src", "alt", IMAGE_ID].includes(name) && element.localName !== "img")
        throw unsupported();
      if (name === "style" && !creationStyleAllowed(value)) throw unsupported();
      if (name === "href" && !neutralLinkAllowed(value)) throw unsupported();
    }
  }
}

function sanitize(root: HTMLElement, tags: Set<string>): string {
  if (!DOMPurify.sanitize) throw new Error("当前环境无法安全处理正文，请保留原稿。");
  return DOMPurify.sanitize(root.innerHTML, {
    ALLOWED_TAGS: [...tags], ALLOWED_ATTR: ATTRIBUTES, ALLOW_DATA_ATTR: false, ALLOW_ARIA_ATTR: false,
    ADD_URI_SAFE_ATTR: ["src", ...ATTRIBUTES.filter((name) => name.startsWith("data-"))],
  });
}

function imageEvidence(media: readonly ContentMediaRef[]) {
  const result = new Map<string, ContentMediaRef>();
  for (const entry of media) {
    if (entry.role !== "inline" && entry.role !== "cover") throw new Error("图文原图清单含无效用途。");
    const prior = result.get(entry.assetId);
    if (prior && JSON.stringify(prior.image) !== JSON.stringify(entry.image))
      throw new Error("同一原图的证据不一致，请重新读取作品。");
    result.set(entry.assetId, entry);
  }
  return result;
}

function documentMedia(value: WorkbenchDocument, ids: readonly string[], available: readonly ContentMediaRef[]) {
  const evidence = imageEvidence(available);
  const cover = value.media.filter((entry) => entry.role === "cover");
  if (cover.length > 1 || value.schemaVersion === 2 && (ids.length || value.media.length))
    throw new Error("正文格式与原图清单不一致。");
  const inline = ids.map((id): ContentMediaRef => {
    const entry = evidence.get(id);
    if (!entry) throw new Error("正文图片缺少原图证据，请重新选择原图。");
    return { ...entry, role: "inline" };
  });
  if (inline.length + cover.length > 20) throw new Error("正文插图与封面合计最多 20 项。");
  return [...inline, ...cover];
}

/** 生成仅供原工作台编辑的 HTML；临时图片 URL 不进入持久化正文。 */
export function renderWorkbenchDocument(value: ContentDocument, imageUrls: WorkbenchImageUrls = EMPTY_IMAGES): string {
  requireDocument(value);
  imageRegistry(imageUrls);
  const { extensions, schema, tags } = bridgeSchema(imageUrls);
  readNeutralRichText(value.richText, schema, value.schemaVersion === 3);
  const media = documentMedia(value, neutralImageIds(value.richText), value.media);
  if (JSON.stringify(media) !== JSON.stringify(value.media)) throw new Error("正文图片顺序与原图清单不一致。");
  const root = inertRoot(generateHTML(value.richText, extensions));
  validateHtml(root, tags);
  for (const image of root.querySelectorAll("img")) {
    if (image.parentElement?.localName === "p") continue;
    const wrapper = root.ownerDocument.createElement("p");
    image.replaceWith(wrapper);
    wrapper.append(image);
  }
  return sanitize(root, tags);
}

/** 不接受悄悄丢失的文字、图片、组件标记或样式；使用 Schema 的解析结果保存。 */
function assertPreserved(source: HTMLElement, restored: HTMLElement) {
  // HTML indentation between blocks disappears in the schema; inline text boundaries still matter.
  const text = (root: HTMLElement) => {
    const copy = root.cloneNode(true) as HTMLElement;
    for (const block of copy.querySelectorAll("p,h1,h2,h3,h4,h5,h6,li,section,div,blockquote,pre,td,th")) {
      block.before(" ");
      block.after(" ");
    }
    return copy.textContent.replace(/\s+/g, " ").trim();
  };
  if (text(source) !== text(restored)) throw unsupported();
  const originalImages = [...source.querySelectorAll("img")].map((node) => node.getAttribute(IMAGE_ID));
  const restoredImages = [...restored.querySelectorAll("img")].map((node) => node.getAttribute(IMAGE_ID));
  if (JSON.stringify(originalImages) !== JSON.stringify(restoredImages)) throw unsupported();
  const candidates = [...restored.querySelectorAll<HTMLElement>("*")];
  for (const element of source.querySelectorAll<HTMLElement>("*")) {
    const significant = [...element.attributes].filter(({ name }) => !["href", "target", "rel", "src", "alt", IMAGE_ID].includes(name));
    if (!significant.length) continue;
    const match = candidates.findIndex((candidate) => candidate.localName === element.localName
      && significant.every(({ name, value }) => name === "style"
        ? [...element.style].every((property) => candidate.style.getPropertyValue(property) === element.style.getPropertyValue(property))
        : candidate.getAttribute(name) === value));
    if (match === -1) throw unsupported();
    candidates.splice(match, 1);
  }
}

/** availableMedia 可携带本次编辑中移除的原图证据，使撤销恢复图片仍可保存。 */
export function readWorkbenchDocument(html: string, original: ContentDocument,
  imageUrls: WorkbenchImageUrls = EMPTY_IMAGES, availableMedia: readonly ContentMediaRef[] = original.media): WorkbenchDocument {
  requireDocument(original);
  if (html.length > NEUTRAL_RICH_LIMITS.json) throw new Error("正文格式数据过大，请拆分内容。");
  const idsByUrl = imageRegistry(imageUrls);
  const { extensions, schema, tags } = bridgeSchema(imageUrls);
  const root = inertRoot(html);
  validateHtml(root, tags);
  for (const image of root.querySelectorAll("img")) {
    const id = idsByUrl.get(image.getAttribute("src") ?? "");
    if (!id || image.hasAttribute(IMAGE_ID) && image.getAttribute(IMAGE_ID) !== id)
      throw new Error("正文含未归档或已失效的图片，请重新选择原图。");
    image.setAttribute(IMAGE_ID, id);
  }
  const safe = inertRoot(sanitize(root, tags));
  for (const image of safe.querySelectorAll("img")) {
    const parent = image.parentElement;
    if (parent?.localName === "p" && !parent.attributes.length && parent.children.length === 1 && !parent.textContent?.trim())
      parent.replaceWith(image);
  }
  const richText = ProseMirrorDOMParser.fromSchema(schema).parse(safe, { preserveWhitespace: true }).toJSON() as RichTextDocument;
  readNeutralRichText(richText, schema, original.schemaVersion === 3);
  const restored = inertRoot(generateHTML(richText, extensions));
  assertPreserved(root, restored);
  return { ...original, richText, media: documentMedia(original, neutralImageIds(richText), availableMedia) };
}
