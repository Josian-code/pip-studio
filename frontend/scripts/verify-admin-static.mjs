import { readFile, readdir, stat } from "node:fs/promises";
import { fileURLToPath } from "node:url";
import path from "node:path";

const scriptDir = path.dirname(fileURLToPath(import.meta.url));
const adminDist = path.resolve(scriptDir, "../../web-admin/apps/web-antd/dist");
const staticRoots = [
  { label: "web-admin dist", dir: adminDist },
  {
    label: "src/main/resources/static/admin",
    dir: path.resolve(scriptDir, "../../src/main/resources/static/admin"),
  },
  {
    label: "target/classes/static/admin",
    dir: path.resolve(scriptDir, "../../target/classes/static/admin"),
  },
];
const publicPrefix = "/pip/admin/";

async function pathExists(target) {
  try {
    await stat(target);
    return true;
  } catch (error) {
    if (error?.code === "ENOENT") return false;
    throw error;
  }
}

async function collectManifest(dir, relativeRoot = dir) {
  const entries = await readdir(dir, { withFileTypes: true });
  const manifest = new Map();
  for (const entry of entries) {
    const fullPath = path.join(dir, entry.name);
    if (entry.isDirectory()) {
      for (const [filePath, size] of await collectManifest(fullPath, relativeRoot)) {
        manifest.set(filePath, size);
      }
      continue;
    }
    manifest.set(path.relative(relativeRoot, fullPath), (await stat(fullPath)).size);
  }
  return manifest;
}

function referencedStaticFiles(indexHtml) {
  return [...indexHtml.matchAll(/(?:src|href)=["']([^"']+)["']/g)]
    .map((match) => match[1])
    .filter((value) => value && !value.startsWith("data:"));
}

const errors = [];
const sourceManifest = await collectManifest(adminDist);

for (const root of staticRoots) {
  const indexPath = path.join(root.dir, "index.html");
  if (!(await pathExists(indexPath))) {
    errors.push(`${root.label} 缺少 index.html`);
    continue;
  }

  const manifest = await collectManifest(root.dir);
  for (const [filePath, size] of sourceManifest) {
    if (!manifest.has(filePath)) {
      errors.push(`${root.label} 缺少 ${filePath}`);
    } else if (manifest.get(filePath) !== size) {
      errors.push(`${root.label} 文件大小不一致 ${filePath}`);
    }
  }
  for (const filePath of manifest.keys()) {
    if (!sourceManifest.has(filePath)) {
      errors.push(`${root.label} 多出 ${filePath}`);
    }
  }

  const indexHtml = await readFile(indexPath, "utf8");
  for (const reference of referencedStaticFiles(indexHtml)) {
    if (!reference.startsWith(publicPrefix)) {
      errors.push(`${root.label} 入口资源未使用 ${publicPrefix} 前缀：${reference}`);
      continue;
    }
    const relativePath = reference.slice(publicPrefix.length).split(/[?#]/, 1)[0];
    if (relativePath && !(await pathExists(path.join(root.dir, relativePath)))) {
      errors.push(`${root.label} 入口引用不存在：${relativePath}`);
    }
  }
}

if (errors.length > 0) {
  console.error("管理台 static 打包结构不符合规范：");
  for (const error of errors) console.error(`- ${error}`);
  process.exit(1);
}

console.log(`管理台 static 打包结构验证通过：${sourceManifest.size} 个文件。`);
