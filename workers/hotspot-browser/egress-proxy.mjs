import http from "node:http";
import https from "node:https";
import net from "node:net";
import tls from "node:tls";
import { resolvePublicHttpUrl } from "./security.mjs";

// Chromium routes all HTTP(S), redirects and WebSocket handshakes through this
// connection boundary. The approved numeric address is the actual socket target.
export async function createEgressProxy({ upstream, cache, signal, allowFakeIpNetwork = false, maxRequests = 180,
  maxBytes = 32 * 1024 * 1024, resolve = resolvePublicHttpUrl } = {}) {
  const sockets = new Set();
  let requests = 0;
  let resolving = 0;
  let transferred = 0;
  const proxy = upstream ? new URL(upstream) : null;
  if (proxy && !["http:", "https:"].includes(proxy.protocol)) throw new Error("unsupported_proxy");
  const track = (socket) => {
    sockets.add(socket);
    socket.on("error", () => {});
    socket.once("close", () => sockets.delete(socket));
    socket.on("data", (chunk) => {
      transferred += chunk.length;
      if (transferred > maxBytes) close();
    });
    return socket;
  };
  const approve = async (value) => {
    signal?.throwIfAborted();
    if (++requests > maxRequests || sockets.size > 48 || resolving >= 24) throw new Error("request_limit");
    resolving++;
    try {
      return await resolve(value, cache, { signal, resolveFakeIp: proxy && allowFakeIpNetwork ? publicDns : undefined });
    } finally { resolving--; }
  };
  const connect = async (address, port) => {
    signal?.throwIfAborted();
    const socket = proxy
      ? await connectTunnel(proxy, address, port, signal)
      : await new Promise((resolveSocket, reject) => {
        const connection = net.connect({ host: address, port, signal });
        connection.once("connect", () => resolveSocket(connection));
        connection.once("error", reject);
      });
    if (signal?.aborted || !server.listening) {
      socket.destroy();
      throw new Error("request_cancelled");
    }
    return track(socket);
  };
  // Fake-IP resolvers cannot prove the final destination. Resolve those names via
  // a fixed public DoH endpoint through the configured proxy, then pin its answer.
  async function publicDns(host) {
    const answers = await Promise.all([1, 28].map(async (type) => {
      const socket = await connectTunnel(proxy, "1.1.1.1", 443, signal);
      track(socket);
      return new Promise((resolveAnswers, reject) => {
        const agent = new https.Agent({ keepAlive: false });
        agent.createConnection = () => tls.connect({ socket, servername: "cloudflare-dns.com" });
        const req = https.request({ hostname: "cloudflare-dns.com", port: 443,
          path: `/dns-query?name=${encodeURIComponent(host)}&type=${type}`,
          headers: { accept: "application/dns-json" }, signal, agent,
        }, (res) => {
          let size = 0;
          const chunks = [];
          res.on("data", (chunk) => {
            size += chunk.length;
            if (size > 65536) req.destroy(new Error("dns_response_too_large"));
            else chunks.push(chunk);
          });
          res.on("error", reject);
          res.on("end", () => {
            try {
              if (res.statusCode !== 200) throw new Error("dns_failed");
              const body = JSON.parse(Buffer.concat(chunks));
              if (body.Status !== 0 && body.Status !== 3) throw new Error("dns_failed");
              resolveAnswers((body.Answer || []).filter((record) => record.type === type).map((record) => record.data));
            } catch (error) { reject(error); }
          });
        });
        req.once("error", reject);
        req.once("close", () => socket.destroy());
        req.end();
      });
    }));
    return answers.flat();
  }
  const server = http.createServer(async (request, response) => {
    let socket;
    try {
      const { url, address } = await approve(request.url);
      if (url.protocol !== "http:") throw new Error("blocked_protocol");
      socket = await connect(address, Number(url.port || 80));
      const headers = { ...request.headers, host: url.host, connection: "close" };
      delete headers["proxy-authorization"];
      delete headers["proxy-connection"];
      const agent = new http.Agent({ keepAlive: false });
      agent.createConnection = () => socket;
      const outgoing = http.request({ host: address, port: Number(url.port || 80),
        path: url.pathname + url.search, method: request.method, headers, signal,
        agent,
      });
      // Agent owns exactly the already approved socket, never a second DNS lookup.

      outgoing.on("response", (upstreamResponse) => {
        response.writeHead(upstreamResponse.statusCode, upstreamResponse.headers);
        upstreamResponse.pipe(response);
        upstreamResponse.on("error", () => response.destroy());
      });
      outgoing.on("error", () => response.destroy());
      response.once("close", () => { outgoing.destroy(); socket.destroy(); });
      request.pipe(outgoing);
    } catch {
      socket?.destroy();
      response.writeHead(403).end();
    }
  });
  server.on("connect", async (request, client, head) => {
    let destination;
    try {
      const { url, address } = await approve(`https://${request.url}`);
      destination = await connect(address, Number(url.port || 443));
      if (client.destroyed) { destination.destroy(); return; }
      client.write("HTTP/1.1 200 Connection Established\r\n\r\n");
      if (head.length) destination.write(head);
      client.pipe(destination).pipe(client);
      client.once("close", () => destination.destroy());
      destination.once("close", () => client.destroy());
    } catch {
      destination?.destroy();
      client.end("HTTP/1.1 403 Forbidden\r\nConnection: close\r\n\r\n");
    }
  });
  // Article extraction does not need persistent WebSocket sessions.
  server.on("upgrade", (_request, socket) => socket.destroy());
  server.on("connection", track);
  server.requestTimeout = 20_000;
  server.headersTimeout = 10_000;
  function close() {
    server.close();
    for (const socket of sockets) socket.destroy();
    signal?.removeEventListener("abort", close);
  }
  signal?.addEventListener("abort", close, { once: true });
  await new Promise((resolveListen, reject) => {
    server.once("error", reject);
    server.listen(0, "127.0.0.1", resolveListen);
  });
  if (signal?.aborted) { close(); throw new Error("request_cancelled"); }
  return { url: `http://127.0.0.1:${server.address().port}`, validate: approve, close };
}

export function connectTunnel(proxy, address, port, signal) {
  return new Promise((resolve, reject) => {
    const authority = `${net.isIP(address) === 6 ? `[${address}]` : address}:${port}`;
    const headers = { host: authority };
    if (proxy.username || proxy.password) headers["proxy-authorization"] = `Basic ${Buffer.from(
      `${decodeURIComponent(proxy.username)}:${decodeURIComponent(proxy.password)}`).toString("base64")}`;
    const request = (proxy.protocol === "https:" ? https : http).request({
      hostname: proxy.hostname, port: proxy.port || (proxy.protocol === "https:" ? 443 : 80),
      method: "CONNECT", path: authority, headers, signal, agent: false,
    });
    request.once("connect", (response, socket, head) => {
      if (response.statusCode !== 200) { socket.destroy(); reject(new Error("proxy_connect_failed")); return; }
      if (head.length) socket.unshift(head);
      const abort = () => socket.destroy();
      signal?.addEventListener("abort", abort, { once: true });
      socket.once("close", () => signal?.removeEventListener("abort", abort));
      if (signal?.aborted) { socket.destroy(); reject(new Error("request_cancelled")); return; }
      resolve(socket);
    });
    request.once("error", reject);
    request.end();
  });
}
