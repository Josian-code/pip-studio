type DesktopRequest = {
  mode: "pair" | "resume" | "setup";
  workspaceId: string;
  deviceId: string;
  endpoint: string;
  code?: string;
};
export interface DesktopAssistant {
  postMessage: (action: DesktopRequest | "pause") => Promise<boolean>;
}

/** 仅授权 WKWebView 内的请求。Web 没有本机进程 API，也不探测 localhost。 */
export function desktopAssistant(): DesktopAssistant | undefined {
  if (typeof window === "undefined" || window.top !== window) return;
  const host = window as Window & { webkit?: { messageHandlers?: { pipAssistant?: DesktopAssistant } } };
  const handler = host.webkit?.messageHandlers?.pipAssistant;
  return typeof handler?.postMessage === "function" ? handler : undefined;
}
