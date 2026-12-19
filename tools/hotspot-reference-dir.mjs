import path from "node:path";

// 离线调研的第三方输入和临时报告，与系统目录的生成相互独立。
export const referenceDir = path.resolve(
  process.env.HOTSPOT_REFERENCE_DATA_DIR || path.join(import.meta.dirname, ".cache/hotspot-reference-coverage"),
);
