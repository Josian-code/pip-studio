import { generateHTML, generateJSON, getSchema } from "@tiptap/core";
import type { Extensions, JSONContent } from "@tiptap/core";
import type { Node as ProseMirrorNode, Schema } from "@tiptap/pm/model";
import StarterKit from "@tiptap/starter-kit";
import Link from "@tiptap/extension-link";
import TextAlign from "@tiptap/extension-text-align";
import { FontSize, TextStyle } from "@tiptap/extension-text-style";
import Color from "@tiptap/extension-color";
import Highlight from "@tiptap/extension-highlight";
import { Table, TableRow, TableCell, TableHeader } from "@tiptap/extension-table";
import { Marked } from "marked";
import DOMPurify from "dompurify";
import type { RichTextDocument, RichTextNode } from "@/entities/content";
import { NeutralImage } from "./neutralImage";
import type { NeutralImageResolver } from "./neutralImage";

/** 与 ContentRichTextService 对应的持久化上限，不截断超限原稿。 */
export const NEUTRAL_RICH_LIMITS = {
  characters: 200_000,
  nodes: 10_000,
  depth: 32,
  rows: 200,
  columns: 20,
  json: 1_200_000,
  images: 40,
} as const;
/** 格式选项独立于平台模板，固定字号值与后端语法一致。 */
export const NEUTRAL_FONT_SIZES = ["12px", "14px", "16px", "18px", "20px", "22px", "24px", "28px", "32px"];
/** 无媒体图文 Schema 的公开标签白名单，只用于本编辑器的 HTML 交换与本地导出。 */
const TAGS = [
  "p",
  "br",
  "strong",
  "em",
  "s",
  "del",
  "u",
  "span",
  "mark",
  "blockquote",
  "h1",
  "h2",
  "h3",
  "h4",
  "h5",
  "h6",
  "ul",
  "ol",
  "li",
  "pre",
  "code",
  "hr",
  "table",
  "thead",
  "tbody",
  "tr",
  "th",
  "td",
  "a",
  "colgroup",
  "col",
];
/** 属性只能由受限 Schema 输出；不将此白名单用于直接信任外来 HTML。 */
const HTML_ATTRS = ["style", "href", "target", "rel", "title", "class", "start", "colspan", "rowspan", "align"];
/** 后端转换预览为原图签发的位置标记，只在迁移解析阶段使用，不持久化。 */
const LEGACY_IMAGE_POSITION = "data-pip-legacy-index";

/** 链接仅用于正文表达，不在编辑器内导航或获取远程资源。 */
export function neutralLinkAllowed(href: string): boolean {
  if (
    href.length > 2048 ||
    /[\s\\]/u.test(href) ||
    !/^https?:\/\//.test(href) ||
    Array.from(href).some((character) => character.charCodeAt(0) < 32 || character.charCodeAt(0) === 127)
  )
    return false;
  try {
    const url = new URL(href);
    return Boolean(url.hostname && !url.username && !url.password);
  } catch {
    return false;
  }
}

/** 已安装 Tiptap 的受限组合；不使用旧 HTML 编解码、平台模板、媒体或收费工具。 */
export function createNeutralRichExtensions(
  options: { images?: boolean | undefined; resolveImage?: NeutralImageResolver | undefined } = {}
): Extensions {
  return [
    StarterKit.configure({ link: false, trailingNode: false, heading: { levels: [1, 2, 3, 4, 5, 6] } }),
    TextStyle,
    FontSize,
    Color,
    Highlight.configure({ multicolor: true }),
    TextAlign.configure({ types: ["heading", "paragraph"] }),
    Link.configure({
      openOnClick: false,
      autolink: false,
      linkOnPaste: false,
      isAllowedUri: neutralLinkAllowed,
      HTMLAttributes: { target: "_blank", rel: "noopener noreferrer nofollow", class: null },
    }),
    Table.configure({ resizable: false }),
    TableRow,
    TableCell,
    TableHeader,
    ...(options.images ? [NeutralImage.configure({ resolveImage: options.resolveImage })] : []),
  ];
}

const schema = getSchema(createNeutralRichExtensions());
const mediaSchema = getSchema(createNeutralRichExtensions({ images: true }));

/** 校验属性值而非清洗后覆盖；非法格式必须让用户保留原稿再处理。 */
function assertAttributes(attrs: RichTextNode["attrs"], type: string): void {
  if (type === "image") {
    const id = attrs?.["assetId"];
    const alt = attrs?.["alt"];
    if (
      typeof id !== "string" ||
      !/^[1-9][0-9]{0,18}$/.test(id) ||
      BigInt(id) > 9223372036854775807n ||
      typeof alt !== "string" ||
      alt.length > 1000 ||
      alt.includes("\0")
    )
      throw new Error("图片引用或说明无效，请重新选择原图。");
  }
  for (const [key, value] of Object.entries(attrs ?? {})) {
    if (type === "image" && ["assetId", "alt"].includes(key)) continue;
    if (value === null) continue;
    if (key === "color" && typeof value === "string" && /^#[a-f\d]{6}$/i.test(value)) continue;
    if (key === "fontSize" && typeof value === "string" && NEUTRAL_FONT_SIZES.includes(value)) continue;
    if (["textAlign", "align"].includes(key) && ["left", "center", "right", "justify"].includes(String(value)))
      continue;
    if (key === "level" && Number.isInteger(value) && Number(value) >= 1 && Number(value) <= 6) continue;
    if (key === "start" && Number.isInteger(value) && Number(value) >= 1 && Number(value) <= 1_000_000) continue;
    if (["colspan", "rowspan"].includes(key) && value === 1) continue;
    if (key === "language" && typeof value === "string" && /^[a-z\d_+.#-]{1,64}$/i.test(value)) continue;
    if (type === "link") {
      if (key === "href" && typeof value === "string" && neutralLinkAllowed(value)) continue;
      if (key === "target" && value === "_blank") continue;
      if (key === "rel" && value === "noopener noreferrer nofollow") continue;
      if (key === "title" && typeof value === "string" && value.length <= 1000) continue;
    }
    throw new Error("正文含未支持的格式属性，请保留原稿后调整。");
  }
  if (type === "link" && (typeof attrs?.["href"] !== "string" || !neutralLinkAllowed(attrs["href"]))) {
    throw new Error("正文链接只支持无账号密码的 HTTP 或 HTTPS 地址。");
  }
}

/**
 * 复用 ProseMirror Schema 检查文档语法，并补齐业务体量与属性白名单。
 * 先检查原 JSON，避免 nodeFromJSON 静默忽略未知属性；不改写原文档。
 */
export function readNeutralRichText(
  value: JSONContent,
  targetSchema: Schema = schema,
  allowImages = false
): ProseMirrorNode {
  let count = 0;
  let characters = 0;
  let images = 0;
  const visit = (node: JSONContent, depth: number) => {
    if (!node || typeof node !== "object" || depth > NEUTRAL_RICH_LIMITS.depth || ++count > NEUTRAL_RICH_LIMITS.nodes) {
      throw new Error("正文层级或节点数量超出上限，请拆分内容。");
    }
    if (Object.keys(node).some((key) => !["type", "attrs", "content", "marks", "text"].includes(key))) {
      throw new Error("正文包含未知字段，无法无损打开。");
    }
    const nodeType = node.type ? targetSchema.nodes[node.type] : null;
    if (!nodeType) throw new Error("正文包含当前未支持的内容节点。");
    if (node.type === "image") {
      if (!allowImages || ++images > NEUTRAL_RICH_LIMITS.images) throw new Error("正文插图最多出现 40 次。");
      if (node.marks !== undefined) throw new Error("图片节点不支持文字标记。");
      assertAttributes(node.attrs, "image");
    }
    if (node.text !== undefined) {
      if (typeof node.text !== "string" || node.text.includes("\0")) {
        throw new Error("正文含无效文字。");
      }
      characters += node.text.length;
      if (characters > NEUTRAL_RICH_LIMITS.characters) throw new Error("正文超过 200,000 字符，请拆分内容。");
    }
    const checkAttrs = (attrs: JSONContent["attrs"], known: Record<string, unknown>, type: string) => {
      if (attrs === undefined) return;
      if (
        !attrs ||
        typeof attrs !== "object" ||
        Array.isArray(attrs) ||
        Object.keys(attrs).some((key) => !Object.prototype.hasOwnProperty.call(known, key))
      ) {
        throw new Error("正文含未知格式，无法无损打开。");
      }
      assertAttributes(attrs, type);
    };
    checkAttrs(node.attrs, nodeType.spec.attrs ?? {}, node.type!);
    if (node.marks !== undefined && !Array.isArray(node.marks)) throw new Error("正文标记格式无效。");
    const seen = new Set<string>();
    for (const mark of node.marks ?? []) {
      if (
        ++count > NEUTRAL_RICH_LIMITS.nodes ||
        seen.has(mark.type) ||
        Object.keys(mark).some((key) => !["type", "attrs"].includes(key))
      ) {
        throw new Error("正文标记重复或超出上限。");
      }
      seen.add(mark.type);
      const markType = targetSchema.marks[mark.type];
      if (!markType) throw new Error("正文含未支持的标记。");
      checkAttrs(mark.attrs, markType.spec.attrs ?? {}, mark.type);
      assertAttributes(mark.attrs, mark.type);
    }
    if (node.content !== undefined && !Array.isArray(node.content)) throw new Error("正文子节点格式无效。");
    if (node.type === "table") {
      const rows = node.content ?? [];
      const columns = rows[0]?.content?.length ?? 0;
      if (
        rows.length > NEUTRAL_RICH_LIMITS.rows ||
        columns > NEUTRAL_RICH_LIMITS.columns ||
        rows.some((row) => row.content?.length !== columns)
      ) {
        throw new Error("表格超过上限或不是规则矩形，请保留原稿后调整。");
      }
    }
    for (const child of node.content ?? []) visit(child, depth + 1);
  };
  if (value?.type !== "doc") throw new Error("正文根节点无效。");
  visit(value, 0);
  if (JSON.stringify(value).length > NEUTRAL_RICH_LIMITS.json) throw new Error("正文格式数据过大，请拆分内容。");
  try {
    const document = targetSchema.nodeFromJSON(value);
    document.check();
    return document;
  } catch {
    throw new Error("正文结构与当前编辑器不一致，请下载原文保留。");
  }
}

/** 读取结构化正文是否有文字，用于展示定稿条件；后端仍独立校验。 */
export function neutralRichTextHasText(value: RichTextDocument, allowImages = false): boolean {
  try {
    const document = readNeutralRichText(value, allowImages ? mediaSchema : schema, allowImages);
    return Boolean(document.textContent.trim() || (allowImages && neutralImageIds(value).length));
  } catch {
    return false;
  }
}

/** 已校验正文中图片的首次出现顺序，用于组装规范媒体清单；重复出现不重复登记资产。 */
export function neutralImageIds(value: RichTextDocument): string[] {
  const ids = new Set<string>();
  const visit = (node: RichTextNode) => {
    if (node.type === "image" && typeof node.attrs?.["assetId"] === "string") ids.add(node.attrs["assetId"]);
    node.content?.forEach(visit);
  };
  visit(value);
  return [...ids];
}

/** 将用户明确要求转换的 Markdown 交给已有 Marked/Tiptap；不自动保存或采用。 */
export function previewNeutralMarkdownConversion(markdown: string): RichTextDocument {
  if (!DOMPurify.sanitize) throw new Error("当前环境不能进行安全转换，请保留原文。");
  if (markdown.length > NEUTRAL_RICH_LIMITS.characters) throw new Error("正文过长，请先拆分内容。");
  const parser = new Marked({
    async: false,
    walkTokens(token) {
      if (token.type === "html" || token.type === "image") {
        throw new Error("原稿含 HTML 或图片，当前不能无损转换，请继续保留原文。");
      }
      if (token.type === "list_item" && "task" in token && token.task) {
        throw new Error("原稿含任务清单，当前不能无损转换，请继续保留原文。");
      }
      if (token.type === "link" && "href" in token && !neutralLinkAllowed(String(token.href))) {
        throw new Error("原稿含当前不支持的链接，请先在原文中调整。");
      }
    },
  });
  // 外来 HTML 不进入 DOM：Marked 原始 HTML/图片节点已拒绝，只保留语义和链接属性。
  const html = DOMPurify.sanitize(parser.parse(markdown, { async: false }), {
    ALLOWED_TAGS: TAGS,
    ALLOWED_ATTR: ["href", "title", "start", "align", "class"],
    ALLOW_DATA_ATTR: false,
    ALLOW_ARIA_ATTR: false,
  });
  const result = generateJSON(html, createNeutralRichExtensions());
  readNeutralRichText(result);
  return result as RichTextDocument;
}

/**
 * 历史 HTML 仅生成待审阅转换稿；复用 DOMPurify/Tiptap，不自动保存、猜资产 ID 或加载远程图片。
 * 无法直接迁入的图片保留明确文字标记，平台排版变化由宿主展示并要求审阅。
 */
export function previewNeutralHtmlConversion(
  html: string,
  archivedImageIds?: readonly string[]
): { document: RichTextDocument; imageCount: number } {
  if (!DOMPurify.sanitize) throw new Error("当前环境不能进行安全转换，请保留原文。");
  if (html.length > NEUTRAL_RICH_LIMITS.json) throw new Error("历史正文过长，请先拆分内容。");
  const sanitized = DOMPurify.sanitize(html, {
    ALLOWED_TAGS: [...TAGS, "img"],
    ALLOWED_ATTR: [...HTML_ATTRS, "alt", LEGACY_IMAGE_POSITION],
    ALLOW_DATA_ATTR: false,
    ALLOW_ARIA_ATTR: false,
  });
  const template = document.createElement("template");
  template.innerHTML = sanitized;
  const fragment = template.content;
  const images = [...fragment.querySelectorAll("img")];
  if (archivedImageIds) {
    if (
      images.length !== archivedImageIds.length ||
      images.some((image, index) => image.getAttribute(LEGACY_IMAGE_POSITION) !== String(index))
    ) {
      throw new Error("原图位置与转换稿不一致，不能自动迁入。");
    }
    // 仅本次迁移解析接受带位置标记的 img；仍禁止 src，成品只保留资产 ID。
    const migrationImage = NeutralImage.extend({
      parseHTML() {
        return [
          {
            tag: `img[${LEGACY_IMAGE_POSITION}]`,
            getAttrs(element) {
              if (typeof element === "string") return false;
              const position = Number(element.getAttribute(LEGACY_IMAGE_POSITION));
              return { assetId: archivedImageIds[position], alt: element.getAttribute("alt") ?? "" };
            },
          },
        ];
      },
    });
    const container = document.createElement("div");
    container.append(fragment);
    const extensions = createNeutralRichExtensions({ images: true }).map((extension) =>
      extension.name === "image" ? migrationImage : extension
    );
    const result = generateJSON(container.innerHTML, extensions) as RichTextDocument;
    readNeutralRichText(result, mediaSchema, true);
    if (JSON.stringify(neutralImageIds(result)) !== JSON.stringify([...new Set(archivedImageIds)])) {
      throw new Error("当前段落结构无法保留全部原图位置，请人工核对，不会插入部分图片。");
    }
    return { document: result, imageCount: images.length };
  }
  images.forEach((image, index) => {
    const marker = document.createElement("span");
    const alt = image.getAttribute("alt");
    marker.textContent = `[原图 ${index + 1}${alt ? `：${alt}` : ""}]`;
    image.replaceWith(marker);
  });
  const container = document.createElement("div");
  container.append(fragment);
  const result = generateJSON(container.innerHTML, createNeutralRichExtensions());
  readNeutralRichText(result);
  return { document: result as RichTextDocument, imageCount: images.length };
}

/** 经 Schema 校验和 DOMPurify 的本地 HTML 表达；不是任何平台的可发送载荷。 */
export function neutralRichTextHtml(value: RichTextDocument, allowImages = false): string {
  if (!DOMPurify.sanitize) throw new Error("当前环境不能进行安全导出，请下载原文 JSON。");
  readNeutralRichText(value, allowImages ? mediaSchema : schema, allowImages);
  return DOMPurify.sanitize(generateHTML(value, createNeutralRichExtensions({ images: allowImages })), {
    ALLOWED_TAGS: TAGS,
    ALLOWED_ATTR: HTML_ATTRS,
    ALLOW_DATA_ATTR: false,
    ALLOW_ARIA_ATTR: false,
  });
}
