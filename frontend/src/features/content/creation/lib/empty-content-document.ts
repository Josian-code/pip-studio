import type { ContentDocument } from "../api/content-revision.api";

/** 空工作稿可手工编辑，不依赖模型可用或平台连接。 */
export function emptyCreativeDocument(): ContentDocument {
  return {
    schemaVersion: 3,
    contentType: "article",
    presentationSubtype: null,
    title: "",
    summary: "",
    markdown: "",
    richText: { type: "doc", content: [{ type: "paragraph" }] },
    media: [],
  };
}

/** 图片组工作稿只保存原件引用；平台首图规则不写回母稿。 */
export function emptyCreativeGallery(): ContentDocument {
  return {
    schemaVersion: 4,
    contentType: "image",
    presentationSubtype: "imageGallery",
    title: "",
    summary: "",
    markdown: "",
    media: [],
  };
}
