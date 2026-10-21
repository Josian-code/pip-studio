import type { AccountCanvas, AccountContentDefaults } from '../api/account-content-defaults.types';

/** 独立字段继承，画布始终整体取一层，false 等显式值不会被当作缺省。 */
export function accountDefaultValue<T>(account: T | null | undefined, platform: T | null | undefined) {
  if (account !== undefined && account !== null && account !== '')
    return { value: account, source: '账号自定义' };
  if (platform !== undefined && platform !== null && platform !== '')
    return { value: platform, source: '平台建议' };
  return { value: undefined, source: '暂无建议，由本次创作决定' };
}

function canvasText(value?: AccountCanvas) {
  if (!value) return undefined;
  if (value.mode === 'ratio' && value.ratioWidth && value.ratioHeight)
    return `${value.ratioWidth}:${value.ratioHeight}`;
  if (value.mode === 'pixels' && value.widthPx && value.heightPx)
    return `${value.widthPx} × ${value.heightPx} 像素`;
  return '未完整配置画布';
}
function display(value: unknown) {
  if (value === undefined || value === null) return '未设置';
  if (typeof value === 'boolean') return value ? '是' : '否';
  return String(value);
}

export function accountContentDefaultSections(
  account?: AccountContentDefaults | null,
  platform?: AccountContentDefaults | null,
) {
  function field(label: string, own: unknown, inherited: unknown) {
    const resolved = accountDefaultValue(own, inherited);
    return { label, value: display(resolved.value), source: resolved.source };
  }
  function canvas(label: string, own?: AccountCanvas | null, inherited?: AccountCanvas | null) {
    const resolved = accountDefaultValue(own, inherited);
    return { label, value: display(canvasText(resolved.value)), source: resolved.source };
  }
  return [
    { type: 'article', title: '图文', lines: [
      field('目标字数', account?.article?.targetWords, platform?.article?.targetWords),
      field('段落数量', account?.article?.paragraphCount, platform?.article?.paragraphCount),
      field('配图数量（张）', account?.article?.imageCount, platform?.article?.imageCount),
    ] },
    { type: 'image', title: '图片', lines: [
      canvas('画布', account?.image?.canvas, platform?.image?.canvas),
      field('生成张数', account?.image?.imageCount, platform?.image?.imageCount),
    ] },
    { type: 'video', title: '视频', lines: [
      canvas('画布', account?.video?.canvas, platform?.video?.canvas),
      field('时长（秒）', account?.video?.durationSeconds, platform?.video?.durationSeconds),
      field('分辨率', account?.video?.resolution, platform?.video?.resolution),
      field('帧率（帧/秒）', account?.video?.frameRate, platform?.video?.frameRate),
      field('字幕', account?.video?.subtitles, platform?.video?.subtitles),
    ] },
    { type: 'audio', title: '音频', lines: [
      field('时长（秒）', account?.audio?.durationSeconds, platform?.audio?.durationSeconds),
      field('语言', account?.audio?.language, platform?.audio?.language),
      field('声音偏好', account?.audio?.voice, platform?.audio?.voice),
      field('语速倍率', account?.audio?.pace, platform?.audio?.pace),
    ] },
  ];
}
