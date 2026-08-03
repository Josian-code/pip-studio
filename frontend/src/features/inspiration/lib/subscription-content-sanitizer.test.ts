import { describe, expect, it } from "vitest";

import {
  disableEmbeddedMediaAutoplay,
  renderSubscriptionContentHtml,
  sanitizeSubscriptionContent,
  subscriptionContentMediaUrls,
} from "./subscription-content-sanitizer";

describe("sanitizeSubscriptionContent", () => {
  it("removes executable markup and keeps readable article content", () => {
    const sanitized = sanitizeSubscriptionContent(
      '<p onclick="alert(1)">正文</p><script>alert(2)</script><a href="https://example.com">原文</a>'
    );

    expect(sanitized).toContain("<p>正文</p>");
    expect(sanitized).toContain("https://example.com");
    expect(sanitized).not.toContain("onclick");
    expect(sanitized).not.toContain("<script");
  });

  it("decodes feed entities while preserving the original rich structure", () => {
    const html = renderSubscriptionContentHtml(
      "<blockquote>&#34;I am Giorgia&#34;</blockquote><p>They can&#39;t take it away from me<br />Next line</p>",
      "html"
    );

    expect(html).toContain('<blockquote>"I am Giorgia"</blockquote>');
    expect(html).toContain("They can't take it away from me<br>Next line");
  });

  it("keeps playable media and collects embedded URLs without executable markup", () => {
    const source = `
      <video autoplay src="https://cdn.example.com/demo.mp4" poster="https://cdn.example.com/demo.jpg"></video>
      <audio autoplay><source src="https://cdn.example.com/demo.mp3" type="audio/mpeg"></audio>
      <script>alert(1)</script>
    `;
    const html = renderSubscriptionContentHtml(source, "html");

    expect(html).toContain("<video");
    expect(html).toContain("controls");
    expect(html).toContain("<audio");
    expect(html).not.toContain("autoplay");
    expect(html).not.toContain("script");
    expect(subscriptionContentMediaUrls(source, "html")).toEqual(
      expect.arrayContaining([
        "https://cdn.example.com/demo.mp4",
        "https://cdn.example.com/demo.jpg",
        "https://cdn.example.com/demo.mp3",
      ])
    );
  });

  it("disables autoplay in an embedded player opened in content detail", () => {
    const source = disableEmbeddedMediaAutoplay(
      "https://player.example.com/embed/demo?autoplay=true&muted=true&quality=hd"
    );

    expect(source).toContain("autoplay=0");
    expect(source).toContain("quality=hd");
    expect(source).not.toContain("muted=true");
  });

  it("renders markdown with a mature parser and sanitizes generated html", () => {
    const html = renderSubscriptionContentHtml(
      "## 标题\n\n- 第一项\n- 第二项\n\n<script>alert(1)</script>",
      "markdown"
    );

    expect(html).toContain("<h2>标题</h2>");
    expect(html).toContain("<li>第一项</li>");
    expect(html).not.toContain("script");
    expect(html).not.toContain("alert");
  });

  it("renders historical content whose format was not recorded", () => {
    expect(renderSubscriptionContentHtml("<p>历史正文</p>", "none")).toContain("<p>历史正文</p>");
  });

  it("unwraps CDATA and detects html even when historical data declares text", () => {
    const html = renderSubscriptionContentHtml(
      "<![CDATA[<p>雪球正文 <strong>重点</strong></p><script>alert(1)</script>]]>",
      "text"
    );

    expect(html).toContain("<p>雪球正文 <strong>重点</strong></p>");
    expect(html).not.toContain("CDATA");
    expect(html).not.toContain("script");
  });
});
