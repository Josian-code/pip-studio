/** 创作软建议；平台建议和账号覆盖使用同一结构，不代表生产或投递能力。 */
export interface AccountContentDefaults {
  article?: null | {
    targetWords?: null | number;
    paragraphCount?: null | number;
    imageCount?: null | number;
  };
  image?: null | { canvas?: AccountCanvas | null; imageCount?: null | number };
  video?: null | {
    canvas?: AccountCanvas | null;
    durationSeconds?: null | number;
    resolution?: null | string;
    frameRate?: null | number;
    subtitles?: boolean | null;
  };
  audio?: null | {
    durationSeconds?: null | number;
    language?: null | string;
    voice?: null | string;
    pace?: null | number;
  };
}

/** 画布整组覆盖，比例和像素不能拼接或混用。 */
export interface AccountCanvas {
  mode: 'pixels' | 'ratio';
  ratioWidth?: null | number;
  ratioHeight?: null | number;
  widthPx?: null | number;
  heightPx?: null | number;
}
