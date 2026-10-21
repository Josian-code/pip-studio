import type { AccountContentDefaults } from '../api/account-content-defaults.types';

/** 平台创作建议的初始值；不是平台发布限制或模型参数。 */
export const PLATFORM_INITIAL_CONTENT_DEFAULTS = {
  article: { targetWords: 800, paragraphCount: 6, imageCount: 3 },
  image: { canvas: { mode: 'ratio', ratioWidth: 16, ratioHeight: 9 }, imageCount: 3 },
  video: {
    canvas: { mode: 'ratio', ratioWidth: 16, ratioHeight: 9 },
    durationSeconds: 60, resolution: '1080p', frameRate: 30, subtitles: true,
  },
  audio: { durationSeconds: 60, language: 'zh-CN', voice: '自然清晰', pace: 1 },
} satisfies AccountContentDefaults;
