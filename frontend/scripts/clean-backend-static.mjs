import { rm } from "node:fs/promises";
import { fileURLToPath } from "node:url";
import path from "node:path";

const scriptDir = path.dirname(fileURLToPath(import.meta.url));
const backendStaticDirs = [
  path.resolve(scriptDir, "../../src/main/resources/static"),
  path.resolve(scriptDir, "../../target/classes/static"),
];

const generatedEntries = [
  ".DS_Store",
  "static",
  "account-assets",
  "brand-assets",
  "pip-brand-icon.png",
  "app-static",
  "platform-logos",
  "portal-assets",
];

const generatedNestedEntries = [
  "assets/images/platform-logos",
];

// index.html 和带 hash 的 assets 必须保留到新构建复制完成，避免已打开页面的懒加载路由瞬间失效。
await Promise.all(
  backendStaticDirs.flatMap((dir) =>
    [
      ...generatedEntries.map((entry) => path.join(dir, entry)),
      ...generatedNestedEntries.map((entry) => path.join(dir, entry)),
    ].map((entryPath) =>
      rm(entryPath, {
        force: true,
        recursive: true,
      })
    )
  )
);
