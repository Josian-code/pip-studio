import { existsSync } from "node:fs";
import { mkdir, mkdtemp, rm, writeFile } from "node:fs/promises";
import { execFile } from "node:child_process";
import { tmpdir } from "node:os";
import path, { dirname, resolve } from "node:path";
import { promisify } from "node:util";
import { fileURLToPath } from "node:url";

const currentDir = dirname(fileURLToPath(import.meta.url));
const frontendRoot = resolve(currentDir, "..");
const outputDir = resolve(frontendRoot, "public/work-cover-presets");
const execFileAsync = promisify(execFile);

const apiBaseUrl =
  process.env.WORK_COVER_IMAGE_BASE_URL || process.env.PORTAL_IMAGE_BASE_URL || "https://api.openai.com/v1";
const apiKey = process.env.WORK_COVER_IMAGE_API_KEY || process.env.PORTAL_IMAGE_API_KEY || process.env.OPENAI_API_KEY;
const model = process.env.WORK_COVER_IMAGE_MODEL || process.env.PORTAL_IMAGE_MODEL || "gpt-image-2";
const force = process.env.WORK_COVER_IMAGE_FORCE === "1";
const dryRun = process.env.WORK_COVER_IMAGE_DRY_RUN === "1";
const assetFilter = process.env.WORK_COVER_IMAGE_ASSET_FILTER || "";
const outputSuffix = process.env.WORK_COVER_IMAGE_OUTPUT_SUFFIX || "";
const targetSize = process.env.WORK_COVER_IMAGE_TARGET_SIZE || "1600x992";
const requestSize = process.env.WORK_COVER_IMAGE_REQUEST_SIZE || "1536x1024";
const quality = process.env.WORK_COVER_IMAGE_QUALITY || "";

const baseStyle =
  "Pip Studio portal-style premium 3D product illustration for a small work-card preview area, same visual language as the portal capability cards: saturated single-color backdrop, cream-white rounded product panels, soft studio shadow, crisp clay-like depth, colorful but controlled UI objects, centered composition that remains clear after cropping to a 248x154 card cover, no readable text, no real logos, no brand names, no people, no robot, no clutter";

const assets = [
  {
    file: "text.png",
    prompt:
      "Text content preset cover. Use a rich purple or violet-blue background. Show one large cream article sheet, abstract paragraph lines, outline cards, title blocks, editing pen nib, small topic chips and publish checklist chips. Accents in blue, coral and yellow. Clear central document, portal capability-card style.",
  },
  {
    file: "image.png",
    prompt:
      "Image content preset cover. Use a warm golden yellow background, lively but not noisy. Show a design canvas with image thumbnails, crop handles, color swatches, style reference tiles, prompt cards and a few floating creative icons. Accents in purple, blue, cyan, lime and coral, similar color richness to a visual creative radar card. Portal capability-card style.",
  },
  {
    file: "video.png",
    prompt:
      "Motion media preset cover. Brighter premium video editor card, still dark but not heavy: use deep indigo, soft graphite and muted violet surfaces with gentle blue-purple rim light. Keep the same content idea as a professional editing console, but add portal capability-card elements: floating rounded chips, circular control buttons, small scene cards, a clean frame strip, progress bar, soft clay-like 3D depth and clear studio shadows. Use one electric blue play tile plus restrained cyan, violet and coral accents. Avoid toy-like colors, beige, yellow, flat cyan, cheap neon and bottom cropping. Sophisticated Apple-like pro video tool feeling, matching the portal 3D capability-card style.",
  },
  {
    file: "audio.png",
    prompt:
      "Audio content preset cover. Use a purple-red or magenta background. Show a large colorful waveform, podcast script card, microphone button, rhythm chips, equalizer blocks, sound timeline and small music note objects. Accents in cyan, violet, coral and lime. Energetic but refined, portal capability-card style.",
  },
];

function outputFileName(file) {
  return outputSuffix ? file.replace(/(\.[^.]+)$/, `${outputSuffix}$1`) : file;
}

function parseSize(size) {
  const match = /^(\d+)x(\d+)$/.exec(size);
  if (!match) throw new Error(`invalid size: ${size}`);
  return {
    width: Number.parseInt(match[1], 10),
    height: Number.parseInt(match[2], 10),
  };
}

async function imageDimensions(filePath) {
  const { stdout } = await execFileAsync("sips", ["-g", "pixelWidth", "-g", "pixelHeight", filePath]);
  const widthMatch = /pixelWidth:\s*(\d+)/.exec(stdout);
  const heightMatch = /pixelHeight:\s*(\d+)/.exec(stdout);
  if (!widthMatch || !heightMatch) throw new Error(`failed to read image dimensions for ${filePath}`);
  return {
    width: Number.parseInt(widthMatch[1], 10),
    height: Number.parseInt(heightMatch[1], 10),
  };
}

async function normalizeImage(inputPath, outputPath) {
  const target = parseSize(targetSize);
  const source = await imageDimensions(inputPath);
  const sourceAspect = source.width / source.height;
  const targetAspect = target.width / target.height;
  let cropWidth = source.width;
  let cropHeight = source.height;

  if (Math.abs(sourceAspect - targetAspect) > 0.002) {
    if (sourceAspect > targetAspect) {
      cropWidth = Math.round(source.height * targetAspect);
    } else {
      cropHeight = Math.round(source.width / targetAspect);
    }
  }

  const workDir = await mkdtemp(resolve(tmpdir(), "work-cover-"));
  try {
    const cropPath = resolve(workDir, "crop.png");
    const resizeInput = cropWidth === source.width && cropHeight === source.height ? inputPath : cropPath;
    if (resizeInput === cropPath) {
      await execFileAsync("sips", ["-c", String(cropHeight), String(cropWidth), inputPath, "--out", cropPath]);
    }
    await execFileAsync("sips", ["-z", String(target.height), String(target.width), resizeInput, "--out", outputPath]);
  } finally {
    await rm(workDir, { recursive: true, force: true });
  }
}

async function downloadUrl(url) {
  const response = await fetch(url);
  if (!response.ok) throw new Error(`download failed with ${response.status}`);
  return Buffer.from(await response.arrayBuffer());
}

async function requestImage(asset) {
  const response = await fetch(`${apiBaseUrl}/images/generations`, {
    method: "POST",
    headers: {
      Authorization: `Bearer ${apiKey}`,
      "Content-Type": "application/json",
    },
    body: JSON.stringify({
      model,
      prompt: `${baseStyle}. ${asset.prompt}`,
      size: requestSize,
      n: 1,
      ...(quality ? { quality } : {}),
    }),
  });
  const payload = await response.json();
  if (!response.ok) {
    throw new Error(payload?.error?.message || payload?.message || `image request failed with ${response.status}`);
  }
  const item = payload?.data?.[0];
  if (item?.b64_json) return Buffer.from(item.b64_json, "base64");
  if (item?.url) return downloadUrl(item.url);
  throw new Error("image response missing b64_json and url");
}

function selectedAssets() {
  return assetFilter ? assets.filter((asset) => asset.file.includes(assetFilter)) : assets;
}

async function generateAsset(asset) {
  const outputFile = outputFileName(asset.file);
  const outputPath = resolve(outputDir, outputFile);
  if (!force && existsSync(outputPath)) {
    console.log(`skip ${outputFile}`);
    return;
  }
  if (dryRun) {
    console.log(`dry-run ${outputFile} request=${requestSize} target=${targetSize}`);
    return;
  }

  const sourceDir = await mkdtemp(resolve(tmpdir(), "work-cover-source-"));
  try {
    const sourcePath = resolve(sourceDir, outputFile);
    await writeFile(sourcePath, await requestImage(asset));
    await mkdir(path.dirname(outputPath), { recursive: true });
    await normalizeImage(sourcePath, outputPath);
    console.log(`saved ${outputFile}`);
  } finally {
    await rm(sourceDir, { recursive: true, force: true });
  }
}

if (!dryRun && !apiKey) {
  console.error("WORK_COVER_IMAGE_API_KEY or OPENAI_API_KEY is required.");
  process.exit(1);
}

await mkdir(outputDir, { recursive: true });
for (const asset of selectedAssets()) {
  await generateAsset(asset);
}
