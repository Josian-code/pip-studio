import dns from "node:dns/promises";
import net from "node:net";

const DNS_CACHE_TTL_MILLIS = 30_000;

export async function assertPublicHttpUrl(value, cache = new Map(), options = {}) {
  return (await resolvePublicHttpUrl(value, cache, options)).url;
}

export async function resolvePublicHttpUrl(value, cache = new Map(), options = {}) {
  const url = safeHttpUrl(value);
  if (!url) throw new Error("blocked_url");
  const host = url.hostname.toLowerCase().replace(/^\[|\]$/g, "");
  if (host === "localhost" || host.endsWith(".localhost") || host.endsWith(".local") || host === "metadata.google.internal") {
    throw new Error("blocked_host");
  }
  options.signal?.throwIfAborted();
  const literalType = net.isIP(host);
  let addresses = literalType ? [host] : await resolveHost(host, cache, options);
  const replacedFakeIp = !literalType && addresses.some(isFakeIp) && options.resolveFakeIp;
  if (replacedFakeIp) {
    addresses = await options.resolveFakeIp(host);
  }
  if (!addresses.length || addresses.some((address) => isBlockedAddress(address))) {
    throw new Error("blocked_address");
  }
  options.signal?.throwIfAborted();
  if (replacedFakeIp) {
    while (cache.size >= 512 && !cache.has(host)) cache.delete(cache.keys().next().value);
    cache.set(host, { addresses, expiresAt: Date.now() + DNS_CACHE_TTL_MILLIS });
  }
  return { url, address: addresses[0] };
}

function isFakeIp(address) {
  return /^198\.(18|19)\./.test(address);
}

export function safeHttpUrl(value) {
  try {
    const url = new URL(String(value || ""));
    if (!["http:", "https:"].includes(url.protocol) || url.username || url.password) return null;
    return url;
  } catch {
    return null;
  }
}

export function isBlockedAddress(value, options = {}) {
  const address = String(value || "").toLowerCase().split("%")[0];
  if (address.startsWith("::ffff:")) {
    const tail = address.slice(7);
    if (net.isIP(tail) === 4) return isBlockedAddress(tail, options);
    const words = tail.split(":");
    if (words.length === 2 && words.every((word) => /^[0-9a-f]{1,4}$/.test(word))) {
      const number = parseInt(words[0], 16) * 65536 + parseInt(words[1], 16);
      return isBlockedAddress([number >>> 24, (number >>> 16) & 255, (number >>> 8) & 255, number & 255].join("."), options);
    }
    return true;
  }
  if (net.isIP(address) === 4) {
    const [a, b] = address.split(".").map(Number);
    const allowedProxyFakeIp = options.allowFakeIpNetwork === true
      && a === 198
      && (b === 18 || b === 19);
    return a === 0
      || a === 10
      || a === 127
      || (a === 100 && b >= 64 && b <= 127)
      || (a === 169 && b === 254)
      || (a === 172 && b >= 16 && b <= 31)
      || (a === 192 && b === 168)
      || (!allowedProxyFakeIp && a === 198 && (b === 18 || b === 19))
      || a >= 224;
  }
  if (net.isIP(address) === 6) {
    return !address.startsWith("2") && !address.startsWith("3")
      || address.startsWith("2001:db8:")
      || (address.startsWith("2001:") && parseInt(address.split(":")[1] || "0", 16) < 0x200)
      || address.startsWith("2002:")
      || address === "::"
      || address === "::1"
      || address.startsWith("fc")
      || address.startsWith("fd")
      || /^fe[89ab]/.test(address)
      || address.startsWith("ff");
  }
  return true;
}

async function resolveHost(host, cache, options) {
  const now = Date.now();
  for (const [key, entry] of cache) if (entry.expiresAt <= now) cache.delete(key);
  const cached = cache.get(host);
  if (cached) return cached.addresses;
  const timeoutSignal = AbortSignal.timeout(5_000);
  const signal = options.signal ? AbortSignal.any([options.signal, timeoutSignal]) : timeoutSignal;
  const records = await new Promise((resolve, reject) => {
    const abort = () => reject(signal.reason);
    signal.addEventListener("abort", abort, { once: true });
    if (signal.aborted) abort();
    (options.lookup || dns.lookup)(host, { all: true, verbatim: true })
      .then(resolve, reject).finally(() => signal.removeEventListener("abort", abort));
  });
  const addresses = records.map((record) => record.address);
  while (cache.size >= 512) cache.delete(cache.keys().next().value);
  cache.set(host, { addresses, expiresAt: now + DNS_CACHE_TTL_MILLIS });
  return addresses;
}
