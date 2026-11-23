import { contentDefaultSource, effectiveContentDefaults } from "@/features/account";
import type { AccountProfileSnapshot } from "@/features/account";
import type { CreativeImageCanvas, CreativeRequirements } from "../api/creative-brief.api";

/** 基础模式用直观篇幅选择，仍提交既有的目标字数字段。 */
export const CREATIVE_ARTICLE_LENGTH_OPTIONS = [
  { label: "简短 · 约 800 字", value: 800 },
  { label: "适中 · 约 1500 字", value: 1500 },
  { label: "详细 · 约 2500 字", value: 2500 },
];

/** 默认值仅用于控件显示；不写入用户本次要求，继承关系由服务端冻结。 */
export function creativeImageControlDefaults(
  profile: AccountProfileSnapshot | null,
  requirements: CreativeRequirements | null | undefined,
  canvases: CreativeImageCanvas[],
) {
  const image = effectiveContentDefaults(profile).image;
  const canvas = image?.canvas;
  const explicitSize = requirements?.widthPx != null || requirements?.heightPx != null;
  let inheritedCanvas: CreativeImageCanvas | null = null;
  if (!explicitSize && canvas?.mode === "pixels" && canvas.widthPx && canvas.heightPx) {
    inheritedCanvas = { widthPx: canvas.widthPx, heightPx: canvas.heightPx };
  } else if (!explicitSize && canvas?.mode === "ratio" && canvas.ratioWidth && canvas.ratioHeight) {
    inheritedCanvas = canvases
      .filter((option) => option.widthPx * canvas.ratioHeight! === option.heightPx * canvas.ratioWidth!)
      .sort((left, right) => left.widthPx * left.heightPx - right.widthPx * right.heightPx
        || left.widthPx - right.widthPx || left.heightPx - right.heightPx)[0] ?? null;
  }
  const widthPx = explicitSize ? requirements?.widthPx : inheritedCanvas?.widthPx;
  const heightPx = explicitSize ? requirements?.heightPx : inheritedCanvas?.heightPx;
  return {
    imageCount: requirements?.imageCount ?? image?.imageCount ?? 1,
    selectedSize: widthPx && heightPx ? `${widthPx}x${heightPx}` : "",
    inheritedCanvas,
    inheritedLabel: canvas?.mode === "ratio" ? `${canvas.ratioWidth}:${canvas.ratioHeight}`
      : canvas?.mode === "pixels" ? `${canvas.widthPx} × ${canvas.heightPx} 像素` : "",
    hasCanvasDefault: Boolean(canvas),
    canvasSource: contentDefaultSource(profile, "image", "canvas"),
    explicitSize,
  };
}
