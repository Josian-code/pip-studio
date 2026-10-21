import assert from "node:assert/strict";
import test from "node:test";
import http from "node:http";
import net from "node:net";
import { createEgressProxy } from "./egress-proxy.mjs";
import { resolvePublicHttpUrl } from "./security.mjs";

const listen = (server) => new Promise((resolve) => server.listen(0, "127.0.0.1", resolve));
function get(proxy, url) {
  return new Promise((resolve, reject) => {
    http.get({ host: "127.0.0.1", port: new URL(proxy).port, path: url }, (response) => {
      response.resume(); response.on("end", () => resolve(response.statusCode));
    }).on("error", reject);
  });
}

test("egress blocks private literals, mapped IPv6, mixed DNS and URL credentials before connecting", async () => {
  let hits = 0;
  const target = http.createServer((_, response) => { hits++; response.end("private"); });
  await listen(target);
  const cache = new Map([["mixed.test", { addresses: ["93.184.216.34", "127.0.0.1"], expiresAt: Date.now() + 10000 }]]);
  const guard = await createEgressProxy({ cache });
  try {
    for (const host of ["127.0.0.1", "2130706433", "[::ffff:7f00:1]", "mixed.test", "localhost"])
      assert.equal(await get(guard.url, `http://${host}:${target.address().port}/secret`), 403);
    assert.equal(await get(guard.url, "http://user:pass@example.com/"), 403);
    assert.equal(hits, 0);
  } finally { guard.close(); target.close(); }
});

test("upstream receives approved numeric IP, never a hostname to re-resolve", async () => {
  const authorities = [];
  const target = http.createServer((_, response) => response.end("public control"));
  await listen(target);
  const upstream = http.createServer();
  upstream.on("connect", (request, socket, head) => {
    authorities.push(request.url);
    const destination = net.connect(target.address().port, "127.0.0.1", () => {
      socket.write("HTTP/1.1 200 Connection Established\r\n\r\n");
      if (head.length) destination.write(head);
      socket.pipe(destination).pipe(socket);
    });
    socket.on("close", () => destination.destroy());
  });
  await listen(upstream);
  const cache = new Map([["public.test", { addresses: ["93.184.216.34"], expiresAt: Date.now() + 10000 }]]);
  const guard = await createEgressProxy({ upstream: `http://127.0.0.1:${upstream.address().port}`, cache });
  try {
    assert.equal(await get(guard.url, "http://public.test/article"), 200);
    assert.deepEqual(authorities, ["93.184.216.34:80"]);
  } finally { guard.close(); upstream.close(); target.close(); }
});

test("fake-IP DNS needs an independently public answer, never permission to reach private mappings", async () => {
  const cache = new Map([["public.test", { addresses: ["198.18.1.2"], expiresAt: Date.now() + 10000 }]]);
  await assert.rejects(resolvePublicHttpUrl("https://public.test", cache), /blocked_address/);
  await assert.rejects(resolvePublicHttpUrl("https://public.test", cache, { resolveFakeIp: async () => ["127.0.0.1"] }), /blocked_address/);
  assert.equal((await resolvePublicHttpUrl("https://public.test", cache, { resolveFakeIp: async () => ["1.1.1.1"] })).address, "1.1.1.1");
});
