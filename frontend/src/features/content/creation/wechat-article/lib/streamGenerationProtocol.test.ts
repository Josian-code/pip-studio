import { describe, expect, it } from "vitest";

import { normalizeStreamGenerationEvent, normalizeStreamTaskSnapshot } from "./streamGenerationProtocol";

describe("stream generation protocol", () => {
  it("normalizes raw stream events to lower camel case", () => {
    const event = normalizeStreamGenerationEvent({
      article_id: 12,
      composite_score: 31,
      content_format: "html",
      content_plan: { steps: [] },
      inline_images: { status: "running" },
      quality_distribution: { human: 0.7 },
      quality_humanizer: { label: "自然" },
      quality_label: "疑似 AI",
      quality_paragraphs: [{ index: 1 }],
      quality_sections: [{ title: "开头" }],
      task_id: "task-1",
      type: "complete",
    });

    expect(event).toMatchObject({
      articleId: 12,
      compositeScore: 31,
      contentFormat: "html",
      contentPlan: { steps: [] },
      inlineImages: { status: "running" },
      qualityDistribution: { human: 0.7 },
      qualityHumanizer: { label: "自然" },
      qualityLabel: "疑似 AI",
      qualityParagraphs: [{ index: 1 }],
      qualitySections: [{ title: "开头" }],
      taskId: "task-1",
      type: "complete",
    });
    expect(event).not.toHaveProperty("article_id");
    expect(event).not.toHaveProperty("quality_label");
    expect(event).not.toHaveProperty("task_id");
  });

  it("prefers content item id over internal article id", () => {
    const event = normalizeStreamGenerationEvent({
      article_id: 12,
      contentItemId: 34,
      type: "complete",
    });

    expect(event).toMatchObject({
      articleId: 34,
      contentItemId: 34,
      type: "complete",
    });
    expect(event).not.toHaveProperty("article_id");

    const snapshot = normalizeStreamTaskSnapshot({
      task: {
        article_id: 12,
        content_item_id: 34,
        id: "task-1",
        output: {
          article_id: 12,
          content_item_id: 34,
        },
        status: "completed",
      },
    });

    expect(snapshot.output).toMatchObject({
      articleId: 34,
      contentItemId: 34,
    });
    expect(snapshot.task).toMatchObject({
      articleId: 34,
      contentItemId: 34,
    });
  });

  it("normalizes task snapshot article, output and quality payloads", () => {
    const snapshot = normalizeStreamTaskSnapshot({
      article: {
        content_plan: { outline: [] },
        html_content: "<p>正文</p>",
        id: "article-1",
        markdown_content: "# 标题",
        quality: {
          composite_score: 24,
          detection_source: "rule",
          label: "AI 味偏高",
          llm_detection: {
            diagnosis_source: "llm_primary",
          },
          score_source: "llm_primary",
        },
        source_payload: {
          content_format: "html",
          content_plan: { source: true },
        },
        title: "标题",
      },
      task: {
        article_id: "article-1",
        id: "task-1",
        output: {
          composite_score: 24,
          partial_content: "<p>实时正文</p>",
          quality_label: "AI 味偏高",
        },
        status: "completed",
      },
    });

    expect(snapshot).toMatchObject({
      article: {
        contentPlan: { outline: [] },
        htmlContent: "<p>正文</p>",
        id: "article-1",
        markdownContent: "# 标题",
        quality: {
          compositeScore: 24,
          detectionSource: "rule",
          label: "AI 味偏高",
          llmDetection: {
            diagnosisSource: "llm_primary",
          },
          scoreSource: "llm_primary",
        },
        sourcePayload: {
          contentFormat: "html",
          contentPlan: { source: true },
        },
        title: "标题",
      },
      output: {
        compositeScore: 24,
        partialContent: "<p>实时正文</p>",
        qualityLabel: "AI 味偏高",
      },
      task: {
        articleId: "article-1",
        id: "task-1",
        status: "completed",
      },
    });
  });
});
