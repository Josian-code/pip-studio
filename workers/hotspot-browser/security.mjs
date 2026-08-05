import dns from "node:dns/promises";
import net from "node:net";

const DNS_CACHE_TTL_MILLIS = 30_000;

export async function assertPublicHttpUrl(value, cache = new Map(), options = {}) {
  const url = safeHttpUrl(value);
  if (!url) throw new Error("blocked_url");
  const host = url.hostname.toLowerCase();
  if (host === "localhost" || host.endsWith(".localhost") || host.endsWith(".local") || host === "metadata.google.internal") {
    throw new Error("blocked_host");
  }
  const literalType = net.isIP(host);
  const addresses = literalType ? [host] : await resolveHost(host, cache);
  if (!addresses.length || addresses.some((address) => isBlockedAddress(address, options))) {
    throw new Error("blocked_address");
  }
  return url;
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
  if (address.startsWith("::ffff:")) return isBlockedAddress(address.slice(7), options);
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
    return address === "::"
      || address === "::1"
      || address.startsWith("fc")
      || address.startsWith("fd")
      || /^fe[89ab]/.test(address)
      || address.startsWith("ff");
  }
  return true;
}

async function resolveHost(host, cache) {
  const now = Date.now();
  const cached = cache.get(host);
  if (cached && cached.expiresAt > now) return cached.addresses;
  const records = await dns.lookup(host, { all: true, verbatim: true });
  const addresses = records.map((record) => record.address);
  cache.set(host, { addresses, expiresAt: now + DNS_CACHE_TTL_MILLIS });
  return addresses;
}
