import type { AccountContentDefaults } from '../api/account-content-defaults.types';

import { PLATFORM_INITIAL_CONTENT_DEFAULTS } from '../config/platform-content-defaults.constant';

/** 仅补齐已选形式的空值；画布整组继承，不混合比例与像素，也不改写传入对象。 */
export function initializePlatformContentDefaults(
  types: string[], value?: AccountContentDefaults | null,
): AccountContentDefaults {
  return Object.fromEntries(Object.entries(PLATFORM_INITIAL_CONTENT_DEFAULTS)
    .filter(([type]) => types.includes(type))
    .map(([type, initial]) => {
      const current = value?.[type as keyof AccountContentDefaults];
      return [type, JSON.parse(JSON.stringify({
        ...initial,
        ...Object.fromEntries(Object.entries(current || {}).filter(([, field]) => field != null && field !== '')),
      }))];
    }));
}
