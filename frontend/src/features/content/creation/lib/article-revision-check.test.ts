import { expect, it } from "vitest";
import type { ContentDocument } from "../api/content-revision.api";
import { changedArticleDetails } from "./article-revision-check";

function draft(...parts: string[]): ContentDocument {
  return {
    schemaVersion: 2, contentType: "article", presentationSubtype: "richArticle", title: "夜读",
    summary: "", markdown: "", media: [], richText: { type: "doc", content: [
      { type: "paragraph", content: parts.map((text) => ({ type: "text", text })) },
    ] },
  };
}

it("合并跨样式的时间，不把冒号宽度和普通措辞改动标成事实变化", () => {
  const before = draft("总馆仅周五预计开放至21", "：00。");
  expect(changedArticleDetails(before, draft("总馆仅周五预计开放到21:00。"))).toEqual([]);
  const changes = changedArticleDetails(before, draft("总馆每天开放到21:00。"));
  expect(changes).toEqual([{ index: 0, before: "总馆仅周五预计开放至21：00。", after: "总馆每天开放到21:00。" }]);
  expect(changedArticleDetails(before, draft("总馆仅周五预计开放至20:30。"))).toHaveLength(1);
  expect(changedArticleDetails(undefined, before)).toEqual([]);
});
