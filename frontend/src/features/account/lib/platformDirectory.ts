import { findPlatformEntry, normalizePlatformKey } from "@/entities/platform";
import type { PlatformEntry } from "@/entities/platform";
import type { WorkspacePlatformSummary } from "../api/account-directory.api";

/** 平台展示别名只在请求边界转换，其他平台保持服务端稳定键。 */
export function accountPlatformKey(value: unknown): string {
  const raw = String(value ?? "").trim();
  const key = normalizePlatformKey(raw, "");
  if (key === "wechat-official") return "wechat_mp";
  if (key === "shipinhao") return "wechat_channels";
  return raw;
}

/** 平台目录决定名称和对象，静态清单只提供已有品牌图标。 */
export function platformDirectoryEntry(platform: Pick<WorkspacePlatformSummary, "platformKey" | "name" | "logoUrl">): PlatformEntry {
  const brand = findPlatformEntry(platform.platformKey);
  return {
    key: platform.platformKey,
    label: platform.name || platform.platformKey,
    mark: brand?.mark || (platform.name || platform.platformKey).slice(0, 1),
    tone: brand?.tone || "other",
    description: "",
    ...(platform.logoUrl || brand?.logoSrc ? { logoSrc: platform.logoUrl || brand?.logoSrc } : {}),
  };
}

/** 新建门禁不代表连接或发送能力；停用和缺失目录仍保留已有账号。 */
export function platformAccountAddBlocker(platform: WorkspacePlatformSummary | null): string {
  if (!platform?.catalogAvailable) return "平台目录暂不可用，已有账号仍可维护";
  if (platform.status !== "active") return "平台已停用，已有账号仍可维护";
  if (!platform.allowAddAccount) return "当前平台暂不允许新增账号";
  return "";
}
