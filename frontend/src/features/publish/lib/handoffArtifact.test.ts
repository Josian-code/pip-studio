import { webcrypto } from "node:crypto";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { requireHandoffArtifactBytes } from "./handoffArtifact";

const original = new TextEncoder().encode('{"attemptId":9223372036854775807,"title":"original"}');

async function checksum(bytes: Uint8Array) {
  const hash = await webcrypto.subtle.digest("SHA-256", bytes);
  return Array.from(new Uint8Array(hash), (byte) => byte.toString(16).padStart(2, "0")).join("");
}

describe("original handoff manifest bytes", () => {
  beforeEach(() => vi.stubGlobal("crypto", webcrypto));
  afterEach(() => vi.unstubAllGlobals());

  it("checks original bytes without parsing a bigint or reencoding JSON", async () => {
    const blob = new Blob([original], { type: "application/json" });
    await expect(requireHandoffArtifactBytes(blob, await checksum(original))).resolves.toBeUndefined();
    expect(Array.from(new Uint8Array(await blob.arrayBuffer()))).toEqual(Array.from(original));
  });

  it("rejects an HTTP-success JSON error instead of downloading it as the manifest", async () => {
    const blob = new Blob(['{"code":403,"message":"forbidden"}'], { type: "application/json" });
    await expect(requireHandoffArtifactBytes(blob, await checksum(original))).rejects.toThrow();
  });

  it.each([
    new Blob([], { type: "application/json" }),
    new Blob([original], { type: "text/plain" }),
    new Blob([new Uint8Array(2_000_001)], { type: "application/json" }),
  ])("rejects missing, wrong-type or oversized material", async (blob) => {
    await expect(requireHandoffArtifactBytes(blob, await checksum(original))).rejects.toThrow();
  });

  it("does not degrade to an unchecked download when WebCrypto is unavailable", async () => {
    vi.stubGlobal("crypto", {});
    await expect(requireHandoffArtifactBytes(new Blob([original], { type: "application/json" }), "a".repeat(64)))
      .rejects.toThrow();
  });
});
