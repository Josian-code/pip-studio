import { createHash, webcrypto } from "node:crypto";
import { afterEach, describe, expect, it, vi } from "vitest";

import { imageCommandInput } from "./imageCommandInput";

describe("sticker image command input", () => {
  afterEach(() => vi.unstubAllGlobals());

  it("freezes the trimmed prompt as a UTF-8 SHA-256 digest", async () => {
    vi.stubGlobal("crypto", webcrypto);
    const prompt = "生成一张增长主题贴图";

    expect(await imageCommandInput(`  ${prompt}  `, "1280:1707", "700")).toEqual({
      contentItemId: 700,
      promptHash: createHash("sha256").update(prompt, "utf8").digest("hex"),
      ratio: "1280:1707",
    });
  });

  it("does not start a paid request without a secure digest API", async () => {
    vi.stubGlobal("crypto", {});
    await expect(imageCommandInput("prompt", "1280:1707", null)).rejects.toThrow("安全连接");
  });

  it("freezes a high content ID without browser integer rounding", async () => {
    vi.stubGlobal("crypto", webcrypto);
    const input = await imageCommandInput("prompt", "1280:1707", "9007199254740993");

    expect(input.contentItemId).toBe("9007199254740993");
    expect(JSON.parse(JSON.stringify(input)).contentItemId).toBe("9007199254740993");
    expect((await imageCommandInput("prompt", "1280:1707", "9007199254740991")).contentItemId)
      .toBe(9007199254740991);
    await expect(imageCommandInput("prompt", "1280:1707", Number("9007199254740993")))
      .rejects.toThrow("无法无损核对");
  });
});
