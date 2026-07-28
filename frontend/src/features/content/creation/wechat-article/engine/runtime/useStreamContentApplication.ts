import { extractHtmlTitle, separateLeadingTitleFromContent } from "../../lib/contentTitle";
import {
  normalizedIncomingStreamBody as normalizeIncomingStreamBodyContent,
  shouldApplyFinalStreamContent as shouldApplyFinalStreamContentBody,
} from "../../lib/streamContent";
import type { ArticleFormState } from "./articleCreationRuntimeTypes";
import type { StreamTypingCompleteEvent } from "./useStreamTypingQueue";
import { useStreamTypingQueue } from "./useStreamTypingQueue";

type ArticleId = string | number | null;
type StreamContentApplicationState = {
  articleId?: ArticleId | undefined;
  articleTitle?: string | undefined;
  contentFormat?: string | undefined;
  markdown: string;
  persistedTitle?: string | undefined;
  rawContent?: string | undefined;
};
export type StreamContentApplicationForm = Pick<
  ArticleFormState,
  "contentFormat" | "templateKey" | "templateKind" | "themeName"
>;
export interface StreamContentOptionOverrides {
  [key: string]: unknown;
}

export type StreamContentApplicationOptions = {
  form?: Partial<StreamContentApplicationForm> | undefined;
  handleStreamEvent?: ((event: StreamTypingCompleteEvent) => void) | undefined;
  normalizeHtmlSource?: ((html: string, title: string) => string) | undefined;
  renderStreamingHtmlFragment?: ((html: string) => void) | undefined;
  setShouldAutoScroll?: ((value: boolean) => void) | undefined;
  stream?: StreamContentApplicationState | undefined;
  syncArticleRoute?: ((articleId: number) => Promise<unknown> | unknown) | undefined;
};
type FinalStreamContentOptions = {
  force?: unknown | undefined;
  restart?: unknown | undefined;
  typewriter?: unknown | undefined;
};

export function useStreamContentApplication(options: StreamContentApplicationOptions = {}) {
  const {
    stream = { markdown: "" },
    form = {},
    normalizeHtmlSource = (html: string) => html,
    renderStreamingHtmlFragment = () => {},
    setShouldAutoScroll = () => {},
    syncArticleRoute,
    handleStreamEvent = () => {},
  } = options;

  let lastSyncedArticleId: number | null = null;

  function applyStreamArticleId(articleId: unknown): number | null {
    const nextArticleId = Number(articleId || 0);
    if (!Number.isFinite(nextArticleId) || nextArticleId <= 0) return null;
    stream.articleId = nextArticleId;
    if (lastSyncedArticleId !== nextArticleId) {
      lastSyncedArticleId = nextArticleId;
      Promise.resolve(syncArticleRoute?.(nextArticleId)).catch(() => {});
    }
    return nextArticleId;
  }

  function applyStreamText(content: unknown, format = stream.contentFormat || "markdown") {
    const incomingContent = String(content || "");
    if (!incomingContent.trim() && stream.markdown.trim()) {
      return;
    }
    stream.rawContent = incomingContent;
    stream.contentFormat = format || "markdown";
    if (stream.contentFormat === "html") {
      const normalizedHtml = normalizeHtmlSource(incomingContent, stream.articleTitle || stream.persistedTitle || "");
      if (!normalizedHtml.trim() && stream.markdown.trim()) {
        return;
      }
      const extractedTitle = extractHtmlTitle(normalizedHtml, stream.articleTitle || stream.persistedTitle || "");
      if (extractedTitle) {
        stream.articleTitle = extractedTitle;
      }
      setShouldAutoScroll(true);
      stream.markdown = normalizedHtml;
      renderStreamingHtmlFragment(normalizedHtml);
      return;
    }
    const normalized = separateLeadingTitleFromContent(
      incomingContent,
      stream.contentFormat,
      stream.articleTitle || stream.persistedTitle || ""
    );
    if (normalized.title) {
      stream.articleTitle = normalized.title;
    }
    setShouldAutoScroll(true);
    stream.markdown = normalized.body;
  }

  const streamTyping = useStreamTypingQueue({
    stream,
    defaultFormat: () => form.contentFormat || stream.contentFormat || "markdown",
    applyText: (content: unknown, format: string) => applyStreamText(content, format),
    onPendingComplete: (event: StreamTypingCompleteEvent) => handleStreamEvent(event),
  });

  function streamContentOptions(extra: StreamContentOptionOverrides = {}) {
    return {
      currentBody: stream.markdown,
      currentFormat: stream.contentFormat,
      normalizeHtmlSource: (raw: string, title: unknown) => normalizeHtmlSource(raw, String(title || "")),
      separateLeadingTitle: (raw: string, format: unknown, title: unknown) =>
        separateLeadingTitleFromContent(raw, String(format || ""), String(title || "")),
      title: stream.articleTitle || stream.persistedTitle || "",
      ...extra,
    };
  }

  function normalizedIncomingStreamBody(content: unknown = "", format = stream.contentFormat || "markdown") {
    return normalizeIncomingStreamBodyContent(content, format, streamContentOptions());
  }

  function shouldApplyFinalStreamContent(
    content: unknown = "",
    format = stream.contentFormat || "markdown",
    finalOptions: FinalStreamContentOptions = {}
  ) {
    return shouldApplyFinalStreamContentBody(content, format, streamContentOptions(finalOptions));
  }

  function applyFinalStreamContent(
    content: unknown = "",
    format = stream.contentFormat || "markdown",
    finalOptions: FinalStreamContentOptions = {}
  ) {
    const nextFormat = format || stream.contentFormat || "markdown";
    if (!shouldApplyFinalStreamContent(content, nextFormat, finalOptions)) return "";
    const finalBody = normalizedIncomingStreamBody(content, nextFormat).trim();
    if (finalOptions.typewriter) {
      streamTyping.queueContent(finalBody, nextFormat, { restart: Boolean(finalOptions.restart) });
    } else {
      streamTyping.flushContent(finalBody, nextFormat);
    }
    return finalBody;
  }

  return {
    applyFinalStreamContent,
    applyStreamArticleId,
    applyStreamText,
    normalizedIncomingStreamBody,
    shouldApplyFinalStreamContent,
    streamTyping,
  };
}
