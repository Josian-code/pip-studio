import { readFile, readdir, stat } from "node:fs/promises";
import { fileURLToPath } from "node:url";
import path from "node:path";

const scriptDir = path.dirname(fileURLToPath(import.meta.url));
const projectRoot = path.resolve(scriptDir, "..");
const backendStatic = path.resolve(scriptDir, "../../src/main/resources/static");
const backendClassesStatic = path.resolve(scriptDir, "../../target/classes/static");

const staticRoots = [
  { label: "frontend/dist", dir: path.resolve(projectRoot, "dist") },
  { label: "src/main/resources/static", dir: backendStatic },
  { label: "target/classes/static", dir: backendClassesStatic },
];

const forbiddenRootEntries = new Set([
  "static",
  "account-assets",
  "brand-assets",
  "portal-assets",
  "platform-logos",
  "pip-brand-icon.png",
  ".DS_Store",
]);
const forbiddenNestedEntries = ["assets/images/portal"];
const requiredRootEntries = ["index.html", "assets"];
const connectorDownloads = ["pip-publisher.zip", "pip-connector.mjs"];
const connectorSource = await readFile(path.join(projectRoot, "public/connector/pip-connector.mjs"));
const requiredAssetDirs = ["css", "fonts", "images", "js"];
const requiredImageDirs = [
  "account-assets",
  "ai-tool-logos",
  "brand-assets",
  "platform-logos",
  "portal-assets",
  "work-cover-presets",
];
const mirroredPublicAssetDirs = [
  {
    label: "platform logo",
    source: path.resolve(projectRoot, "public/platform-logos"),
    relativeTarget: "assets/images/platform-logos",
  },
];

async function pathExists(target) {
  try {
    await stat(target);
    return true;
  } catch (error) {
    if (error?.code === "ENOENT") return false;
    throw error;
  }
}

async function collectDotStoreFiles(dir) {
  const entries = await readdir(dir, { withFileTypes: true });
  const results = [];

  await Promise.all(
    entries.map(async (entry) => {
      const fullPath = path.join(dir, entry.name);
      if (entry.name === ".DS_Store") {
        results.push(fullPath);
        return;
      }
      if (entry.isDirectory()) {
        results.push(...(await collectDotStoreFiles(fullPath)));
      }
    }),
  );

  return results;
}

async function collectFileManifest(dir, relativeRoot = dir) {
  const entries = await readdir(dir, { withFileTypes: true });
  const manifest = new Map();

  await Promise.all(
    entries.map(async (entry) => {
      const fullPath = path.join(dir, entry.name);
      const relativePath = path.relative(relativeRoot, fullPath);
      if (entry.isDirectory()) {
        for (const [filePath, size] of await collectFileManifest(fullPath, relativeRoot)) {
          manifest.set(filePath, size);
        }
        return;
      }
      manifest.set(relativePath, (await stat(fullPath)).size);
    }),
  );

  return manifest;
}

async function verifyMirroredPublicAssets({ label, source, relativeTarget }) {
  const errors = [];
  const sourceManifest = await collectFileManifest(source);
  const sourceEntries = staticRoots.map(({ label: rootLabel, dir }) => ({
    label: `${rootLabel}/${relativeTarget}`,
    dir: path.join(dir, relativeTarget),
  }));

  for (const target of sourceEntries) {
    const targetManifest = await collectFileManifest(target.dir);
    for (const [relativePath, sourceSize] of sourceManifest) {
      const targetSize = targetManifest.get(relativePath);
      if (targetSize === undefined) {
        errors.push(`${target.label} 缺少 ${relativePath}`);
      } else if (targetSize !== sourceSize) {
        errors.push(`${target.label} 文件大小不一致 ${relativePath}`);
      }
    }
    for (const relativePath of targetManifest.keys()) {
      if (!sourceManifest.has(relativePath)) {
        errors.push(`${target.label} 多出 ${relativePath}`);
      }
    }
  }

  console.log(`${label}校验：${sourceManifest.size} 个文件`);
  return errors;
}

async function verifyStaticRoot({ label, dir }) {
  const entries = new Set(await readdir(dir));
  const errors = [];

  for (const entry of requiredRootEntries) {
    if (!entries.has(entry)) {
      errors.push(`${label} 缺少 ${entry}`);
    }
  }

  for (const name of connectorDownloads) {
    const target = path.join(dir, "assets", "connector", name);
    if (!(await pathExists(target)) || !(await stat(target)).isFile()) {
      errors.push(`${label} 缺少 assets/connector/${name}`);
    } else if (name === "pip-connector.mjs" && !connectorSource.equals(await readFile(target))) {
      errors.push(`${label} 连接器与源文件不一致`);
    }
  }

  for (const entry of entries) {
    if (forbiddenRootEntries.has(entry)) {
      errors.push(`${label} 不允许出现根目录 ${entry}`);
    }
  }

  for (const assetDir of requiredAssetDirs) {
    const target = path.join(dir, "assets", assetDir);
    if (!(await pathExists(target))) {
      errors.push(`${label} 缺少 assets/${assetDir}`);
    }
  }

  for (const imageDir of requiredImageDirs) {
    const target = path.join(dir, "assets", "images", imageDir);
    if (!(await pathExists(target))) {
      errors.push(`${label} 缺少 assets/images/${imageDir}`);
    }
  }

  for (const nestedEntry of forbiddenNestedEntries) {
    const target = path.join(dir, nestedEntry);
    if (await pathExists(target)) {
      errors.push(`${label} 不允许出现重复目录 ${nestedEntry}`);
    }
  }

  const dotStoreFiles = await collectDotStoreFiles(dir);
  for (const dotStoreFile of dotStoreFiles) {
    errors.push(`${label} 不允许出现 ${path.relative(dir, dotStoreFile)}`);
  }

  return errors;
}

const errors = (await Promise.all(staticRoots.map(verifyStaticRoot))).flat();
for (const mirroredAssetDir of mirroredPublicAssetDirs) {
  errors.push(...await verifyMirroredPublicAssets(mirroredAssetDir));
}

if (errors.length > 0) {
  console.error("前端 static 打包结构不符合规范：");
  for (const error of errors) {
    console.error(`- ${error}`);
  }
  process.exit(1);
}

console.log("前端 static 打包结构验证通过。");
