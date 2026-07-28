export const DEFAULT_STICKER_IMAGE_WIDTH = 1280;
export const DEFAULT_STICKER_IMAGE_HEIGHT = 1707;
export const DEFAULT_STICKER_RATIO = `${DEFAULT_STICKER_IMAGE_WIDTH}:${DEFAULT_STICKER_IMAGE_HEIGHT}`;
export const CUSTOM_STICKER_RATIO = "custom";
export const MIN_STICKER_IMAGE_SIZE = 512;
export const MAX_STICKER_IMAGE_SIZE = 4096;
export const HOTSPOT_PAGE_SIZE = 10;

export const STICKER_SOURCE_TYPE_LABELS = {
  hotspot: "热点素材",
  title: "标题主题",
  link: "文章链接",
  upload: "全新创作",
};

export const STICKER_CREATOR_SOURCE_TYPES = Object.keys(STICKER_SOURCE_TYPE_LABELS);

export const STICKER_SIZE_PRESETS = [
  { label: "3:4 推荐 1280×1707", value: DEFAULT_STICKER_RATIO, width: 1280, height: 1707 },
  { label: "4:5 1280×1600", value: "1280:1600", width: 1280, height: 1600 },
  { label: "1:1 1280×1280", value: "1280:1280", width: 1280, height: 1280 },
  { label: "9:16 1080×1920", value: "1080:1920", width: 1080, height: 1920 },
  { label: "16:9 1920×1080", value: "1920:1080", width: 1920, height: 1080 },
  { label: "自定义宽高", value: CUSTOM_STICKER_RATIO },
];

export const STICKER_SIZE_PRESET_VALUES = new Set(
  STICKER_SIZE_PRESETS.filter((item) => item.value !== CUSTOM_STICKER_RATIO).map((item) => item.value)
);

export const STICKER_SIZE_PRESET_OPTIONS = STICKER_SIZE_PRESETS.map((item) => ({
  label: item.label,
  value: item.value,
}));

export const STICKER_COUNT_OPTIONS = Array.from({ length: 9 }, (_, index) => ({
  label: `${index + 1} 张`,
  value: index + 1,
}));

export const STICKER_CAPTION_WORD_OPTIONS = [
  { label: "80 字左右", value: 80 },
  { label: "120 字左右", value: 120 },
  { label: "200 字左右", value: 200 },
  { label: "300 字左右", value: 300 },
  { label: "500 字左右", value: 500 },
];
