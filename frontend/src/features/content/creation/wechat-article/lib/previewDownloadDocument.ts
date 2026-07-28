import { escapeDownloadHtmlText } from "./download";
import {
  completeOpenStreamingTables,
  renderStreamingFragmentWithTemplateComponents,
} from "./streamingTemplateRendering";

const DEFAULT_TABLE_HEADER_BACKGROUND = "linear-gradient(135deg, #5e5ce6 0%, #5e5ce6 100%)";

type FallbackHtmlDownloadDocumentOptions = {
  title?: unknown | undefined;
  isHtmlStreamMode?: unknown | undefined;
  fragment?: unknown | undefined;
  components?: unknown[] | undefined;
  tableHeaderBackground?: unknown | undefined;
};

export function streamingPreviewCss(tableHeaderBackground: unknown = DEFAULT_TABLE_HEADER_BACKGROUND): string {
  const headerBackground = String(tableHeaderBackground || "").trim() || DEFAULT_TABLE_HEADER_BACKGROUND;
  return `
    * { box-sizing: border-box; }
    body {
      margin: 0;
      padding: 28px 20px 40px;
      background: #ffffff;
      color: #1f2937;
      font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", "PingFang SC", "Microsoft YaHei", sans-serif;
      word-break: break-word;
    }
    article { max-width: 720px; margin: 0 auto; }
    img { max-width: 100%; height: auto; }
    table {
      width: 100%;
      border-collapse: separate;
      border-spacing: 0;
      table-layout: fixed;
      margin: 20px 0;
      overflow: hidden;
      border: 1px solid #d0d5dd;
      border-radius: 10px;
    }
    th,
    td {
      min-height: 44px;
      padding: 10px 14px;
      border: 0;
      border-right: 1px solid #d0d5dd;
      border-bottom: 1px solid #d0d5dd;
      vertical-align: middle;
      line-height: 1.7;
    }
    tr > :last-child {
      border-right: 0;
    }
    table > :last-child > tr:last-child > :is(th, td) {
      border-bottom: 0;
    }
    th {
      background: ${headerBackground};
      color: #ffffff;
      font-weight: 700;
    }
    th :where(p, span, strong, b, em, i, u, s, a, mark, code) {
      color: inherit !important;
    }
    th > p,
    td > p {
      margin: 0;
    }
  `;
}

export function fallbackHtmlDownloadDocument(options: FallbackHtmlDownloadDocumentOptions = {}): string {
  const title = String(options.title || "公众号文章").trim() || "公众号文章";
  const isHtmlStreamMode = Boolean(options.isHtmlStreamMode);
  const normalizedFragment = isHtmlStreamMode
    ? completeOpenStreamingTables(options.fragment)
    : String(options.fragment || "").trim();
  const renderedFragment = isHtmlStreamMode
    ? renderStreamingFragmentWithTemplateComponents(normalizedFragment, options.components || [])
    : normalizedFragment;
  return `<!doctype html>
<html lang="zh-CN">
<head>
  <meta charset="utf-8" />
  <meta name="viewport" content="width=device-width, initial-scale=1" />
  <title>${escapeDownloadHtmlText(title)}</title>
  <style>
${streamingPreviewCss(options.tableHeaderBackground)}
  </style>
</head>
<body>
  <article>
${renderedFragment}
  </article>
</body>
</html>
`;
}
