import assert from "node:assert/strict";
import test from "node:test";
import http from "node:http";
import net from "node:net";
import { spawn } from "node:child_process";
import { chromium } from "playwright";
import { createEgressProxy } from "./egress-proxy.mjs";
import { createBrowserRuntime } from "./browser-runtime.mjs";
const integration = process.env.PIP_BROWSER_INTEGRATION === "true";
const listen = (server) => new Promise((resolve) => server.listen(0, "127.0.0.1", resolve));

test("real Chromium blocks redirect and script paths at the socket boundary, preserves public redirects", { skip: !integration }, async () => {
  let internalHits = 0;
  const internal = http.createServer((_, response) => { internalHits++; response.end("internal"); });
  await listen(internal);
  const privateUrl = `http://127.0.0.1:${internal.address().port}/secret`;
  const target = http.createServer((request, response) => {
    const url = new URL(request.url, "http://public.test");
    if (url.pathname === "/redirect") {
      response.writeHead(Number(url.searchParams.get("status") || 302), { location: privateUrl }).end();
    } else if (url.pathname === "/valid") {
      response.writeHead(302, { location: "/article" }).end();
    } else if (url.pathname === "/scripts") {
      response.setHeader("content-type", "text/html");
      response.end(`<iframe src="${privateUrl}"></iframe><script>
        fetch('${privateUrl}').catch(()=>{});
        const x=new XMLHttpRequest(); x.open('GET','${privateUrl}'); x.send();
        window.open('${privateUrl}');
        new WebSocket('${privateUrl.replace('http:', 'ws:')}');
        new Worker(URL.createObjectURL(new Blob(["fetch('${privateUrl}').catch(()=>{})"],{type:'text/javascript'})));
      </script><p>Public article</p>`);
    } else response.end("Public article");
  });
  await listen(target);
  const authorityLog = [];
  const upstream = http.createServer();
  upstream.on("connect", (request, socket, head) => {
    authorityLog.push(request.url);
    assert.equal(request.url, "93.184.216.34:80");
    const destination = net.connect(target.address().port, "127.0.0.1", () => {
      socket.write("HTTP/1.1 200 Connection Established\r\n\r\n");
      if (head.length) destination.write(head);
      socket.pipe(destination).pipe(socket);
    });
    socket.on("error", () => destination.destroy());
    destination.on("error", () => socket.destroy());
    socket.on("close", () => destination.destroy());
  });
  await listen(upstream);
  const guard = await createEgressProxy({ upstream: `http://127.0.0.1:${upstream.address().port}`,
    cache: new Map([["public.test", { addresses: ["93.184.216.34"], expiresAt: Date.now() + 60000 }]]) });
  const runtime = createBrowserRuntime(chromium);
  try {
    const browser = await runtime.get();
    const context = await browser.newContext({ proxy: { server: guard.url, bypass: "<-loopback>" }, serviceWorkers: "block" });
    await context.routeWebSocket("**/*", (socket) => socket.close());
    const page = await context.newPage();
    await page.goto("http://public.test/valid");
    assert.equal(await page.textContent("body"), "Public article");
    for (const status of [301, 302, 303, 307, 308]) {
      await page.goto(`http://public.test/redirect?status=${status}`).catch(() => {});
    }
    await page.goto("http://public.test/scripts", { waitUntil: "domcontentloaded" });
    await page.waitForTimeout(500);
    assert.equal(internalHits, 0);
    assert.ok(authorityLog.length > 1);
    // Browser crash must allow the next request to launch a replacement.
    await browser.close();
    assert.equal(runtime.healthy, false);
    assert.equal((await runtime.get()).isConnected(), true);
  } finally {
    runtime.kill(); guard.close(); upstream.close(); target.close(); internal.close();
  }
});

test("whole-operation timeout kills a busy renderer and releases the request slot", { skip: !integration }, async () => {
  const target = http.createServer((_, response) => {
    response.setHeader("content-type", "text/html");
    response.end("<html><script>while(true){}</script></html>");
  });
  await listen(target);
  const upstream = http.createServer();
  const sockets = new Set();
  upstream.on("connect", (_request, socket) => {
    sockets.add(socket);
    const destination = net.connect(target.address().port, "127.0.0.1", () => {
      socket.write("HTTP/1.1 200 Connection Established\r\n\r\n");
      socket.pipe(destination).pipe(socket);
    });
    socket.on("error", () => {}); destination.on("error", () => {});
    socket.on("close", () => { sockets.delete(socket); destination.destroy(); });
  });
  await listen(upstream);
  const reservation = net.createServer(); await listen(reservation);
  const port = reservation.address().port; await new Promise((resolve) => reservation.close(resolve));
  const child = spawn(process.execPath, [new URL("./server.mjs", import.meta.url).pathname], { env: {
    ...process.env, PIP_BROWSER_PORT: String(port), PIP_BROWSER_AUTH_TOKEN: "test",
    PIP_BROWSER_REQUEST_TIMEOUT_MILLIS: "3000", PIP_BROWSER_MAX_CONCURRENCY: "1",
    PIP_BROWSER_PROXY_SERVER: `http://127.0.0.1:${upstream.address().port}`,
  }, stdio: ["ignore", "pipe", "pipe"] });
  let errors = ""; child.stderr.on("data", (chunk) => { errors += chunk; });
  try {
    for (let n = 0; n < 60; n++) {
      try { await fetch(`http://127.0.0.1:${port}/health`); break; } catch { await new Promise((r) => setTimeout(r, 50)); }
    }
    const start = Date.now();
    const response = await fetch(`http://127.0.0.1:${port}/extract`, {
      method: "POST", headers: { authorization: "Bearer test", "content-type": "application/json" },
      body: JSON.stringify({ url: "http://93.184.216.34/stuck" }), signal: AbortSignal.timeout(12000),
    });
    const result = await response.json();
    assert.equal(result.error, "extract_timeout", errors);
    assert.ok(Date.now() - start < 7000);
    assert.equal((await (await fetch(`http://127.0.0.1:${port}/health`)).json()).activeRequests, 0);
  } finally {
    child.kill("SIGTERM");
    await new Promise((resolve) => child.once("exit", resolve));
    for (const socket of sockets) socket.destroy();
    upstream.close(); target.close();
  }
});

test("cancel during DNS leaves a concurrent extraction running", { skip: !integration, timeout: 20000 }, async () => {
  let rendered;
  const reached = new Promise((resolve) => { rendered = resolve; });
  const target = http.createServer((_, response) => {
    response.setHeader("content-type", "text/html");
    response.end(`<html><title>Public article</title><article><h1>Public article</h1><p>${"Complete article text with context and facts. ".repeat(70)}</p></article></html>`);
    rendered();
  });
  await listen(target);
  const upstream = http.createServer();
  const sockets = new Set();
  upstream.on("connect", (_request, socket) => {
    const destination = net.connect(target.address().port, "127.0.0.1", () => {
      socket.write("HTTP/1.1 200 Connection Established\r\n\r\n");
      socket.pipe(destination).pipe(socket);
    });
    sockets.add(socket); sockets.add(destination);
    socket.on("error", () => {}); destination.on("error", () => {});
    socket.on("close", () => { sockets.delete(socket); destination.destroy(); });
    destination.on("close", () => sockets.delete(destination));
  });
  await listen(upstream);
  const reservation = net.createServer(); await listen(reservation);
  const port = reservation.address().port; await new Promise((resolve) => reservation.close(resolve));
  const dnsFixture = `import dns from 'node:dns/promises'; const lookup=dns.lookup;
    dns.lookup=(host,options)=>host==='slow-dns.test'
      ?(console.log('dns_started'),new Promise(()=>{})):lookup(host,options);`;
  const child = spawn(process.execPath, ["--import", `data:text/javascript,${encodeURIComponent(dnsFixture)}`,
    new URL("./server.mjs", import.meta.url).pathname], { env: {
    ...process.env, PIP_BROWSER_PORT: String(port), PIP_BROWSER_AUTH_TOKEN: "test",
    PIP_BROWSER_REQUEST_TIMEOUT_MILLIS: "12000", PIP_BROWSER_MAX_CONCURRENCY: "2",
    PIP_BROWSER_MINIMUM_SETTLE_MILLIS: "3000", PIP_BROWSER_MAXIMUM_SETTLE_MILLIS: "3500",
    PIP_BROWSER_PROXY_SERVER: `http://127.0.0.1:${upstream.address().port}`,
  }, stdio: ["ignore", "pipe", "pipe"] });
  let dnsStarted;
  const pendingDns = new Promise((resolve) => { dnsStarted = resolve; });
  child.stdout.on("data", (data) => { if (data.toString().includes("dns_started")) dnsStarted(); });
  let errors = ""; child.stderr.on("data", (data) => { errors += data; });
  const endpoint = `http://127.0.0.1:${port}`;
  const extract = (url, signal) => fetch(`${endpoint}/extract`, {
    method: "POST", headers: { authorization: "Bearer test", "content-type": "application/json" },
    body: JSON.stringify({ url }), signal,
  });
  try {
    for (let n = 0; n < 60; n++) {
      try { await fetch(`${endpoint}/health`); break; } catch { await new Promise((resolve) => setTimeout(resolve, 50)); }
    }
    const normal = extract("http://93.184.216.34/article");
    await reached;
    const controller = new AbortController();
    const canceled = extract("http://slow-dns.test/article", controller.signal).catch(() => {});
    await pendingDns;
    controller.abort(); await canceled;
    const response = await normal;
    assert.equal(response.status, 200, JSON.stringify(await response.json()) + errors);
    const health = await (await fetch(`${endpoint}/health`)).json();
    assert.equal(health.ok, true);
    assert.equal(health.activeRequests, 0);
  } finally {
    const exited = new Promise((resolve) => child.once("exit", resolve));
    child.kill("SIGTERM"); await exited;
    for (const socket of sockets) socket.destroy();
    upstream.close(); target.close();
  }
});
