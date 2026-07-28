import { BASE_PREVIEW_QUOTE_ACCENT } from "../../config";
import {
  applyPreviewBlockTypography as applyPreviewBlockTypographyWithTheme,
  normalizePreviewDocumentHeadingTypography as normalizePreviewDocumentHeadingTypographyWithTheme,
  normalizePreviewHeadingTypography as normalizePreviewHeadingTypographyWithTheme,
  previewSourceBlockHtml as previewSourceBlockHtmlWithTheme,
} from "../../lib/previewBlockTypography";

type RefLike<T = unknown> = {
  value: T;
};

type TemplateThemeColors = {
  primary?: unknown | undefined;
};

type QuoteThemeDefaults = {
  accent?: unknown | undefined;
};

export type PreviewTypographyBridgeOptions = {
  getHeadingTags?: (() => string[]) | undefined;
  previewQuoteThemeDefaults?: RefLike<QuoteThemeDefaults | null | undefined>;
  selectedTemplateThemeColors?: RefLike<TemplateThemeColors | null | undefined>;
};

export function useNewArticlePreviewTypographyBridge(options: PreviewTypographyBridgeOptions = {}) {
  const selectedTemplateThemeColors = options.selectedTemplateThemeColors || { value: null };
  const previewQuoteThemeDefaults = options.previewQuoteThemeDefaults;
  const getHeadingTags = options.getHeadingTags || (() => undefined);

  function previewTypographyOptions() {
    return {
      primaryColor: selectedTemplateThemeColors?.value?.primary || "",
      quoteAccent: previewQuoteThemeDefaults?.value?.accent || "",
      fallbackAccent: BASE_PREVIEW_QUOTE_ACCENT,
      headingTags: getHeadingTags(),
    };
  }

  function normalizePreviewHeadingTypography(root: unknown) {
    return normalizePreviewHeadingTypographyWithTheme(root, previewTypographyOptions());
  }

  function normalizePreviewDocumentHeadingTypography(srcdoc: unknown) {
    return normalizePreviewDocumentHeadingTypographyWithTheme(srcdoc, previewTypographyOptions());
  }

  function applyPreviewBlockTypography(node: unknown, tagName: unknown) {
    return applyPreviewBlockTypographyWithTheme(node, tagName, previewTypographyOptions());
  }

  function previewSourceBlockHtml(tagName: unknown, innerHtml: unknown) {
    return previewSourceBlockHtmlWithTheme(tagName, innerHtml, previewTypographyOptions());
  }

  return {
    applyPreviewBlockTypography,
    normalizePreviewDocumentHeadingTypography,
    normalizePreviewHeadingTypography,
    previewSourceBlockHtml,
  };
}
