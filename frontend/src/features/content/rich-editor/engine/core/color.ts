export type RgbColor = {
  r: number;
  g: number;
  b: number;
};

export function hexToRgb(hex: unknown): RgbColor | null {
  const normalized = String(hex || "")
    .trim()
    .replace("#", "");
  if (!/^[\da-f]{6}$/i.test(normalized)) return null;
  return {
    r: parseInt(normalized.slice(0, 2), 16),
    g: parseInt(normalized.slice(2, 4), 16),
    b: parseInt(normalized.slice(4, 6), 16),
  };
}

export function rgbStringToHex(colorText: unknown): string {
  const value = String(colorText || "").trim();
  if (/^#[\da-f]{6}$/i.test(value)) return value.toLowerCase();
  const match = value.match(/rgba?\((\d+)\s*,\s*(\d+)\s*,\s*(\d+)(?:\s*,\s*([\d.]+))?\)/i);
  if (!match) return "";
  const alpha = match[4];
  if (alpha !== undefined && Number(alpha) <= 0) return "";
  return `#${[match[1], match[2], match[3]].map((item) => Number(item).toString(16).padStart(2, "0")).join("")}`;
}

export function darkenHex(hex: unknown, factor = 0.22): string {
  const rgb = hexToRgb(hex);
  if (!rgb) return "#07c160";
  const scale = Math.max(0, 1 - factor);
  return `#${[rgb.r, rgb.g, rgb.b]
    .map((item) =>
      Math.max(0, Math.min(255, Math.round(item * scale)))
        .toString(16)
        .padStart(2, "0")
    )
    .join("")}`;
}

export function normalizeHexColorInput(value: unknown, fallback = ""): string {
  const text = String(value || "")
    .trim()
    .replace(/^#?/, "#")
    .toLowerCase();
  return /^#[\da-f]{6}$/i.test(text) ? text : fallback;
}

export function coerceStyleColor(value: unknown, fallback = ""): string {
  const raw = String(value || "").trim();
  if (!raw) return fallback;
  const normalized = normalizeHexColorInput(raw);
  if (normalized) return normalized;
  const hexMatch = raw.match(/#[\da-f]{6}/i);
  if (hexMatch) {
    return normalizeHexColorInput(hexMatch[0], fallback);
  }
  const rgbMatch = raw.match(/rgba?\([^)]+\)/i);
  if (rgbMatch) {
    return rgbStringToHex(rgbMatch[0]) || fallback;
  }
  return fallback;
}
