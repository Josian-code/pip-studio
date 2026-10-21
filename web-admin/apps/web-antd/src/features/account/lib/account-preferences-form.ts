import type { AdminAccountProfileSnapshot } from '../api/account-admin-detail.types';
import type { AccountContentDefaults } from '../api/account-content-defaults.types';

export type AccountProfile = NonNullable<
  AdminAccountProfileSnapshot['profile']
>;
export type AccountProfileDraft = AccountProfile &
  Record<
    | 'positioning'
    | 'domain'
    | 'audience'
    | 'languageTag'
    | 'writingPersona'
    | 'writingStyle'
    | 'visualStyle',
    string
  > & {
    topics: string[];
    constraints: {
      tone: string;
      notes: string;
      avoidTerms: string[];
      mustPreserve: string[];
    };
    contentDefaults: AccountContentDefaults;
    mediaPreferences: NonNullable<AccountProfile['mediaPreferences']>;
  };

/** 编辑副本保留未展示的历史风格；旧图片规格仅在明确保存时迁入统一默认。 */
export function accountProfileDraft(
  snapshot?: AdminAccountProfileSnapshot | null,
): AccountProfileDraft {
  const profile = JSON.parse(
    JSON.stringify(snapshot?.profile || {}),
  ) as Partial<AccountProfile>;
  const image = profile.mediaPreferences?.image;
  const defaults = profile.contentDefaults || {};
  if (snapshot && snapshot.schemaVersion < 3 && !defaults.image && image) {
    const [width, height] = (image.aspectRatio || '').split(':').map(Number);
    defaults.image = {
      ...(width && height
        ? { canvas: { mode: 'ratio', ratioWidth: width, ratioHeight: height } }
        : {}),
      ...(image.imageCount ? { imageCount: image.imageCount } : {}),
    };
  }
  if (image) {
    delete image.aspectRatio;
    delete image.imageCount;
  }
  return {
    positioning: profile.positioning || '',
    domain: profile.domain || '',
    audience: profile.audience || '',
    languageTag: profile.languageTag || '',
    writingPersona: profile.writingPersona || '',
    writingStyle: profile.writingStyle || '',
    visualStyle: profile.visualStyle || '',
    topics: profile.topics || [],
    constraints: {
      tone: profile.constraints?.tone || '',
      notes: profile.constraints?.notes || '',
      avoidTerms: profile.constraints?.avoidTerms || [],
      mustPreserve: profile.constraints?.mustPreserve || [],
    },
    contentDefaults: defaults,
    mediaPreferences: profile.mediaPreferences || {},
  };
}
