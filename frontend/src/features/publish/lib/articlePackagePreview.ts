import DOMPurify from "dompurify";
import type { PublishArticlePreview, PublishPackageReview } from "../api/publish-plan.api";

/** 平台投影只在无脚本 iframe 中展示；内部图片占位符必须逐个由冻结清单兑现。 */
export function articlePackageDocument(preview: PublishArticlePreview, urls: Map<string, string>) {
  return frozenArticleDocument(preview.title, preview.contentHtml, preview.images, urls);
}

/** 仅对具备完整正文字段和标准冻结图片角色的非微信图文包提供审阅预览。 */
export function reviewedArticleDocument(review: PublishPackageReview, urls: Map<string, string>) {
  const article = review.articleHtmlPreview;
  if (!article || review.images.some((image) =>
    !["cover", "inlineImages"].includes(image.role))) {
    throw new Error("此场景的冻结正文或图片角色尚未接入完整预览，不能确认提交。");
  }
  return frozenArticleDocument(article.title, article.contentHtml, review.images, urls);
}

function frozenArticleDocument(title: string, contentHtml: string,
  images: Array<{ role: string; position: number; assetId: string }>, urls: Map<string, string>) {
  if (!DOMPurify.sanitize) throw new Error("当前环境不能安全展示发布包。");
  const parsed = new DOMParser().parseFromString(contentHtml, "text/html");
  const inline = images.filter((image) => image.role === "inlineImages");
  const nodes = [...parsed.body.querySelectorAll("img")];
  if (nodes.length !== inline.length) throw new Error("包预览与冻结图片清单不一致，请重新读取。");
  nodes.forEach((image, index) => {
    const expected = inline[index];
    if (!expected || expected.position !== index || image.getAttribute("src") !== `pip-image:${expected.assetId}`)
      throw new Error("包预览的插图顺序发生变化，请重新读取。");
    const url = urls.get(expected.assetId);
    if (!url) throw new Error("原图片尚未读取完成，不能确认发送。");
    image.setAttribute("src", url);
  });
  const content = DOMPurify.sanitize(parsed.body.innerHTML, {
    ALLOWED_TAGS: ["p", "br", "strong", "em", "b", "i", "u", "s", "h1", "h2", "h3", "h4", "ul", "ol", "li", "blockquote", "a", "img"],
    ALLOWED_ATTR: ["href", "src", "alt", "title"],
    ALLOWED_URI_REGEXP: /^(?:(?:https?:|blob:))/i,
  });
  const doc = document.implementation.createHTMLDocument("");
  doc.title = title;
  const csp = doc.createElement("meta");
  csp.httpEquiv = "Content-Security-Policy";
  csp.content = "default-src 'none'; img-src blob:; style-src 'unsafe-inline'; base-uri 'none'; form-action 'none'";
  doc.head.append(csp);
  const style = doc.createElement("style");
  style.textContent = "body{font:16px/1.7 system-ui,sans-serif;margin:24px;color:#262626;overflow-wrap:anywhere}img{max-width:100%;height:auto}a{color:#196998}";
  doc.head.append(style);
  doc.body.innerHTML = content;
  return `<!doctype html>${doc.documentElement.outerHTML}`;
}
