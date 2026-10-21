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

test("DNS cache evicts expired keys and stays bounded across many hosts", async () => {
  const { resolvePublicHttpUrl } = await import("./security.mjs");
  const cache = new Map([["expired", { expiresAt: 0, addresses: ["1.1.1.1"] }]]);
  const lookup = async () => [{ address: "1.1.1.1" }];
  for (let n = 0; n < 700; n++) await resolvePublicHttpUrl(`https://host-${n}.test`, cache, { lookup });
  assert.equal(cache.has("expired"), false);
  assert.equal(cache.size, 512);
});

test("late fake-IP replacement cannot exceed cache capacity after its key was evicted", async () => {
  const { resolvePublicHttpUrl } = await import("./security.mjs");
  const cache = new Map([["fake.test", { addresses: ["198.18.1.2"], expiresAt: Date.now() + 30000 }]]);
  let complete;
  const pending = resolvePublicHttpUrl("https://fake.test", cache, {
    resolveFakeIp: () => new Promise((resolve) => { complete = resolve; }),
  });
  await new Promise((resolve) => setImmediate(resolve));
  const lookup = async () => [{ address: "1.1.1.1" }];
  for (let n = 0; n < 520; n++) await resolvePublicHttpUrl(`https://new-${n}.test`, cache, { lookup });
  assert.equal(cache.has("fake.test"), false);
  complete(["1.1.1.1"]);
  await pending;
  assert.equal(cache.size, 512);
});
