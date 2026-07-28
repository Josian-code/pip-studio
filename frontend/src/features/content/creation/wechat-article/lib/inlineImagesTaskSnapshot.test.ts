import { describe, expect, it } from "vitest";

import {
  inlineImageArticleHtmlContent,
  inlineImagesStillPending,
  normalizeInlineImagesInfo,
  normalizeInlineImagesTaskOutput,
} from "./inlineImagesTaskSnapshot";

describe("inline image task snapshot", () => {
  it("normalizes raw inline image task output to lower camel case", () => {
    const output = normalizeInlineImagesTaskOutput({
      inline_images: {
        generated: 1,
        html_content: "<p>配图正文</p>",
        items: [{ image_id: "img-1", status: "completed" }],
        status: "completed",
        task_id: "task-1",
      },
      partial_content: "<p>实时正文</p>",
    });

    expect(output).toMatchObject({
      inlineImages: {
        generated: 1,
        htmlContent: "<p>配图正文</p>",
        items: [{ imageId: "img-1", status: "completed" }],
        status: "completed",
        taskId: "task-1",
      },
      partialContent: "<p>实时正文</p>",
    });
    const items = output.inlineImages?.["items"] as Array<Record<string, unknown>>;
    expect(output.inlineImages).not.toHaveProperty("html_content");
    expect(output.inlineImages).not.toHaveProperty("task_id");
    expect(items?.[0]).not.toHaveProperty("image_id");
  });

  it("normalizes inline image info received directly from stream events", () => {
    const info = normalizeInlineImagesInfo({
      html_content: "<p>正文</p>",
      items: [{ image_id: "img-2" }],
      planned: 3,
      task_id: "task-2",
    });

    expect(info).toMatchObject({
      htmlContent: "<p>正文</p>",
      items: [{ imageId: "img-2" }],
      planned: 3,
      taskId: "task-2",
    });
    expect(info).not.toHaveProperty("html_content");
    expect(info).not.toHaveProperty("task_id");
  });

  it("reads article html content from raw and normalized snapshots", () => {
    expect(inlineImageArticleHtmlContent({ html_content: "<p>raw</p>" })).toBe("<p>raw</p>");
    expect(inlineImageArticleHtmlContent({ htmlContent: "<p>normalized</p>" })).toBe("<p>normalized</p>");
  });

  it("detects pending inline image generation by status or counters", () => {
    expect(inlineImagesStillPending({ status: "running" })).toBe(true);
    expect(inlineImagesStillPending({ generated: 1, planned: 3 })).toBe(true);
    expect(inlineImagesStillPending({ failed: 1, generated: 2, planned: 3 })).toBe(false);
    expect(inlineImagesStillPending({ status: "completed" })).toBe(false);
  });
});
