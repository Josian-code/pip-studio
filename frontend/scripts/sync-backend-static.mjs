import { cp, mkdir, readdir, rm } from "node:fs/promises";
import { fileURLToPath } from "node:url";
import path from "node:path";

import "./clean-backend-static.mjs";

const scriptDir = path.dirname(fileURLToPath(import.meta.url));
const frontendDist = path.resolve(scriptDir, "../dist");
const backendStaticDirs = [
  path.resolve(scriptDir, "../../src/main/resources/static"),
  path.resolve(scriptDir, "../../target/classes/static"),
];
const backendResourceRoot = path.resolve(scriptDir, "../../src/main/resources");
const backendClassesRoot = path.resolve(scriptDir, "../../target/classes");
const backendResourceDirs = ["template_assets", "templates"];

await rm(path.join(frontendDist, "platform-logos"), {
  force: true,
  recursive: true,
});

await rm(path.join(frontendDist, "portal-assets"), {
  force: true,
  recursive: true,
});

await rm(path.join(frontendDist, "pip-brand-icon.png"), {
  force: true,
});

await Promise.all(
  backendStaticDirs.map(async (backendStatic) => {
    await mkdir(backendStatic, { recursive: true });
    const entries = await readdir(frontendDist, { withFileTypes: true });
    const contentEntries = entries.filter((entry) => !["admin", "index.html"].includes(entry.name));

    await Promise.all(
      contentEntries.map((entry) =>
        cp(path.join(frontendDist, entry.name), path.join(backendStatic, entry.name), {
          recursive: entry.isDirectory(),
          force: true,
        })
      )
    );

    // 最后替换入口文件，确保新 index 引用的所有 chunk 已经存在。
    await cp(path.join(frontendDist, "index.html"), path.join(backendStatic, "index.html"), {
      force: true,
    });
  }),
);

await Promise.all(
  backendResourceDirs.map(async (entry) => {
    const source = path.join(backendResourceRoot, entry);
    const target = path.join(backendClassesRoot, entry);
    await rm(target, {
      force: true,
      recursive: true,
    });
    await cp(source, target, {
      recursive: true,
      force: true,
    });
  }),
);
