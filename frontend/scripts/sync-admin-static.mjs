import { cp, mkdir, rm } from "node:fs/promises";
import { fileURLToPath } from "node:url";
import path from "node:path";

const scriptDir = path.dirname(fileURLToPath(import.meta.url));
const adminDist = path.resolve(scriptDir, "../../web-admin/apps/web-antd/dist");
const backendStaticDirs = [
  path.resolve(scriptDir, "../../src/main/resources/static"),
  path.resolve(scriptDir, "../../target/classes/static"),
];

await Promise.all(
  backendStaticDirs.map(async (staticRoot) => {
    const adminTarget = path.join(staticRoot, "admin");
    await rm(adminTarget, { force: true, recursive: true });
    await rm(path.join(staticRoot, "admin-app"), {
      force: true,
      recursive: true,
    });
    await mkdir(staticRoot, { recursive: true });
    await cp(adminDist, adminTarget, { force: true, recursive: true });
  }),
);
