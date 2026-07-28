import { copyNodeContentsNative, hasCopyableContent } from "@/features/content/rich-editor";

import { plainTextFromHtml, safeArticleDownloadName, triggerBrowserDownload } from "../../lib/download";
import { buildHtmlDownloadPackage } from "../../lib/htmlDownloadPackage";
import { fallbackHtmlDownloadDocument as buildFallbackHtmlDownloadDocument } from "../../lib/previewDownloadDocument";
import { usableTemplateComponents } from "../../lib/templateComponentMatching";
import type { UsableTemplateComponentOptions } from "../../lib/templateComponentMatching";

type TemplatePackLike = {
  components?: unknown | undefined;
};

type NotifyLike = {
  error?: ((message: string) => void) | undefined;
  success?: ((message: string) => void) | undefined;
  warning?: ((message: string) => void) | undefined;
};

type ArticleExportStreamLike = {
  articleId?: unknown | undefined;
  articleTitle?: unknown | undefined;
  contentFormat?: unknown | undefined;
  markdown?: unknown | undefined;
  persistedTitle?: unknown | undefined;
};

export type PreviewDownloadDocumentOptions = {
  getTableHeaderBackground?: (() => unknown) | undefined;
  getTemplatePack?: (() => TemplatePackLike | null) | undefined;
  getTitle?: (() => unknown) | undefined;
  isHtmlStreamMode?: (() => unknown) | undefined;
};

export type ArticleContentExportOptions = {
  commitInlineEdit?: (() => void) | undefined;
  getDisplayTitle?: (() => unknown) | undefined;
  getFallbackHtmlDocument?: ((fragment: unknown) => string) | undefined;
  getPreviewDocument?: (() => Document | null) | undefined;
  getPreviewWindow?: (() => Window | null) | undefined;
  hasActiveInlineEdit?: (() => boolean) | undefined;
  notify?: NotifyLike | undefined;
  stream?: ArticleExportStreamLike | null | undefined;
};

type TemplateComponentListOptions = UsableTemplateComponentOptions;

export function usePreviewDownloadDocument(options: PreviewDownloadDocumentOptions = {}) {
  const getTemplatePack = options.getTemplatePack || (() => null);
  const getTitle = options.getTitle || (() => "公众号文章");
  const isHtmlStreamMode = options.isHtmlStreamMode || (() => false);
  const getTableHeaderBackground = options.getTableHeaderBackground || (() => "");

  function templateComponentList(listOptions: TemplateComponentListOptions = {}) {
    const pack = getTemplatePack();
    const components = Array.isArray(pack?.components) ? pack.components : [];
    return usableTemplateComponents(components, listOptions);
  }

  function fallbackHtmlDocument(fragment: unknown) {
    return buildFallbackHtmlDownloadDocument({
      fragment,
      title: getTitle() || "公众号文章",
      isHtmlStreamMode: isHtmlStreamMode(),
      components: templateComponentList({ includeSynthetic: true }),
      tableHeaderBackground: getTableHeaderBackground(),
    });
  }

  return {
    fallbackHtmlDocument,
    templateComponentList,
  };
}

export function useArticleContentExport(options: ArticleContentExportOptions = {}) {
  const stream = options.stream;
  const getPreviewDocument = options.getPreviewDocument || (() => null);
  const getPreviewWindow = options.getPreviewWindow || (() => null);
  const hasActiveInlineEdit = options.hasActiveInlineEdit || (() => false);
  const commitInlineEdit = options.commitInlineEdit || (() => {});
  const getDisplayTitle = options.getDisplayTitle || (() => "");
  const getFallbackHtmlDocument = options.getFallbackHtmlDocument || ((fragment) => String(fragment || ""));
  const notify = options.notify || {};

  function commitActiveInlineEdit() {
    if (hasActiveInlineEdit()) {
      commitInlineEdit();
    }
  }

  function currentPreviewHtmlDocument() {
    const doc = getPreviewDocument();
    if (doc?.documentElement?.outerHTML) {
      return `<!doctype html>\n${doc.documentElement.outerHTML}`;
    }
    return getFallbackHtmlDocument(stream?.markdown || "");
  }

  function currentDownloadName(extension: unknown) {
    return safeArticleDownloadName("", extension, {
      displayTitle: getDisplayTitle(),
      articleTitle: stream?.articleTitle,
      persistedTitle: stream?.persistedTitle,
      articleId: stream?.articleId,
    });
  }

  function copyArticleContent() {
    commitActiveInlineEdit();
    const root = getPreviewDocument()?.body || null;
    if (!hasCopyableContent(root)) {
      notify.warning?.("正文为空，暂时没有可复制的内容。");
      return false;
    }
    const copied = copyNodeContentsNative(root, {
      beforeSelect() {
        getPreviewWindow()?.focus?.();
      },
    });
    if (copied) {
      notify.success?.("正文已复制。");
      return true;
    }
    notify.error?.("复制失败，请点进正文后使用 Command+A 复制。");
    return false;
  }

  async function downloadArticleContent() {
    commitActiveInlineEdit();
    const format = stream?.contentFormat || "html";
    if (format === "html") {
      const doc = getPreviewDocument();
      const htmlSource = doc?.documentElement?.outerHTML ? doc : currentPreviewHtmlDocument();
      const bodyHtml = getPreviewDocument()?.body?.innerHTML || stream?.markdown;
      if (!plainTextFromHtml(bodyHtml)) {
        notify.warning?.("正文为空，暂时没有可下载的内容。");
        return false;
      }
      try {
        const downloadPackage = await buildHtmlDownloadPackage(htmlSource, {
          htmlFileName: currentDownloadName("html"),
        });
        triggerBrowserDownload(downloadPackage.zip, currentDownloadName("zip"), "application/zip");
        if (downloadPackage.failedImageCount) {
          notify.warning?.(`HTML 包已下载，${downloadPackage.failedImageCount} 张图片因跨域或网络限制未能写入包内。`);
        } else {
          notify.success?.(`HTML 包已下载，已包含 ${downloadPackage.imageCount} 张图片。`);
        }
      } catch {
        notify.error?.("HTML 包下载失败，请稍后重试。");
        return false;
      }
      return true;
    }

    const markdown = String(stream?.markdown || "").trim();
    if (!markdown) {
      notify.warning?.("正文为空，暂时没有可下载的内容。");
      return false;
    }
    triggerBrowserDownload(`${markdown}\n`, currentDownloadName("md"), "text/markdown;charset=utf-8");
    notify.success?.("Markdown 文件已下载。");
    return true;
  }

  return {
    copyArticleContent,
    currentDownloadName,
    currentPreviewHtmlDocument,
    downloadArticleContent,
  };
}
