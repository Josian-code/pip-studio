import crypto from "node:crypto";
import fs from "node:fs";
import path from "node:path";
import { createRequire } from "node:module";
import { fileURLToPath } from "node:url";

const rootDir = path.resolve(path.dirname(fileURLToPath(import.meta.url)), "..");
const frontendRequire = createRequire(path.join(rootDir, "frontend/package.json"));
const { JSDOM, VirtualConsole } = frontendRequire("jsdom");
const { imageSize } = frontendRequire("image-size");
const publicLogoRoot = path.join(rootDir, "frontend/public/platform-logos");
const outputDir = path.join(publicLogoRoot, "catalog");
const inventoryPath = path.join(
  rootDir,
  "docs/product-planning/data/hotspot-reference-coverage/platform-logo-final-inventory.json",
);
const catalogPath = path.join(
  rootDir,
  "docs/product-planning/data/hotspot-reference-coverage/platform-logo-catalog.json",
);
const defaultAssetUrl = "assets/images/platform-logos/platform-default.svg";
const checkOnly = process.argv.includes("--check");
const forceDownload = process.argv.includes("--force");
const reuseLocalOnly = process.argv.includes("--reuse-local");
const timeoutMs = positiveInteger(process.env.HOTSPOT_PLATFORM_LOGO_TIMEOUT_MS, 12_000);
const concurrency = positiveInteger(process.env.HOTSPOT_PLATFORM_LOGO_CONCURRENCY, 16);
const maxRetries = nonNegativeInteger(process.env.HOTSPOT_PLATFORM_LOGO_MAX_RETRIES, 2);
const maxLogoBytes = 2 * 1024 * 1024;
const minimumHotspotLogoPixels = positiveInteger(
  process.env.HOTSPOT_PLATFORM_LOGO_MIN_PIXELS,
  64,
);
const preferredHotspotLogoPixels = positiveInteger(
  process.env.HOTSPOT_PLATFORM_LOGO_PREFERRED_PIXELS,
  96,
);
const downloadBaseUrl = String(
  process.env.HOTSPOT_PLATFORM_LOGO_DOWNLOAD_BASE_URL || "https://icons.folo.is",
).replace(/\/+$/u, "");
const userAgent = "pip-studio-platform-logo-archiver/1.0";
const quietVirtualConsole = new VirtualConsole();
const refreshLowQuality = process.argv.includes("--refresh-low-quality");
const requestedPlatformKeys = new Set(
  argumentValue("--platform-keys")
    .split(",")
    .map((value) => value.trim())
    .filter(Boolean),
);

const bundledAssets = new Map([
  ["iehou", "iehou.svg"],
  ["acfun", "AcFun.png"],
  ["bilibili", "哔哩哔哩.png"],
  ["cankaoxiaoxi", "cankaoxiaoxi.svg"],
  ["cbc-ca", "cbc.svg"],
  ["douban", "豆瓣.png"],
  ["douyin", "抖音.png"],
  ["dongchedi", "dongchedi.svg"],
  ["esa-int", "esa.svg"],
  ["fishpi", "fishpi.png"],
  ["sina-news", "catalog/sina.com.cn-3d1b3764b418.png"],
  ["iqiyi", "爱奇艺.png"],
  ["jianshu", "简书.png"],
  ["kuaishou", "快手.png"],
  ["linuxdo", "linuxdo.png"],
  ["qqvideo", "腾讯视频.png"],
  ["qq-music", "qq-music.jpg"],
  ["toutiao", "头条号.png"],
  ["v2ex", "catalog/v2ex-brand-1024.png"],
  ["weibo", "新浪微博.png"],
  ["wabei", "wabei.png"],
  ["xiaohongshu", "catalog/xiaohongshu-brand.svg"],
  ["wechat", "wechat.png"],
  ["xueqiu", "雪球号.png"],
  ["yxdzqb", "yxdzqb.svg"],
  ["zhihu", "知乎.png"],
]);

const preferredLogoSourceUrls = new Map([
  ["1point3acres", "https://is1-ssl.mzstatic.com/image/thumb/Purple221/v4/13/73/48/13734845-6f5c-1547-a834-4443f8d7c006/AppIcon-0-0-1x_U007epad-0-1-85-220.png/512x512bb.jpg"],
  ["36kr", "https://is1-ssl.mzstatic.com/image/thumb/Purple221/v4/9c/c0/fb/9cc0fb62-3947-e21c-aa7e-62855639eaee/AppIcon-0-0-1x_U007emarketing-0-8-0-85-220.png/512x512bb.jpg"],
  ["51cto", "https://is1-ssl.mzstatic.com/image/thumb/Purple221/v4/f8/cd/66/f8cd66d4-04f0-9950-0245-8e6212d42576/AppIcon-1x_U007emarketing-0-11-0-0-sRGB-85-220-0.png/512x512bb.jpg"],
  ["aisixiang", "https://is1-ssl.mzstatic.com/image/thumb/Purple221/v4/84/e9/8b/84e98bfa-c22b-76f8-08e8-7b1285458b6a/AppIcon-0-0-1x_U007epad-0-11-0-85-220.png/512x512bb.jpg"],
  ["baidu", "https://is1-ssl.mzstatic.com/image/thumb/Purple221/v4/26/c4/c0/26c4c054-41f9-e11d-b303-aa8d0db1521f/AppIcon-0-0-1x_U007epad-0-1-0-0-sRGB-85-220.png/512x512bb.jpg"],
  ["bilibili", "https://is1-ssl.mzstatic.com/image/thumb/Purple221/v4/a3/cf/fd/a3cffdf4-a0a2-e46e-caa2-aa1d07109ebe/AppIcon-0-0-1x_U007epad-0-1-0-85-220.png/512x512bb.jpg"],
  ["capi24-com", "https://is1-ssl.mzstatic.com/image/thumb/Purple221/v4/89/51/91/895191c8-2261-ff78-a35d-8ffab60507e4/AppIcon-1x_U007emarketing-0-8-0-85-220-0.png/512x512bb.jpg"],
  ["cea", "https://www.cea.gov.cn/cea/resource/cms/2021/01/img_pc_site/2021012508482783649.png"],
  ["chsi", "https://is1-ssl.mzstatic.com/image/thumb/Purple211/v4/5e/e6/ce/5ee6ce5e-3bd1-a18c-e370-cea182850c32/AppIcon-0-0-1x_U007emarketing-0-6-0-sRGB-85-220.png/512x512bb.jpg"],
  ["chongbuluo", "https://www.chongbuluo.com/static/image/common/logo-light-icon.svg"],
  ["cls", "https://is1-ssl.mzstatic.com/image/thumb/Purple211/v4/a4/06/93/a4069342-cd96-028b-e779-5b7b6dd9c4e4/AppIcon-1x_U007epad-0-1-0-0-sRGB-85-220-0.png/512x512bb.jpg"],
  ["coolapk", "https://is1-ssl.mzstatic.com/image/thumb/Purple211/v4/1d/66/c9/1d66c918-cd6c-9150-ae9d-605ed450b18c/AppIcon-0-0-1x_U007emarketing-0-11-0-85-220.png/512x512bb.jpg"],
  ["csdn", "https://is1-ssl.mzstatic.com/image/thumb/Purple221/v4/9f/e4/a3/9fe4a3d6-a11e-af70-c6f7-ed1eb33014f5/AppIcon-0-0-1x_U007emarketing-0-8-0-0-sRGB-85-220.png/512x512bb.jpg"],
  ["dgtle", "https://is1-ssl.mzstatic.com/image/thumb/Purple221/v4/1c/91/e4/1c91e4d2-e1f4-8aa7-a802-18c5a65ccdc6/AppIcon-0-1x_U007epad-0-1-0-85-220-0.png/512x512bb.jpg"],
  ["douyin", "https://is1-ssl.mzstatic.com/image/thumb/Purple221/v4/22/3c/0b/223c0b7b-1d93-5faf-c890-bc4e3f32a133/AppIcon-0-0-1x_U007emarketing-0-0-0-7-0-0-85-220.png/512x512bb.jpg"],
  ["esa-int", "https://www.esa.int/extension/pillars/design/pillars/images/ESA_Logo.svg"],
  ["fastbull", "https://is1-ssl.mzstatic.com/image/thumb/Purple211/v4/a3/b8/ee/a3b8ee5f-c0df-87ad-855b-9bb9399230c7/AppIcon_fabu-0-0-1x_U007emarketing-0-6-0-85-220.png/512x512bb.jpg"],
  ["fishpi", "https://fishpi.cn/images/faviconH.png"],
  ["gelonghui", "https://is1-ssl.mzstatic.com/image/thumb/Purple221/v4/7d/21/d5/7d21d566-9a48-7b83-ec0a-f2ca2deb3c26/AppIcon-0-0-1x_U007ephone-0-1-0-85-220.png/512x512bb.jpg"],
  ["guangdiu", "https://is1-ssl.mzstatic.com/image/thumb/Purple221/v4/54/ea/1f/54ea1f54-c6f9-f2fc-ac05-649b1a5a1b70/MainIconGred-0-0-1x_U007emarketing-0-6-0-0-85-220.png/512x512bb.jpg"],
  ["guokr", "https://is1-ssl.mzstatic.com/image/thumb/Purple122/v4/b7/de/2d/b7de2d21-3725-f3ef-8e6d-0ab126050efc/AppIcon-0-0-1x_U007emarketing-0-0-0-5-0-0-sRGB-0-0-0-GLES2_U002c0-512MB-85-220-0-0.png/512x512bb.jpg"],
  ["hostloc", "https://hostloc.com/static/image/common/logo.png"],
  ["hupu", "https://is1-ssl.mzstatic.com/image/thumb/Purple211/v4/c3/98/1b/c3981bc7-b59f-c623-2393-7dee46fc6b9a/AppIcon-0-0-1x_U007emarketing-0-8-0-sRGB-85-220.png/512x512bb.jpg"],
  ["huxiu", "https://is1-ssl.mzstatic.com/image/thumb/Purple211/v4/31/45/65/314565ff-fc95-4f99-23f6-7a95a91f4200/AppIcon-0-0-1x_U007epad-0-1-0-85-220.png/512x512bb.jpg"],
  ["ifanr", "https://is1-ssl.mzstatic.com/image/thumb/Purple211/v4/23/2a/78/232a78b9-b9fc-daf8-ee9d-94b4ffbc1934/AppIcon-0-0-1x_U007emarketing-0-5-0-0-85-220.png/512x512bb.jpg"],
  ["ifeng", "https://is1-ssl.mzstatic.com/image/thumb/Purple221/v4/0f/72/31/0f72310f-f7e7-b6ed-2831-946b352864dd/AppIcon-0-0-1x_U007emarketing-0-8-0-sRGB-85-220.png/512x512bb.jpg"],
  ["indiatimes-com", "https://is1-ssl.mzstatic.com/image/thumb/Purple221/v4/0c/5c/9d/0c5c9d3d-430f-ca74-8805-cbe173a25989/AppIcon-0-0-1x_U007emarketing-0-9-0-sRGB-85-220.png/512x512bb.jpg"],
  ["infzm", "https://is1-ssl.mzstatic.com/image/thumb/Purple211/v4/d7/91/9e/d7919e5f-3e39-27af-64ec-5ac666e6610e/AppIcon-0-0-1x_U007emarketing-0-7-0-0-85-220.png/512x512bb.jpg"],
  ["irishexaminer-com", "https://is1-ssl.mzstatic.com/image/thumb/Purple211/v4/8b/d8/db/8bd8db57-63a1-62a8-6302-6c9bb4c45d63/AppIcon-irishexaminer-0-0-1x_U007emarketing-0-11-0-85-220.png/512x512bb.jpg"],
  ["irishcentral-com", "https://www.irishcentral.com/assets/favicons/android-icon-192x192-77cd1c29a656a96f0c35ec6f465210eb7a05600a71fdf0b69ef8a683171126df.png"],
  ["ithome", "https://is1-ssl.mzstatic.com/image/thumb/Purple221/v4/99/fb/af/99fbafc3-cea5-d00e-b213-65bca9565a95/AppIcon-0-0-1x_U007epad-0-1-0-85-220.png/512x512bb.jpg"],
  ["japantimes-co-jp", "https://is1-ssl.mzstatic.com/image/thumb/Purple211/v4/eb/95/43/eb9543f4-e704-07ea-d1ea-619f745e951b/AppIcon-0-0-1x_U007emarketing-0-7-0-0-85-220.png/512x512bb.jpg"],
  ["jin10", "https://is1-ssl.mzstatic.com/image/thumb/Purple211/v4/2b/37/5d/2b375d4c-d599-e1eb-ee6a-d2297790e19f/AppIcon_lgd-0-0-1x_U007epad-0-11-0-0-sRGB-85-220.png/512x512bb.jpg"],
  ["juejin", "https://is1-ssl.mzstatic.com/image/thumb/Purple221/v4/95/32/c5/9532c55a-b203-4783-f293-6a63e588d2b0/AppIcon-0-0-1x_U007emarketing-0-8-0-85-220.png/512x512bb.jpg"],
  ["kuaishou", "https://is1-ssl.mzstatic.com/image/thumb/Purple211/v4/2c/ef/76/2cef76cc-3dac-f916-649c-3c2905687fac/AppIcon-0-0-1x_U007emarketing-0-8-0-sRGB-85-220.png/512x512bb.jpg"],
  ["kugou", "https://is1-ssl.mzstatic.com/image/thumb/Purple211/v4/a0/f6/33/a0f63371-212b-58b4-e903-57d0a28d9852/AppIcon-0-0-1x_U007ephone-0-1-85-220.png/512x512bb.jpg"],
  ["lol", "https://is1-ssl.mzstatic.com/image/thumb/Purple211/v4/51/39/08/51390887-e785-5081-4de4-abf6fa007f15/AppIcon-0-1x_U007emarketing-0-8-0-0-sRGB-85-220-0.png/512x512bb.jpg"],
  ["miyoushe", "https://is1-ssl.mzstatic.com/image/thumb/Purple211/v4/b3/cd/b7/b3cdb7ac-7057-1361-987d-cdbe9f1fa6ac/AppIcon-0-0-1x_U007ephone-0-1-85-220.png/512x512bb.jpg"],
  ["mktnews", "https://is1-ssl.mzstatic.com/image/thumb/Purple113/v4/51/a5/89/51a589a3-586d-0814-b5f3-f7e241708465/AppIcon-0-1x_U007emarketing-0-0-85-220-0-10.png/512x512bb.jpg"],
  ["netease-music", "https://is1-ssl.mzstatic.com/image/thumb/Purple211/v4/f3/ab/fb/f3abfb69-76a8-3b3b-2251-fb394f1bbc36/appIconNew-0-1x_U007epad-0-1-0-85-220-0.png/512x512bb.jpg"],
  ["netease-news", "https://is1-ssl.mzstatic.com/image/thumb/Purple221/v4/40/c0/82/40c0826b-4611-0515-8d23-a5f7f14c0f68/AppIcon-0-0-1x_U007emarketing-0-8-0-0-85-220.png/512x512bb.jpg"],
  ["newsmth", "https://static.mysmth.net/nForum/img/logo_footer.gif"],
  ["nga", "https://is1-ssl.mzstatic.com/image/thumb/Purple126/v4/47/c2/4e/47c24e6b-7511-4dd1-a616-f5064bc6044c/AppIcon-1x_U007emarketing-0-6-0-0-85-220.png/512x512bb.jpg"],
  ["nmc", "https://image.nmc.cn/assets/img/index/nmc_logo_3.png"],
  ["nowcoder", "https://is1-ssl.mzstatic.com/image/thumb/Purple221/v4/12/63/86/12638664-26a8-bd5a-8405-7d2e7212a495/AppIcon_normal-0-0-1x_U007epad-0-1-0-sRGB-85-220.png/512x512bb.jpg"],
  ["qq-news", "https://is1-ssl.mzstatic.com/image/thumb/Purple221/v4/53/96/38/5396389c-ad09-8969-ffaa-a06bd18f4a30/AppIconNew-0-0-1x_U007epad-0-9-0-85-220.png/512x512bb.jpg"],
  ["qq-music", "https://is1-ssl.mzstatic.com/image/thumb/Purple211/v4/75/56/40/7556408c-d5f4-ca20-68ef-63c6052ecfdc/AppIcon-0-0-1x_U007ephone-0-0-0-1-0-0-sRGB-85-220.png/512x512bb.jpg"],
  ["qianzhan", "https://is1-ssl.mzstatic.com/image/thumb/Purple211/v4/6e/a1/33/6ea1331e-706c-fba1-4c01-bf200e170f33/AppIcon-0-0-1x_U007emarketing-0-5-0-0-85-220.png/512x512bb.jpg"],
  ["quark", "https://is1-ssl.mzstatic.com/image/thumb/Purple211/v4/ef/da/58/efda582d-f556-acae-7274-65324d27ac0f/AppIcon-0-0-1x_U007ephone-0-1-0-sRGB-85-220.png/512x512bb.jpg"],
  ["reuters", "https://is1-ssl.mzstatic.com/image/thumb/Purple221/v4/40/fd/3d/40fd3db1-f731-6b8b-4115-3949f974f49a/AppIcon-0-0-1x_U007epad-0-1-sRGB-85-220.png/512x512bb.jpg"],
  ["smzdm", "https://is1-ssl.mzstatic.com/image/thumb/Purple211/v4/46/d9/68/46d9680f-b05c-579f-6f7d-1e66cf0da183/AppIcon-0-0-1x_U007epad-0-1-0-85-220.png/512x512bb.jpg"],
  ["sspai", "https://is1-ssl.mzstatic.com/image/thumb/Purple211/v4/0b/0f/f5/0b0ff5ad-cf0c-ed70-7a32-a7b7a5e5b55a/AppIcon-0-0-1x_U007epad-0-1-0-85-220.png/512x512bb.jpg"],
  ["stcn", "https://is1-ssl.mzstatic.com/image/thumb/Purple211/v4/29/7b/cc/297bcc21-c462-c22c-d21a-2ac6d82050ee/AppIcon-1x_U007emarketing-0-6-0-0-85-220-0.png/512x512bb.jpg"],
  ["tieba", "https://is1-ssl.mzstatic.com/image/thumb/Purple211/v4/96/12/f8/9612f80b-317e-2b91-825f-cdfc14185611/AppIcon-0-0-1x_U007emarketing-0-8-0-sRGB-85-220.png/512x512bb.jpg"],
  ["tophub", "https://is1-ssl.mzstatic.com/image/thumb/Purple211/v4/59/39/e1/5939e1c7-320f-378b-d977-8daaa4d689f2/AppIcon-0-0-1x_U007emarketing-0-8-0-0-sRGB-85-220.png/512x512bb.jpg"],
  ["toutiao", "https://is1-ssl.mzstatic.com/image/thumb/Purple221/v4/8a/19/27/8a192722-f321-812a-d969-3248b2c0c503/AppIcon-News-0-0-1x_U007emarketing-0-8-0-sRGB-85-220.png/512x512bb.jpg"],
  ["weibo", "https://is1-ssl.mzstatic.com/image/thumb/Purple211/v4/10/5c/ff/105cffd1-d6f5-244c-7aeb-89dd0a712afb/WeiboAppIcon-0-0-1x_U007epad-0-1-0-0-85-220.png/512x512bb.jpg"],
  ["zhubai", "https://api.iconify.design/dinkie-icons:zhubai.svg?color=%231f1f1f"],
  ["zhihu", "https://is1-ssl.mzstatic.com/image/thumb/Purple221/v4/e2/15/3b/e2153be4-15f3-25b0-48ce-77a52210fdc0/AppIcon-0-0-1x_U007emarketing-0-7-0-0-sRGB-85-220.png/512x512bb.jpg"],
]);

function positiveInteger(value, fallback) {
  const parsed = Number(value);
  return Number.isInteger(parsed) && parsed > 0 ? parsed : fallback;
}

function nonNegativeInteger(value, fallback) {
  const parsed = Number(value);
  return Number.isInteger(parsed) && parsed >= 0 ? parsed : fallback;
}

function argumentValue(name) {
  const prefix = `${name}=`;
  return String(process.argv.find((value) => value.startsWith(prefix)) || "")
    .slice(prefix.length)
    .trim();
}

function readJson(filePath) {
  return JSON.parse(fs.readFileSync(filePath, "utf8"));
}

function assetPath(assetUrl) {
  const prefix = "assets/images/platform-logos/";
  if (!String(assetUrl || "").startsWith(prefix)) return "";
  return path.join(publicLogoRoot, String(assetUrl).slice(prefix.length));
}

function isLocalAssetUrl(assetUrl) {
  const value = String(assetUrl || "").trim();
  return value === defaultAssetUrl || value.startsWith("assets/images/platform-logos/");
}

function resolvedHost(value) {
  try {
    const url = new URL(String(value || "").trim());
    if (!["http:", "https:"].includes(url.protocol)) return "";
    return url.hostname.toLowerCase().replace(/\.$/u, "");
  } catch {
    return "";
  }
}

function loadInventory() {
  if (!fs.existsSync(inventoryPath)) {
    throw new Error(
      `Platform logo inventory not found: ${inventoryPath}. `
      + "Run node tools/hotspot-folo-rsshub-seed-generator.mjs first.",
    );
  }
  const inventory = readJson(inventoryPath);
  if (![
    "hotspot-platform-logo-inventory-v1",
    "hotspot-platform-logo-inventory-v2",
  ].includes(inventory.schemaVersion)) {
    throw new Error(`Unsupported platform logo inventory: ${inventory.schemaVersion}`);
  }
  const platforms = Array.isArray(inventory.platforms) ? inventory.platforms : [];
  if (platforms.length === 0 || inventory.platformCount !== platforms.length) {
    throw new Error(`Invalid platform logo inventory count: ${inventory.platformCount}`);
  }
  const keys = new Set();
  for (const platform of platforms) {
    const platformKey = String(platform.platformKey || "").trim();
    if (!platformKey || keys.has(platformKey)) {
      throw new Error(`Invalid or duplicate platform key: ${platformKey}`);
    }
    keys.add(platformKey);
  }
  return {
    ...inventory,
    platforms: platforms.map((platform) => ({
      platformKey: String(platform.platformKey || "").trim(),
      platformName: String(platform.platformName || "").trim(),
      homeUrl: String(platform.homeUrl || "").trim(),
      resolvedHost: String(platform.resolvedHost || resolvedHost(platform.homeUrl)).trim(),
      sourceUrls: Array.isArray(platform.sourceUrls)
        ? platform.sourceUrls.map((value) => String(value || "").trim()).filter(Boolean)
        : [],
      logoSourceUrls: Array.isArray(platform.logoSourceUrls)
        ? platform.logoSourceUrls.map((value) => String(value || "").trim()).filter(Boolean)
        : [],
    })),
  };
}

function loadExistingCatalog() {
  if (!fs.existsSync(catalogPath)) return new Map();
  const catalog = readJson(catalogPath);
  return new Map(
    (Array.isArray(catalog.platforms) ? catalog.platforms : [])
      .filter((item) => item?.platformKey)
      .map((item) => [String(item.platformKey), item]),
  );
}

function imageType(bytes, contentType = "") {
  if (!Buffer.isBuffer(bytes) || bytes.length < 4) return "";
  const signature = bytes.subarray(0, 16).toString("hex");
  if (signature.startsWith("89504e470d0a1a0a")) return "png";
  if (signature.startsWith("ffd8ff")) return "jpg";
  if (signature.startsWith("00000100")) return "ico";
  if (signature.startsWith("424d")) return "bmp";
  if (signature.startsWith("474946383761") || signature.startsWith("474946383961")) return "gif";
  if (signature.startsWith("52494646")
      && bytes.length >= 12
      && bytes.subarray(8, 12).toString("ascii") === "WEBP") {
    return "webp";
  }
  if (bytes.length >= 12
      && bytes.subarray(4, 8).toString("ascii") === "ftyp"
      && ["avif", "avis"].includes(bytes.subarray(8, 12).toString("ascii"))) {
    return "avif";
  }
  const normalizedType = String(contentType || "").toLowerCase();
  const sourcePrefix = bytes.subarray(0, Math.min(bytes.length, 512)).toString("utf8");
  if (normalizedType.includes("svg")
      || /<(?:\?xml[^>]*>\s*)?(?:[a-z][\w.-]*:)?svg[\s>]/iu.test(sourcePrefix)) {
    return "svg";
  }
  return "";
}

function sanitizeSvg(bytes) {
  if (!Buffer.isBuffer(bytes) || bytes.length === 0 || bytes.length > maxLogoBytes) return null;
  try {
    const dom = new JSDOM(bytes.toString("utf8"), { contentType: "image/svg+xml" });
    const document = dom.window.document;
    const root = document.documentElement;
    if (!root || root.localName.toLowerCase() !== "svg") return null;
    document.querySelectorAll(
      "script, foreignObject, iframe, object, embed, audio, video, style",
    ).forEach((element) => element.remove());
    document.querySelectorAll("*").forEach((element) => {
      for (const attribute of [...element.attributes]) {
        const name = attribute.name.toLowerCase();
        const value = attribute.value.trim();
        if (name.startsWith("on")
            || name === "style"
            || ["href", "xlink:href", "src"].includes(name)
              && value
              && !value.startsWith("#")
              && !value.startsWith("data:image/")
            || /url\s*\(/iu.test(value)) {
          element.removeAttribute(attribute.name);
        }
      }
    });
    const sanitized = Buffer.from(root.outerHTML, "utf8");
    return sanitized.length > 0 && sanitized.length <= maxLogoBytes ? sanitized : null;
  } catch {
    return null;
  }
}

function isGeneratedMonogramSvg(bytes) {
  if (!Buffer.isBuffer(bytes)) return false;
  const source = bytes.toString("utf8");
  return /<linearGradient id="gradient"/iu.test(source)
    && /font-family="sans-serif"/iu.test(source)
    && /<text\b/iu.test(source)
    && /width="120" height="120"/iu.test(source);
}

function rasterQuality(width, height) {
  const longestEdge = Math.max(Number(width || 0), Number(height || 0));
  if (longestEdge >= preferredHotspotLogoPixels) return "high";
  if (longestEdge >= minimumHotspotLogoPixels) return "acceptable";
  if (longestEdge >= 32) return "low";
  if (longestEdge > 0) return "tiny";
  return "unknown";
}

function inspectAssetBytes(bytes, contentType = "") {
  const type = imageType(bytes, contentType);
  if (!type) return null;
  if (type === "svg") {
    const sanitized = sanitizeSvg(bytes);
    if (!sanitized || isGeneratedMonogramSvg(sanitized)) return null;
    return {
      type,
      width: 0,
      height: 0,
      qualityTier: "vector",
      hotspotReady: true,
    };
  }
  try {
    const dimensions = imageSize(bytes);
    const width = Number(dimensions.width || 0);
    const height = Number(dimensions.height || 0);
    const qualityTier = rasterQuality(width, height);
    return {
      type,
      width,
      height,
      qualityTier,
      hotspotReady: ["high", "acceptable"].includes(qualityTier),
    };
  } catch {
    return {
      type,
      width: 0,
      height: 0,
      qualityTier: "unknown",
      hotspotReady: false,
    };
  }
}

function inspectAssetFile(filePath, contentType = "") {
  if (!filePath || !fs.existsSync(filePath)) return null;
  const stat = fs.statSync(filePath);
  if (!stat.isFile() || stat.size <= 0 || stat.size > maxLogoBytes) return null;
  const metadata = inspectAssetBytes(fs.readFileSync(filePath), contentType);
  return metadata
    ? {
        ...metadata,
        sizeBytes: stat.size,
      }
    : null;
}

function validAssetFile(filePath) {
  return Boolean(inspectAssetFile(filePath));
}

function shouldRequireHotspotReady(platformKey) {
  if (requestedPlatformKeys.size > 0) {
    return requestedPlatformKeys.has(platformKey);
  }
  return refreshLowQuality;
}

function safeFileStem(host) {
  const normalized = String(host || "")
    .toLowerCase()
    .replace(/^www\./u, "")
    .replace(/[^a-z0-9._-]+/gu, "-")
    .replace(/^-+|-+$/gu, "")
    .slice(0, 80) || "platform";
  const digest = crypto.createHash("sha256").update(String(host)).digest("hex").slice(0, 12);
  return `${normalized}-${digest}`;
}

function downloadedAssetForHost(existingCatalog, host, requireHotspotReady = false) {
  for (const entry of existingCatalog.values()) {
    if (String(entry.resolvedHost || "") !== host || !isLocalAssetUrl(entry.assetUrl)) continue;
    const filePath = assetPath(entry.assetUrl);
    const metadata = inspectAssetFile(filePath, entry.contentType);
    if (filePath.includes(`${path.sep}catalog${path.sep}`)
        && metadata
        && (!requireHotspotReady || metadata.hotspotReady)) {
      return {
        assetUrl: entry.assetUrl,
        contentType: String(entry.contentType || ""),
        ...metadata,
      };
    }
  }
  const filePrefix = `${safeFileStem(host)}.`;
  for (const fileName of fs.readdirSync(outputDir)) {
    if (!fileName.startsWith(filePrefix)) continue;
    const filePath = path.join(outputDir, fileName);
    const metadata = inspectAssetFile(filePath);
    if (metadata && (!requireHotspotReady || metadata.hotspotReady)) {
      return {
        assetUrl: `assets/images/platform-logos/catalog/${fileName}`,
        contentType: "",
        ...metadata,
      };
    }
  }
  return null;
}

function existingAssetForPlatform(existingCatalog, platformKey, requireHotspotReady = false) {
  const entry = existingCatalog.get(platformKey);
  if (!entry || !isLocalAssetUrl(entry.assetUrl)) {
    return null;
  }
  if (entry.assetUrl === defaultAssetUrl && requireHotspotReady) return null;
  const filePath = assetPath(entry.assetUrl);
  const metadata = inspectAssetFile(filePath, entry.contentType);
  if (!metadata || requireHotspotReady && !metadata.hotspotReady) return null;
  return {
    assetUrl: entry.assetUrl,
    contentType: String(entry.contentType || ""),
    ...metadata,
    sourceKind: String(entry.sourceKind || "local_reuse"),
  };
}

function sleep(delayMs) {
  return new Promise((resolve) => {
    setTimeout(resolve, delayMs);
  });
}

async function fetchLogo(host, options) {
  const url = `${downloadBaseUrl}/${encodeURIComponent(host)}`;
  return fetchImageAsset(url, host, options);
}

async function fetchImageAsset(url, identity, options = {}) {
  const requestTimeoutMs = positiveInteger(options.timeoutMs, timeoutMs);
  const requestMaxRetries = Number.isInteger(options.maxRetries) && options.maxRetries >= 0
    ? options.maxRetries
    : maxRetries;
  let lastError;
  for (let attempt = 0; attempt <= requestMaxRetries; attempt += 1) {
    const controller = new AbortController();
    const timeout = setTimeout(() => controller.abort(), requestTimeoutMs);
    try {
      const response = await fetch(url, {
        headers: {
          Accept: "image/avif,image/webp,image/png,image/jpeg,image/gif,image/x-icon,*/*;q=0.2",
          "User-Agent": userAgent,
        },
        redirect: "follow",
        signal: controller.signal,
      });
      if (!response.ok) {
        throw new Error(`HTTP ${response.status}`);
      }
      const contentLength = Number(response.headers.get("content-length") || 0);
      if (contentLength > maxLogoBytes) {
        throw new Error(`Logo exceeds ${maxLogoBytes} bytes`);
      }
      const responseBytes = Buffer.from(await response.arrayBuffer());
      if (responseBytes.length === 0 || responseBytes.length > maxLogoBytes) {
        throw new Error(`Invalid logo size ${responseBytes.length}`);
      }
      const type = imageType(responseBytes, response.headers.get("content-type") || "");
      if (!type) {
        throw new Error(`Unsupported content type ${response.headers.get("content-type") || ""}`);
      }
      const bytes = type === "svg" ? sanitizeSvg(responseBytes) : responseBytes;
      if (!bytes) {
        throw new Error("Unsafe or malformed SVG");
      }
      if (type === "svg" && isGeneratedMonogramSvg(bytes)) {
        throw new Error("Generated monogram placeholder");
      }
      const metadata = inspectAssetBytes(bytes, response.headers.get("content-type") || "");
      if (!metadata) {
        throw new Error("Unsupported or malformed image");
      }
      const fileName = `${safeFileStem(identity || url)}.${type}`;
      const filePath = path.join(outputDir, fileName);
      fs.writeFileSync(filePath, bytes);
      return {
        assetUrl: `assets/images/platform-logos/catalog/${fileName}`,
        contentType: response.headers.get("content-type") || `image/${type}`,
        sizeBytes: bytes.length,
        ...metadata,
      };
    } catch (error) {
      lastError = error;
      if (attempt < requestMaxRetries) {
        await sleep(250 * (2 ** attempt));
      }
    } finally {
      clearTimeout(timeout);
    }
  }
  throw new Error(
    `${url}: ${lastError instanceof Error ? lastError.message : String(lastError)}`,
  );
}

async function mapConcurrent(items, workerCount, mapper, onProgress) {
  const results = new Array(items.length);
  let nextIndex = 0;
  let completed = 0;
  await Promise.all(Array.from({ length: Math.min(workerCount, items.length) }, async () => {
    while (nextIndex < items.length) {
      const index = nextIndex;
      nextIndex += 1;
      results[index] = await mapper(items[index], index);
      completed += 1;
      if (onProgress) onProgress(completed, items.length);
    }
  }));
  return results;
}

function bundledAsset(platformKey, requireHotspotReady = false) {
  const fileName = bundledAssets.get(platformKey);
  if (!fileName) return null;
  const filePath = path.join(publicLogoRoot, fileName);
  const metadata = inspectAssetFile(filePath);
  if (!metadata || requireHotspotReady && !metadata.hotspotReady) return null;
  return {
    assetUrl: `assets/images/platform-logos/${fileName}`,
    contentType: "",
    ...metadata,
    sourceKind: "bundled",
  };
}

function reuseUniqueSameNameAssets(platforms) {
  const realAssetsByName = new Map();
  for (const platform of platforms) {
    const platformName = String(platform.platformName || "").trim().toLocaleLowerCase();
    if (!platformName || platform.assetUrl === defaultAssetUrl) continue;
    const assets = realAssetsByName.get(platformName) || new Map();
    assets.set(platform.assetUrl, platform);
    realAssetsByName.set(platformName, assets);
  }

  return platforms.map((platform) => {
    if (platform.assetUrl !== defaultAssetUrl) return platform;
    const platformName = String(platform.platformName || "").trim().toLocaleLowerCase();
    const candidates = realAssetsByName.get(platformName);
    if (!candidates || candidates.size !== 1) return platform;
    const [candidate] = candidates.values();
    return {
      ...platform,
      assetUrl: candidate.assetUrl,
      contentType: candidate.contentType,
      sizeBytes: candidate.sizeBytes,
      type: candidate.type,
      width: candidate.width,
      height: candidate.height,
      qualityTier: candidate.qualityTier,
      hotspotReady: candidate.hotspotReady,
      sourceKind: "same_name_reuse",
    };
  });
}

async function fetchTextDocument(url, accept, requestTimeoutMs = 6_000) {
  const controller = new AbortController();
  const timeout = setTimeout(() => controller.abort(), requestTimeoutMs);
  try {
    const response = await fetch(url, {
      headers: {
        Accept: accept,
        "User-Agent": userAgent,
      },
      redirect: "follow",
      signal: controller.signal,
    });
    if (!response.ok) {
      return null;
    }
    const contentLength = Number(response.headers.get("content-length") || 0);
    if (contentLength > maxLogoBytes * 2) {
      return null;
    }
    const body = await response.text();
    if (!body || Buffer.byteLength(body, "utf8") > maxLogoBytes * 2) {
      return null;
    }
    return {
      body,
      contentType: response.headers.get("content-type") || "",
      finalUrl: response.url || url,
    };
  } catch {
    return null;
  } finally {
    clearTimeout(timeout);
  }
}

function rootHttpUrl(value) {
  try {
    const parsed = new URL(String(value || "").trim());
    if (!["http:", "https:"].includes(parsed.protocol)) return "";
    return `${parsed.protocol}//${parsed.host}/`;
  } catch {
    return "";
  }
}

function declaredIconSize(value) {
  const sizes = String(value || "")
    .split(/\s+/u)
    .map((item) => item.match(/^(\d+)x(\d+)$/iu))
    .filter(Boolean);
  return sizes.reduce(
    (largest, match) => Math.max(largest, Number(match[1]), Number(match[2])),
    0,
  );
}

function iconCandidateScore(candidate) {
  const sourceWeight = {
    manifest: 500,
    apple_touch: 400,
    mask_icon: 350,
    declared: 250,
    conventional: 100,
  }[candidate.sourceKind] || 0;
  const vectorWeight = String(candidate.type || "").includes("svg") ? 100_000 : 0;
  return vectorWeight + sourceWeight + declaredIconSize(candidate.declaredSize);
}

function assetQualityScore(asset) {
  if (!asset) return -1;
  if (asset.qualityTier === "vector") return 1_000_000;
  if (asset.qualityTier === "high") return 100_000 + Math.max(asset.width || 0, asset.height || 0);
  if (asset.qualityTier === "acceptable") return 10_000 + Math.max(asset.width || 0, asset.height || 0);
  if (asset.qualityTier === "low") return 1_000 + Math.max(asset.width || 0, asset.height || 0);
  if (asset.qualityTier === "tiny") return Math.max(asset.width || 0, asset.height || 0);
  return 0;
}

function betterAsset(current, candidate) {
  if (candidate?.sourceKind === "official_brand_asset" && candidate.hotspotReady) {
    return candidate;
  }
  if (current?.sourceKind === "official_brand_asset" && current.hotspotReady) {
    return current;
  }
  return !current || assetQualityScore(candidate) > assetQualityScore(current)
    ? candidate
    : current;
}

async function discoverSiteIcon(homeUrl, platformKey) {
  const rootUrl = rootHttpUrl(homeUrl);
  if (!rootUrl) return null;
  const documentResult = await fetchTextDocument(
    homeUrl,
    "text/html,application/xhtml+xml;q=0.9,*/*;q=0.2",
  );
  const candidates = [];
  if (documentResult?.body) {
    try {
      const dom = new JSDOM(documentResult.body, {
        url: documentResult.finalUrl,
        virtualConsole: quietVirtualConsole,
      });
      for (const link of dom.window.document.querySelectorAll("link[rel][href]")) {
        const rel = String(link.getAttribute("rel") || "").toLowerCase().split(/\s+/u);
        if (!rel.some((value) => value.includes("icon") || value === "manifest")) continue;
        const href = String(link.getAttribute("href") || "").trim();
        if (!href) continue;
        const url = new URL(href, documentResult.finalUrl).toString();
        if (rel.includes("manifest")) {
          const manifest = await fetchTextDocument(
            url,
            "application/manifest+json,application/json;q=0.9,*/*;q=0.2",
          );
          if (manifest?.body) {
            try {
              const manifestJson = JSON.parse(manifest.body);
              for (const icon of Array.isArray(manifestJson.icons) ? manifestJson.icons : []) {
                const iconSrc = String(icon?.src || "").trim();
                if (!iconSrc) continue;
                candidates.push({
                  url: new URL(iconSrc, manifest.finalUrl).toString(),
                  declaredSize: String(icon?.sizes || ""),
                  type: String(icon?.type || ""),
                  sourceKind: "manifest",
                });
              }
            } catch {
              // Ignore malformed manifests and continue with HTML icons.
            }
          }
          continue;
        }
        candidates.push({
          url,
          declaredSize: String(link.getAttribute("sizes") || ""),
          type: String(link.getAttribute("type") || ""),
          sourceKind: rel.some((value) => value.includes("apple-touch"))
            ? "apple_touch"
            : rel.some((value) => value.includes("mask-icon"))
              ? "mask_icon"
              : "declared",
        });
      }
    } catch {
      // Malformed HTML falls through to the conventional favicon location.
    }
  }
  candidates.push(
    {
      url: new URL("/apple-touch-icon.png", rootUrl).toString(),
      declaredSize: "180x180",
      type: "image/png",
      sourceKind: "apple_touch",
    },
    {
      url: new URL("/favicon.ico", rootUrl).toString(),
      declaredSize: "",
      type: "image/x-icon",
      sourceKind: "conventional",
    },
  );
  const uniqueCandidates = [...new Map(
    candidates
      .filter((candidate) => candidate?.url)
      .map((candidate) => [candidate.url, candidate]),
  ).values()]
    .sort((left, right) => iconCandidateScore(right) - iconCandidateScore(left))
    .slice(0, 12);
  let bestAsset = null;
  let bestCandidate = null;
  for (const candidate of uniqueCandidates) {
    try {
      const asset = await fetchImageAsset(candidate.url, `${platformKey}:${candidate.url}`, {
          timeoutMs: 5_000,
          maxRetries: 0,
        });
      bestAsset = betterAsset(bestAsset, asset);
      if (bestAsset === asset) bestCandidate = candidate;
      if (asset.qualityTier === "vector" || asset.qualityTier === "high") break;
    } catch {
      // Try the next declared icon.
    }
  }
  return bestAsset
    ? {
        ...bestAsset,
        homeUrl: rootUrl,
        resolvedHost: resolvedHost(rootUrl),
        sourceKind: bestCandidate?.sourceKind === "manifest"
          ? "site_manifest"
          : "site_icon",
      }
    : null;
}

function feedIdentity(document, finalUrl) {
  const imageCandidates = [
    document.querySelector("channel > image > url")?.textContent,
    document.querySelector("feed > logo")?.textContent,
    document.querySelector("feed > icon")?.textContent,
  ].map((value) => String(value || "").trim()).filter(Boolean);
  const siteCandidates = [
    document.querySelector("channel > link")?.textContent,
    document.querySelector("feed > link[rel='alternate'][href]")?.getAttribute("href"),
    document.querySelector("feed > link[href]:not([rel])")?.getAttribute("href"),
  ].map((value) => String(value || "").trim()).filter(Boolean);
  return {
    imageUrls: imageCandidates.map((value) => {
      try {
        return new URL(value, finalUrl).toString();
      } catch {
        return "";
      }
    }).filter(Boolean),
    homeUrls: siteCandidates.map((value) => {
      try {
        return new URL(value, finalUrl).toString();
      } catch {
        return "";
      }
    }).filter(Boolean),
  };
}

async function discoverFeedLogo(platform) {
  const candidates = [...new Set(platform.sourceUrls || [])]
    .filter((url) => /^https?:\/\//iu.test(url))
    .sort((left, right) => {
      const leftFeed = /(?:rss|atom|feed|xml)/iu.test(left) ? 0 : 1;
      const rightFeed = /(?:rss|atom|feed|xml)/iu.test(right) ? 0 : 1;
      return leftFeed - rightFeed;
    })
    .slice(0, 3);
  for (const sourceUrl of candidates) {
    const result = await fetchTextDocument(
      sourceUrl,
      "application/atom+xml,application/rss+xml,application/xml,text/xml;q=0.9,*/*;q=0.2",
    );
    if (!result?.body
        || !/xml|rss|atom/iu.test(result.contentType)
          && !/^\s*<\??(?:xml|rss|feed)\b/iu.test(result.body)) {
      continue;
    }
    let identity;
    try {
      const dom = new JSDOM(result.body, { contentType: "text/xml" });
      identity = feedIdentity(dom.window.document, result.finalUrl);
    } catch {
      continue;
    }
    let bestAsset = null;
    for (const imageUrl of identity.imageUrls) {
      try {
        const homeUrl = rootHttpUrl(identity.homeUrls[0]);
        const asset = await fetchImageAsset(imageUrl, `${platform.platformKey}:${imageUrl}`, {
            timeoutMs: 5_000,
            maxRetries: 0,
          });
        bestAsset = betterAsset(bestAsset, asset);
        if (asset.qualityTier === "vector" || asset.qualityTier === "high") {
          return {
            ...asset,
            homeUrl: homeUrl || platform.homeUrl,
            resolvedHost: resolvedHost(homeUrl || platform.homeUrl),
            sourceKind: "feed_image",
          };
        }
      } catch {
        // Try the feed site when its declared image is unavailable.
      }
    }
    for (const homeUrl of identity.homeUrls) {
      const host = resolvedHost(homeUrl);
      if (host) {
        try {
          const asset = await fetchLogo(host, {
              timeoutMs: 5_000,
              maxRetries: 0,
            });
          bestAsset = betterAsset(bestAsset, asset);
          if (asset.qualityTier === "vector" || asset.qualityTier === "high") {
            return {
              ...asset,
              homeUrl: rootHttpUrl(homeUrl),
              resolvedHost: host,
              sourceKind: "feed_site_logo",
            };
          }
        } catch {
          const siteIcon = await discoverSiteIcon(homeUrl, platform.platformKey);
          if (siteIcon) bestAsset = betterAsset(bestAsset, siteIcon);
        }
      }
    }
    if (bestAsset) {
      return {
        ...bestAsset,
        homeUrl: platform.homeUrl,
        resolvedHost: resolvedHost(platform.homeUrl),
        sourceKind: "feed_image",
      };
    }
  }
  return null;
}

async function resolveFallbackLogo(platform) {
  const siteIcon = await discoverSiteIcon(platform.homeUrl, platform.platformKey);
  if (siteIcon && (siteIcon.qualityTier === "vector" || siteIcon.qualityTier === "high")) {
    return siteIcon;
  }
  const feedLogo = await discoverFeedLogo(platform);
  return betterAsset(siteIcon, feedLogo);
}

function verifyCatalog(inventory) {
  if (!fs.existsSync(catalogPath)) {
    throw new Error(`Platform logo catalog not found: ${catalogPath}`);
  }
  const catalog = readJson(catalogPath);
  if (catalog.schemaVersion !== "hotspot-platform-logo-catalog-v2") {
    throw new Error(`Unsupported platform logo catalog: ${catalog.schemaVersion}`);
  }
  const entries = Array.isArray(catalog.platforms) ? catalog.platforms : [];
  const entriesByKey = new Map(entries.map((item) => [String(item.platformKey || ""), item]));
  const missing = inventory.platforms.filter((platform) => !entriesByKey.has(platform.platformKey));
  const extra = entries.filter(
    (item) => !inventory.platforms.some((platform) => platform.platformKey === item.platformKey),
  );
  const remote = entries.filter((item) => !isLocalAssetUrl(item.assetUrl));
  const missingAssets = entries.filter((item) => !validAssetFile(assetPath(item.assetUrl)));
  const inventorySha256 = crypto
    .createHash("sha256")
    .update(fs.readFileSync(inventoryPath))
    .digest("hex");
  const inventoryHashMismatch = catalog.inventorySha256 !== inventorySha256;
  if (catalog.platformCount !== inventory.platformCount
      || entries.length !== inventory.platformCount
      || missing.length > 0
      || extra.length > 0
      || remote.length > 0
      || missingAssets.length > 0
      || inventoryHashMismatch) {
    const invalidAssetKeys = missingAssets
      .slice(0, 10)
      .map((item) => item.platformKey)
      .join(",");
    throw new Error(
      `Platform logo catalog is stale: expected=${inventory.platformCount}, `
      + `actual=${entries.length}, missing=${missing.length}, extra=${extra.length}, `
      + `remote=${remote.length}, missingAssets=${missingAssets.length}, `
      + `inventoryHashMismatch=${inventoryHashMismatch}, invalidAssetKeys=${invalidAssetKeys}`,
    );
  }
  return catalog;
}

fs.mkdirSync(outputDir, { recursive: true });
const inventory = loadInventory();

if (checkOnly) {
  const catalog = verifyCatalog(inventory);
  console.log(JSON.stringify({
    checkOnly: true,
    platformCount: catalog.platformCount,
    localAssetCount: new Set(catalog.platforms.map((item) => item.assetUrl)).size,
    catalogPath,
  }, null, 2));
  process.exit(0);
}

const existingCatalog = loadExistingCatalog();
const unknownRequestedPlatformKeys = [...requestedPlatformKeys].filter(
  (platformKey) => !inventory.platforms.some((platform) => platform.platformKey === platformKey),
);
if (unknownRequestedPlatformKeys.length > 0) {
  throw new Error(
    `Unknown requested platform keys: ${unknownRequestedPlatformKeys.join(",")}`,
  );
}
const explicitLogoUrls = [...new Set(
  [
    ...inventory.platforms.flatMap((platform) => platform.logoSourceUrls || []),
    ...preferredLogoSourceUrls.values(),
  ],
)].sort();
const failedExplicitLogoUrls = [];
const explicitLogoResults = reuseLocalOnly
  ? explicitLogoUrls.map((url) => [url, null])
  : await mapConcurrent(
    explicitLogoUrls,
    concurrency,
    async (url) => {
      try {
        return [url, await fetchImageAsset(url, url)];
      } catch (error) {
        failedExplicitLogoUrls.push({
          url,
          error: error instanceof Error ? error.message : String(error),
        });
        return [url, null];
      }
    },
  );
const explicitLogoAssetMap = new Map(explicitLogoResults);
const hosts = [...new Set(
  inventory.platforms.map((platform) => platform.resolvedHost).filter(Boolean),
)].sort();
let lastReported = 0;
const failedHosts = [];
const reusedHosts = [];
const downloadedHosts = [];
const hostResults = await mapConcurrent(
  hosts,
  concurrency,
  async (host) => {
    const requireHotspotReady = inventory.platforms.some(
      (platform) => platform.resolvedHost === host
        && shouldRequireHotspotReady(platform.platformKey),
    );
    if (!forceDownload) {
      const existing = downloadedAssetForHost(
        existingCatalog,
        host,
        requireHotspotReady,
      );
      if (existing) {
        reusedHosts.push(host);
        return [host, existing];
      }
    }
    if (reuseLocalOnly) {
      failedHosts.push({
        host,
        error: "No reusable local asset",
      });
      return [host, null];
    }
    try {
      const downloaded = await fetchLogo(host);
      downloadedHosts.push(host);
      return [host, downloaded];
    } catch (error) {
      failedHosts.push({
        host,
        error: error instanceof Error ? error.message : String(error),
      });
      return [host, null];
    }
  },
  (completed, total) => {
    const percent = Math.floor((completed / total) * 100);
    if (percent >= lastReported + 5 || completed === total) {
      lastReported = percent;
      console.log(`Platform logo download progress: ${completed}/${total} (${percent}%)`);
    }
  },
);
const hostAssetMap = new Map(hostResults);

let logoCatalog = inventory.platforms.map((platform) => {
  const requireHotspotReady = shouldRequireHotspotReady(platform.platformKey);
  const candidates = [];
  const bundled = bundledAsset(platform.platformKey, requireHotspotReady);
  if (bundled) candidates.push(bundled);
  const existingPlatform = existingAssetForPlatform(
    existingCatalog,
    platform.platformKey,
    requireHotspotReady,
  );
  if (existingPlatform) candidates.push(existingPlatform);
  const preferredLogoSourceUrl = preferredLogoSourceUrls.get(platform.platformKey);
  const explicitLogo = [
    preferredLogoSourceUrl,
    ...(platform.logoSourceUrls || []),
  ]
    .filter(Boolean)
    .map((url) => explicitLogoAssetMap.get(url))
    .find(Boolean);
  if (explicitLogo) {
    candidates.push({
      ...explicitLogo,
      sourceKind: preferredLogoSourceUrl
        && explicitLogoAssetMap.get(preferredLogoSourceUrl) === explicitLogo
        ? "official_brand_asset"
        : "reference_image",
    });
  }
  const downloaded = platform.resolvedHost
    ? hostAssetMap.get(platform.resolvedHost)
    : null;
  if (downloaded) {
    candidates.push({
      ...downloaded,
      sourceKind: reusedHosts.includes(platform.resolvedHost) ? "local_reuse" : "downloaded",
    });
  }
  const bestCandidate = candidates.reduce(
    (best, candidate) => betterAsset(best, candidate),
    null,
  );
  if (bestCandidate && (!requireHotspotReady || bestCandidate.hotspotReady)) {
    return {
      ...platform,
      ...bestCandidate,
    };
  }
  return {
    ...platform,
    ...(bestCandidate || {
      assetUrl: "",
      contentType: "",
      sizeBytes: 0,
      width: 0,
      height: 0,
      qualityTier: "missing",
      hotspotReady: false,
    }),
    sourceKind: bestCandidate ? "low_quality_pending" : "fallback_pending",
  };
});

const fallbackPlatforms = logoCatalog.filter(
  (item) => ["fallback_pending", "low_quality_pending"].includes(item.sourceKind),
);
const fallbackResults = await mapConcurrent(
  fallbackPlatforms,
  Math.min(concurrency, 12),
  async (platform) => [
    platform.platformKey,
    reuseLocalOnly ? null : await resolveFallbackLogo(platform),
  ],
  (completed, total) => {
    const percent = Math.floor((completed / total) * 100);
    if (percent >= lastReported + 5 || completed === total) {
      lastReported = percent;
      console.log(`Platform logo fallback progress: ${completed}/${total} (${percent}%)`);
    }
  },
);
const fallbackAssetMap = new Map(fallbackResults);
logoCatalog = logoCatalog.map((platform) => {
  if (!["fallback_pending", "low_quality_pending"].includes(platform.sourceKind)) {
    return platform;
  }
  const fallback = fallbackAssetMap.get(platform.platformKey);
  if (fallback && assetQualityScore(fallback) > assetQualityScore(platform)) {
    return {
      ...platform,
      ...fallback,
    };
  }
  if (platform.assetUrl) {
    return {
      ...platform,
      sourceKind: "low_quality_local",
    };
  }
  const defaultMetadata = inspectAssetFile(
    path.join(publicLogoRoot, "platform-default.svg"),
    "image/svg+xml",
  );
  return {
    ...platform,
    assetUrl: defaultAssetUrl,
    contentType: "image/svg+xml",
    ...defaultMetadata,
    sourceKind: platform.resolvedHost ? "download_failed_default" : "missing_host_default",
  };
});
logoCatalog = reuseUniqueSameNameAssets(logoCatalog).map((platform) => {
  if (!shouldRequireHotspotReady(platform.platformKey) || platform.hotspotReady) {
    return platform;
  }
  return {
    ...platform,
    sourceKind: platform.assetUrl === defaultAssetUrl
      ? platform.sourceKind
      : "low_quality_local",
  };
});

const output = {
  schemaVersion: "hotspot-platform-logo-catalog-v2",
  generatedAt: new Date().toISOString(),
  inventorySha256: crypto
    .createHash("sha256")
    .update(fs.readFileSync(inventoryPath))
    .digest("hex"),
  platformCount: logoCatalog.length,
  uniqueHostCount: hosts.length,
  localAssetCount: new Set(logoCatalog.map((item) => item.assetUrl)).size,
  platforms: logoCatalog.sort(
    (left, right) => left.platformKey.localeCompare(right.platformKey),
  ),
  acquisitionSummary: {
    explicitLogoUrlCount: explicitLogoUrls.length,
    failedExplicitLogoUrlCount: failedExplicitLogoUrls.length,
    downloadedHostCount: downloadedHosts.length,
    reusedHostCount: reusedHosts.length,
    failedHostCount: failedHosts.length,
    missingHostPlatformCount: logoCatalog.filter(
      (item) => item.sourceKind === "missing_host_default",
    ).length,
    bundledFallbackPlatformCount: logoCatalog.filter(
      (item) => item.sourceKind === "bundled",
    ).length,
    defaultFallbackPlatformCount: logoCatalog.filter(
      (item) => item.sourceKind.endsWith("_default"),
    ).length,
    siteIconPlatformCount: logoCatalog.filter(
      (item) => item.sourceKind === "site_icon",
    ).length,
    siteManifestPlatformCount: logoCatalog.filter(
      (item) => item.sourceKind === "site_manifest",
    ).length,
    feedImagePlatformCount: logoCatalog.filter(
      (item) => item.sourceKind === "feed_image",
    ).length,
    feedSiteLogoPlatformCount: logoCatalog.filter(
      (item) => item.sourceKind === "feed_site_logo",
    ).length,
    hotspotReadyPlatformCount: logoCatalog.filter((item) => item.hotspotReady).length,
    lowQualityPlatformCount: logoCatalog.filter(
      (item) => ["low", "tiny", "unknown"].includes(item.qualityTier),
    ).length,
    requestedPlatformCount: requestedPlatformKeys.size,
    requestedHotspotReadyCount: logoCatalog.filter(
      (item) => requestedPlatformKeys.has(item.platformKey) && item.hotspotReady,
    ).length,
    failedExplicitLogoUrls,
    failedHosts,
  },
};

fs.writeFileSync(catalogPath, `${JSON.stringify(output, null, 2)}\n`);
verifyCatalog(inventory);
const referencedCatalogAssets = new Set(
  output.platforms
    .map((item) => assetPath(item.assetUrl))
    .filter((filePath) => filePath.includes(`${path.sep}catalog${path.sep}`)),
);
for (const fileName of fs.readdirSync(outputDir)) {
  const filePath = path.join(outputDir, fileName);
  if (fs.statSync(filePath).isFile() && !referencedCatalogAssets.has(filePath)) {
    fs.unlinkSync(filePath);
  }
}

console.log(JSON.stringify({
  checkOnly: false,
  forceDownload,
  refreshLowQuality,
  requestedPlatformCount: requestedPlatformKeys.size,
  platformCount: output.platformCount,
  uniqueHostCount: output.uniqueHostCount,
  localAssetCount: output.localAssetCount,
  ...output.acquisitionSummary,
  catalogPath,
}, null, 2));
