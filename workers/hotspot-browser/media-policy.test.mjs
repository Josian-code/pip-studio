import assert from "node:assert/strict";
import test from "node:test";

import { hasReadableBrowserMedia } from "./media-policy.mjs";

test("browser media policy accepts content media and rejects cover-only payloads", () => {
  assert.equal(hasReadableBrowserMedia([
    { type: "image", sourceUrl: "https://cdn.example.com/cover.jpg", source: "page_cover" },
  ]), false);
  assert.equal(hasReadableBrowserMedia([
    { type: "image", sourceUrl: "https://cdn.example.com/body.jpg", source: "page_browser" },
  ]), true);
  assert.equal(hasReadableBrowserMedia([
    { type: "video", sourceUrl: "https://cdn.example.com/video.m3u8", source: "page_browser" },
  ]), true);
  assert.equal(hasReadableBrowserMedia([
    { type: "audio", sourceUrl: "javascript:alert(1)", source: "page_browser" },
  ]), false);
});
