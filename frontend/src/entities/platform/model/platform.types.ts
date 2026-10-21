export interface PlatformEntry {
  key: string;
  /** 同一平台的不同创作入口共用真实账号目录。 */
  platformKey?: string;
  contentType?: "article" | "image";
  sceneKey?: string;
  label: string;
  mark: string;
  tone: string;
  description: string;
  logoSrc?: string | undefined;
  mvpEnabled?: boolean | undefined;
  badge?: string | undefined;
}
