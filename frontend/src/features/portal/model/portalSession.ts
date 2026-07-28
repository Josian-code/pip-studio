type PortalRecord = Record<string, unknown>;

export type PortalUserNavSummary = {
  accountName: string;
  authenticated: boolean;
  avatarInitial: string;
  avatarUrl: string;
};

function isRecord(value: unknown): value is PortalRecord {
  return Boolean(value && typeof value === "object" && !Array.isArray(value));
}

function stringField(record: PortalRecord | null, keys: string[]): string {
  if (!record) return "";
  for (const key of keys) {
    const value = record[key];
    if (typeof value === "string" && value.trim()) {
      return value.trim();
    }
  }
  return "";
}

function avatarInitial(accountName: string): string {
  const first = Array.from(accountName.trim())[0];
  return first ? first.toLocaleUpperCase("zh-CN") : "U";
}

export function resolvePortalUserNavSummary(session: unknown): PortalUserNavSummary {
  const sessionRecord = isRecord(session) ? session : null;
  const user = isRecord(sessionRecord?.["user"]) ? sessionRecord["user"] : null;
  const authenticated = Boolean(sessionRecord?.["authenticated"]);
  const accountName = authenticated ? stringField(user, ["name", "username", "email"]) || "已登录账号" : "未登录";

  return {
    accountName,
    authenticated,
    avatarInitial: avatarInitial(accountName),
    avatarUrl: authenticated ? stringField(user, ["avatarUrl", "avatar"]) : "",
  };
}
