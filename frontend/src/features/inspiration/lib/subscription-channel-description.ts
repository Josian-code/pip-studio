interface SubscriptionChannelDescriptionSource {
  channelDescription?: string | undefined;
  channelName?: string | undefined;
  entryType?: string | undefined;
  platformName?: string | undefined;
}

const INTERNAL_DESCRIPTION_PATTERNS = [
  /第[一二三四五六七八九十\d]+批.*验证/iu,
  /待(?:我方)?验证/iu,
  /系统已验证收录/iu,
  /rss\s*验证渠道/iu,
  /进入.*验证/iu,
  /验证.*(?:目录|采集|渠道)/iu,
  /进入.*目录/iu,
  /候选/iu,
  /配置待补/iu,
  /内部采集/iu,
  /\bfallback\b/iu,
  /\bruntime\b/iu,
  /\bpass(?:_with_fallback)?\b/iu,
  /content-type/iu,
];

function normalizedDisplayName(value: string): string {
  return value
    .normalize("NFKC")
    .toLocaleLowerCase()
    .replace(/[\s\-_/|·:：()[\]（）]+/gu, "");
}

export function isInternalSubscriptionChannelDescription(
  description: string | undefined
): boolean {
  const value = String(description || "").trim();
  return value.length > 0 && INTERNAL_DESCRIPTION_PATTERNS.some((pattern) => pattern.test(value));
}

export function subscriptionChannelDescription(
  item: SubscriptionChannelDescriptionSource
): string {
  const description = String(item.channelDescription || "").trim();
  if (description && !isInternalSubscriptionChannelDescription(description)) {
    return description;
  }

  const platformName = String(item.platformName || "").trim();
  const channelName = String(item.channelName || "").trim();
  const sameName =
    normalizedDisplayName(platformName) === normalizedDisplayName(channelName);
  const subject =
    sameName || !channelName
      ? platformName || channelName || "该频道"
      : `${platformName || "该平台"}的${channelName}`;

  return item.entryType && item.entryType !== "executable_channel"
    ? `${subject}订阅模板，填写必要参数后即可订阅。`
    : `${subject}，提供最新订阅内容。`;
}
