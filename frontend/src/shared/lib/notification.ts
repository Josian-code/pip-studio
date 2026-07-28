import "./notification.css";
import { compactUserMessage } from "./messagePresentation";

type MessageKind = "success" | "error" | "warning" | "info" | "loading";

type MessageInput =
  | string
  | {
      content?: string | undefined;
      key?: string | undefined;
      duration?: number | undefined;
    };

const MESSAGE_TTL = 2200;
const activeNodes = new Map<string, HTMLElement>();
const activeTimers = new Map<string, number>();
const SVG_NS = "http://www.w3.org/2000/svg";

const MESSAGE_ICON_PATHS: Record<MessageKind, string[]> = {
  success: ["M5 12l4 4L19 6"],
  error: ["M6 6l12 12", "M18 6 6 18"],
  warning: ["M12 8v5", "M12 17h.01", "M10.3 4.2 2.4 18a2 2 0 0 0 1.7 3h15.8a2 2 0 0 0 1.7-3L13.7 4.2a2 2 0 0 0-3.4 0z"],
  info: ["M12 16v-4", "M12 8h.01", "M21 12a9 9 0 1 1-18 0 9 9 0 0 1 18 0z"],
  loading: ["M21 12a9 9 0 1 1-9-9"],
};

function normalizeMessage(input: MessageInput): { content: string; key: string; duration: number } {
  if (typeof input === "string") {
    return { content: compactUserMessage(input), key: `msg:${Date.now()}:${Math.random()}`, duration: MESSAGE_TTL };
  }
  const content = compactUserMessage(input.content);
  const key = String(input.key || `msg:${Date.now()}:${Math.random()}`);
  const duration = typeof input.duration === "number" ? input.duration * 1000 : MESSAGE_TTL;
  return { content, key, duration };
}

function ensureHost() {
  let host = document.querySelector<HTMLElement>("[data-pip-message-host]");
  if (host) return host;
  host = document.createElement("div");
  host.setAttribute("data-pip-message-host", "true");
  host.className = "pip-message-host";
  document.body.appendChild(host);
  return host;
}

function createMessageIcon(kind: MessageKind) {
  const icon = document.createElement("span");
  icon.className = kind === "loading" ? "pip-message-icon is-loading" : "pip-message-icon";
  icon.setAttribute("aria-hidden", "true");

  const svg = document.createElementNS(SVG_NS, "svg");
  svg.setAttribute("viewBox", "0 0 24 24");
  for (const iconPath of MESSAGE_ICON_PATHS[kind]) {
    const path = document.createElementNS(SVG_NS, "path");
    path.setAttribute("d", iconPath);
    svg.appendChild(path);
  }
  icon.appendChild(svg);
  return icon;
}

function removeMessage(key: string) {
  const node = activeNodes.get(key);
  if (!node) return;
  node.setAttribute("data-state", "closed");
  window.setTimeout(() => {
    if (activeNodes.get(key) !== node) return;
    node.remove();
    activeNodes.delete(key);
    activeTimers.delete(key);
  }, 140);
}

function show(kind: MessageKind, input: MessageInput) {
  if (typeof document === "undefined") return;
  const { content, key, duration } = normalizeMessage(input);
  if (!content) return;
  const host = ensureHost();
  const node = activeNodes.get(key) || document.createElement("div");
  const contentNode = document.createElement("span");
  contentNode.className = "pip-message-content";
  contentNode.textContent = content;
  node.className = "pip-message";
  node.setAttribute("data-message-kind", kind);
  node.setAttribute("data-state", "open");
  node.setAttribute("role", kind === "error" || kind === "warning" ? "alert" : "status");
  node.setAttribute("aria-live", kind === "error" || kind === "warning" ? "assertive" : "polite");
  node.replaceChildren(createMessageIcon(kind), contentNode);
  if (!activeNodes.has(key)) {
    activeNodes.set(key, node);
    host.appendChild(node);
  }
  const oldTimer = activeTimers.get(key);
  if (oldTimer) {
    window.clearTimeout(oldTimer);
    activeTimers.delete(key);
  }
  if (duration > 0) {
    activeTimers.set(key, window.setTimeout(() => removeMessage(key), duration));
  }
}

export const appMessage = {
  success: (input: MessageInput) => show("success", input),
  error: (input: MessageInput) => show("error", input),
  warning: (input: MessageInput) => show("warning", input),
  info: (input: MessageInput) => show("info", input),
  loading: (input: MessageInput) => show("loading", input),
  open: (input: MessageInput & { type?: MessageKind }) => show(input.type || "info", input),
};
