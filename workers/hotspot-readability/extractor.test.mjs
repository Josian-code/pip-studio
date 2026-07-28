import assert from "node:assert/strict";
import test from "node:test";

import { extractReadable } from "./extractor.mjs";

test("extracts readable article content without fetching the source URL", () => {
  const paragraph = "这是用于验证 Mozilla Readability 正文抽取的内容。".repeat(20);
  const result = extractReadable(
    "https://news.example.com/posts/42",
    `<html lang="zh-CN"><head><title>测试文章</title></head><body><article><h1>测试文章</h1><p>${paragraph}</p><img src="/cover.jpg"></article></body></html>`
  );

  assert.ok(result);
  assert.equal(result.title, "测试文章");
  assert.match(result.textContent, /Readability/);
  assert.match(result.content, /cover\.jpg/);
  assert.equal(result.version, "mozilla-readability-0.6.0");
});

test("returns null when no readable body exists", () => {
  assert.equal(
    extractReadable("https://news.example.com/empty", "<html><body></body></html>"),
    null
  );
});
