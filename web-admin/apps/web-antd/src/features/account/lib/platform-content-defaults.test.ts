import { readFileSync } from 'node:fs';
import { resolve } from 'node:path';
import { describe, expect, it } from 'vitest';

import { PLATFORM_INITIAL_CONTENT_DEFAULTS } from '../config/platform-content-defaults.constant';
import { initializePlatformContentDefaults } from './platform-content-defaults';

describe('platform creation defaults', () => {
  it('initializes every selected type and excludes deselected types', () => {
    expect(initializePlatformContentDefaults(['article', 'image', 'video', 'audio']))
      .toEqual(PLATFORM_INITIAL_CONTENT_DEFAULTS);
    expect(initializePlatformContentDefaults(['image'], PLATFORM_INITIAL_CONTENT_DEFAULTS))
      .toEqual({ image: PLATFORM_INITIAL_CONTENT_DEFAULTS.image });
    expect(initializePlatformContentDefaults([])).toEqual({});
  });

  it('fills only empty fields, preserves false and replaces canvas as a whole', () => {
    const existing = {
      video: { subtitles: false, durationSeconds: 90, canvas: { mode: 'pixels' as const, widthPx: 1080, heightPx: 1920 } },
      audio: { language: '', pace: null },
    };
    const result = initializePlatformContentDefaults(['video', 'audio'], existing);
    expect(result.video).toEqual({ ...PLATFORM_INITIAL_CONTENT_DEFAULTS.video, ...existing.video });
    expect(result.video?.canvas).not.toHaveProperty('ratioWidth');
    expect(result.audio).toEqual(PLATFORM_INITIAL_CONTENT_DEFAULTS.audio);
    result.video!.canvas!.widthPx = 640;
    expect(existing.video.canvas.widthPx).toBe(1080);
  });

  it('keeps initialization SQL consistent with the editor presets', () => {
    const sql = readFileSync(resolve(import.meta.dirname, '../../../../../../../sql/account/02_init_data.sql'), 'utf8');
    expect(JSON.parse(sql.split('$content_defaults$')[1]!)).toEqual(PLATFORM_INITIAL_CONTENT_DEFAULTS);
  });
});
