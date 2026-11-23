import { defineAsyncComponent, type Component } from "vue";
import type { CreationContentType } from "@/entities/content";
import { neutralRichTextHasText } from "@/features/content/rich-editor";
import type { ContentDocument } from "../api/content-revision.api";
import { emptyCreativeDocument, emptyCreativeGallery } from "../lib/empty-content-document";

/** 已部署工作区宿主声明；后端不能下发可执行组件或脚本。 */
export interface ContentWorkspaceRegistration {
  contentType: CreationContentType;
  schemaVersions: readonly number[];
  presentationSubtype: string;
  kind: "article" | "gallery";
  component: Component;
  /** 未注册导出实现时不能通过通用分支猜格式。 */
  exportKind: "article" | "gallery" | null;
  hasBody: (document: ContentDocument) => boolean;
  /** 每次返回独立空稿，不读账号、模型或历史文档。 */
  initialDocument: () => ContentDocument;
}

/** 静态注册冲突即失败，未知组合明确无宿主，不降级到图文。 */
export function createContentWorkspaceRegistry(registrations: readonly ContentWorkspaceRegistration[]) {
  const keys = new Map<string, ContentWorkspaceRegistration>();
  const defaults = new Map<string, ContentWorkspaceRegistration>();
  for (const registration of registrations) {
    if (!registration.presentationSubtype || !registration.schemaVersions.length || !registration.component
      || !registration.initialDocument)
      throw new Error("内容工作区声明不完整。");
    if (defaults.has(registration.contentType)) throw new Error("内容工作区默认工厂重复。");
    defaults.set(registration.contentType, registration);
    for (const schema of registration.schemaVersions) {
      const key = `${registration.contentType}:${schema}`;
      if (!Number.isInteger(schema) || schema <= 0 || keys.has(key))
        throw new Error("内容工作区注册重复或版本不合法。");
      keys.set(key, registration);
    }
  }
  function preparation(type: string, subtype?: string | null) {
    const registration = defaults.get(type);
    return registration && (subtype == null || subtype === registration.presentationSubtype) ? registration : null;
  }
  for (const registration of registrations) {
    const initial = registration.initialDocument();
    if (initial.contentType !== registration.contentType || !registration.schemaVersions.includes(initial.schemaVersion)
      || (initial.presentationSubtype != null && initial.presentationSubtype !== registration.presentationSubtype))
      throw new Error("内容工作区空稿与注册契约不符。");
  }
  return {
    supports: (type: string, subtype?: string | null) => Boolean(preparation(type, subtype)),
    createDocument(type: CreationContentType, subtype?: string | null): ContentDocument {
      const registration = preparation(type, subtype);
      if (!registration) throw new Error("当前内容形式或表现子型没有可用工作区。");
      const document: ContentDocument = structuredClone(registration.initialDocument());
      if (subtype != null) document.presentationSubtype = subtype;
      return document;
    },
    resolve(document: unknown): ContentWorkspaceRegistration | null {
      if (!document || typeof document !== "object") return null;
      const value = document as { contentType?: unknown; schemaVersion?: unknown; presentationSubtype?: unknown };
      if (typeof value.contentType !== "string" || !Number.isInteger(value.schemaVersion)) return null;
      const registration = keys.get(`${value.contentType}:${value.schemaVersion}`);
      if (!registration || (value.presentationSubtype != null && value.presentationSubtype !== registration.presentationSubtype))
        return null;
      return registration;
    },
  };
}

/** 只有图文/图片真实组件；音视频后续按真实工作区契约注册。 */
export const contentWorkspaceRegistry = createContentWorkspaceRegistry([
  {
    contentType: "article",
    schemaVersions: [1, 2, 3],
    presentationSubtype: "richArticle",
    kind: "article",
    component: defineAsyncComponent(() => import("../ui/CreativeArticleDocument.vue").then((module) => module.default)),
    exportKind: "article",
    initialDocument: emptyCreativeDocument,
    hasBody: (document) => document.contentType === "article" && (document.schemaVersion === 1
      ? Boolean(document.markdown.trim())
      : neutralRichTextHasText(document.richText, document.schemaVersion === 3)),
  },
  {
    contentType: "image",
    schemaVersions: [4],
    presentationSubtype: "imageGallery",
    kind: "gallery",
    component: defineAsyncComponent(() => import("../ui/CreativeGalleryDocument.vue").then((module) => module.default)),
    exportKind: "gallery",
    initialDocument: emptyCreativeGallery,
    hasBody: (document) => document.contentType === "image" && document.media.length > 0,
  },
]);

/** 成品条件由已选择宿主判断；未知文档不允许冻结或生成。 */
export function contentDocumentHasBody(document: ContentDocument): boolean {
  return contentWorkspaceRegistry.resolve(document)?.hasBody(document) ?? false;
}
