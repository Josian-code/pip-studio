import { Readability } from "@mozilla/readability";
import { JSDOM } from "jsdom";

/** 只解析调用方已经抓取的 HTML，不执行任何来源网络请求。 */
export function extractReadable(url, html) {
  const dom = new JSDOM(html, { url, contentType: "text/html" });
  try {
    const article = new Readability(dom.window.document, {
      keepClasses: false,
      charThreshold: 80,
    }).parse();
    if (!article?.content || !article?.textContent?.trim()) return null;
    return {
      title: cleanText(article.title),
      byline: cleanText(article.byline),
      excerpt: cleanText(article.excerpt),
      content: article.content,
      textContent: article.textContent,
      siteName: cleanText(article.siteName),
      lang: cleanText(article.lang),
      length: Number(article.length || article.textContent.length || 0),
      version: "mozilla-readability-0.6.0",
    };
  } finally {
    dom.window.close();
  }
}

function cleanText(value) {
  return String(value || "").replace(/\s+/g, " ").trim();
}
