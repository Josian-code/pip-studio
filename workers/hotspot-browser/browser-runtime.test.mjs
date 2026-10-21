import test from "node:test";
import assert from "node:assert/strict";
import { EventEmitter } from "node:events";
import { createBrowserRuntime, closeContext } from "./browser-runtime.mjs";

test("failed launches recover, disconnected instances are not reused", async () => {
  let launches = 0;
  const browser = new EventEmitter();
  const chromium = {
    async launchServer() {
      if (++launches === 1) throw new Error("launch_failed");
      return { wsEndpoint: () => "test", close: async () => {}, process: () => ({ kill() {} }) };
    },
    async connect() { return browser; },
  };
  const runtime = createBrowserRuntime(chromium);
  await assert.rejects(runtime.get(), /launch_failed/);
  assert.equal(runtime.healthy, false);
  assert.equal(await runtime.get(), browser);
  assert.equal(runtime.healthy, true);
  browser.emit("disconnected");
  assert.equal(runtime.healthy, false);
  await runtime.get();
  assert.equal(launches, 3);
});

test("cancelling a pending launch kills its late child rather than leaking it", async () => {
  let finish;
  let kills = 0;
  const chromium = { launchServer: () => new Promise((resolve) => { finish = resolve; }) };
  const runtime = createBrowserRuntime(chromium);
  const pending = runtime.get();
  runtime.kill();
  finish({ process: () => ({ kill() { kills++; } }) });
  await assert.rejects(pending, /browser_launch_cancelled/);
  assert.equal(kills, 1);
});

test("a failed bounded connection kills only its launch and permits retry", { timeout: 2000 }, async () => {
  let attempts = 0;
  let killed = 0;
  const runtime = createBrowserRuntime({
    async launchServer() {
      return { wsEndpoint: () => "test", close: () => new Promise(() => {}), process: () => ({ kill() { killed++; } }) };
    },
    async connect(_endpoint, options) {
      assert.equal(options.timeout, 10000);
      if (++attempts === 1) throw new Error("connection_timeout");
      return new EventEmitter();
    },
  });
  await assert.rejects(runtime.get(), /connection_timeout/);
  assert.equal(killed, 1);
  await runtime.get();
  assert.equal(runtime.healthy, true);
});

test("unresponsive context close terminates Chromium within a bounded grace", async () => {
  let killed = false;
  const start = Date.now();
  await closeContext({ browser: () => ({}), close: () => new Promise(() => {}) }, { kill() { killed = true; } });
  assert.equal(killed, true);
  assert.ok(Date.now() - start < 2000);
});

test("late context cleanup cannot kill a replacement browser", async () => {
  const browsers = [new EventEmitter(), new EventEmitter()];
  const kills = [0, 0];
  let launches = 0;
  const runtime = createBrowserRuntime({
    async launchServer() {
      const index = launches++;
      return { wsEndpoint: () => index, close: async () => {}, process: () => ({ kill() { kills[index]++; } }) };
    },
    async connect(index) { return browsers[index]; },
  });
  const previous = await runtime.get();
  runtime.kill(previous);
  const replacement = await runtime.get();
  await closeContext({ browser: () => previous, close: () => new Promise(() => {}) }, runtime);
  assert.deepEqual(kills, [1, 0]);
  assert.equal(await runtime.get(), replacement);
  assert.equal(runtime.healthy, true);
});
