import { describe, expect, it } from "vitest";

import { sanitizeSubscriptionContent } from "./subscription-content-sanitizer";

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
});
