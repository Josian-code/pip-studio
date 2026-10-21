import assert from "node:assert/strict";
import { execFileSync } from "node:child_process";
import { readFile, readdir, rename, stat } from "node:fs/promises";
import path from "node:path";
import { fileURLToPath } from "node:url";
import { imageSize } from "image-size";

const root = fileURLToPath(new URL("..", import.meta.url));
const assetRoot = path.join(root, "public/portal-assets");
const config = await readFile(path.join(root, "src/features/portal/config/portal-content.ts"), "utf8");
const finale = await readFile(path.join(root, "src/features/portal/ui/blocks/PortalFinaleSection.vue"), "utf8");
const names = new Set([...config.matchAll(/\basset\("([^"]+)"\)/g)].map((match) => `${match[1]}.png`));
for (const match of finale.matchAll(/assets\/images\/portal-assets\/([^"']+)\.(?:png|webp)/g)) {
  names.add(`${path.basename(match[1])}.png`);
}
assert(names.size > 0, "No referenced portal assets found");

const files = await readdir(assetRoot, { recursive: true });
let sourceBytes = 0;
let outputBytes = 0;
for (const name of names) {
  const matches = files.filter((file) => path.basename(file) === name);
  assert.equal(matches.length, 1, `Expected one PNG source for ${name}`);
  const source = path.join(assetRoot, matches[0]);
  const output = source.replace(/\.png$/, ".webp");
  const temporary = `${output}.tmp`;
  execFileSync("cwebp", ["-quiet", "-q", "88", "-m", "6", "-sharp_yuv", source, "-o", temporary]);
  const sourceSize = imageSize(await readFile(source));
  const outputSize = imageSize(await readFile(temporary));
  assert.equal(outputSize.width, sourceSize.width, `Width changed: ${name}`);
  assert.equal(outputSize.height, sourceSize.height, `Height changed: ${name}`);
  await rename(temporary, output);
  sourceBytes += (await stat(source)).size;
  outputBytes += (await stat(output)).size;
}
console.log(
  `${names.size} portal images: ${sourceBytes} -> ${outputBytes} bytes (${(100 - (outputBytes / sourceBytes) * 100).toFixed(1)}% smaller)`
);
