import assert from "node:assert/strict";
import test from "node:test";

import { isBlockedAddress, safeHttpUrl } from "./security.mjs";

test("private and metadata ranges are blocked", () => {
  assert.equal(isBlockedAddress("127.0.0.1"), true);
  assert.equal(isBlockedAddress("10.0.0.1"), true);
  assert.equal(isBlockedAddress("169.254.169.254"), true);
  assert.equal(isBlockedAddress("198.18.0.43"), true);
  assert.equal(isBlockedAddress("198.18.0.43", { allowFakeIpNetwork: true }), false);
  assert.equal(isBlockedAddress("::1"), true);
  assert.equal(isBlockedAddress("fc00::1"), true);
  assert.equal(isBlockedAddress("8.8.8.8"), false);
});

test("only credential-free http URLs are accepted", () => {
  assert.equal(safeHttpUrl("file:///etc/passwd"), null);
  assert.equal(safeHttpUrl("https://user:pass@example.com"), null);
  assert.equal(safeHttpUrl("https://example.com/path")?.hostname, "example.com");
});
