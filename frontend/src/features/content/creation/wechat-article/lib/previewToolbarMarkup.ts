import { normalizeRichEditorFontSize } from "@/features/content/rich-editor";

type PreviewToolbarCommandHandler = (command: string, value?: string) => void;

interface PreviewToolbarMountOptions {
  onCommand?: PreviewToolbarCommandHandler | undefined;
}

export const previewIframeToolbarHtml = `
  <button type="button" data-preview-command="undo" title="撤销">↶</button>
  <button type="button" data-preview-command="redo" title="重做">↷</button>
  <span class="toolbar-separator" aria-hidden="true"></span>
  <select data-preview-command="heading" aria-label="标题级别">
    <option value="paragraph">正文</option>
    <option value="h1">H1</option>
    <option value="h2">H2</option>
    <option value="h3">H3</option>
    <option value="h4">H4</option>
    <option value="h5">H5</option>
    <option value="h6">H6</option>
    <option value="h7">H7</option>
  </select>
  <select data-preview-command="font-size" aria-label="字号" title="字号">
    <option value="12px">12px</option>
    <option value="14px">14px</option>
    <option value="15px">15px</option>
    <option value="16px">16px</option>
    <option value="17px">17px</option>
    <option value="18px">18px</option>
    <option value="20px">20px</option>
    <option value="22px">22px</option>
    <option value="24px">24px</option>
    <option value="26px">26px</option>
    <option value="28px">28px</option>
    <option value="30px">30px</option>
    <option value="32px">32px</option>
    <option value="34px">34px</option>
    <option value="36px">36px</option>
  </select>
  <button type="button" data-preview-command="bold" title="加粗">B</button>
  <button type="button" data-preview-command="italic" title="斜体"><em>I</em></button>
  <button type="button" data-preview-command="underline" title="下划线"><u>U</u></button>
  <button type="button" data-preview-command="strike" title="删除线"><s>S</s></button>
  <input type="color" data-preview-command="text-color" value="#1f2d26" title="文字颜色" aria-label="文字颜色" />
  <input type="color" data-preview-command="highlight" value="#fff3bf" title="高亮底色" aria-label="高亮底色" />
  <span class="toolbar-separator" aria-hidden="true"></span>
  <button type="button" data-preview-command="align-left" title="左对齐">≡</button>
  <button type="button" data-preview-command="align-center" title="居中">≣</button>
  <button type="button" data-preview-command="align-right" title="右对齐">☰</button>
  <span class="toolbar-separator" aria-hidden="true"></span>
  <button type="button" data-preview-command="quote" title="引用">“”</button>
  <select data-preview-command="list-style" aria-label="序列列表" title="序列列表">
    <option value="circle">大圆圈</option>
    <option value="disc">小黑点</option>
    <option value="square">小方块</option>
    <option value="decimal">1,2,3...</option>
    <option value="lower-alpha">a,b,c...</option>
    <option value="lower-roman">i,ii,iii...</option>
    <option value="upper-alpha">A,B,C...</option>
    <option value="upper-roman">I,II,III...</option>
  </select>
  <button type="button" data-preview-command="link" title="插入链接">🔗</button>
  <button type="button" data-preview-command="unlink" title="取消链接">⨯</button>
  <button type="button" data-preview-command="divider" title="插入分割线">—</button>
  <button type="button" data-preview-command="clear" title="清除格式">Tx</button>
  <span class="toolbar-separator" aria-hidden="true"></span>
  <button type="button" data-preview-command="ai-polish" title="AI 润色" aria-label="AI 润色">✦</button>
  <button type="button" data-preview-command="ai-expand" title="段落扩写" aria-label="段落扩写">↗</button>
  <button type="button" data-preview-command="ai-shorten" title="缩写" aria-label="缩写">↘</button>
  <span class="toolbar-separator" aria-hidden="true"></span>
  <button type="button" data-preview-command="copy-article" title="复制全文" aria-label="复制全文">⧉</button>
  <button type="button" data-preview-command="download-article" title="下载 HTML" aria-label="下载 HTML">⇩</button>
  <span class="toolbar-hint">点具体段落后直接改，标题/引用/列表都会按当前块生效</span>
`;

function closestPreviewCommandNode(target: EventTarget | null): Element | null {
  return isDomElement(target) ? target.closest("[data-preview-command]") : null;
}

export function mountPreviewIframeToolbar(doc: Document | null | undefined, options: PreviewToolbarMountOptions = {}) {
  if (!doc?.body) return null;
  const toolbar = doc.createElement("div");
  toolbar.id = "pip-preview-toolbar";
  toolbar.innerHTML = previewIframeToolbarHtml;
  const onMouseDown = (event: MouseEvent) => {
    const commandNode = closestPreviewCommandNode(event.target);
    if (commandNode) {
      event.preventDefault();
    }
  };
  const onClick = (event: MouseEvent) => {
    const button = isDomElement(event.target) ? event.target.closest("button[data-preview-command]") : null;
    if (!button) return;
    event.preventDefault();
    const command = String(button.getAttribute("data-preview-command") || "").trim();
    if (command) {
      options.onCommand?.(command);
    }
  };
  const onChange = (event: Event) => {
    const commandNode = closestPreviewCommandNode(event.target);
    if (!commandNode) return;
    const command = String(commandNode.getAttribute("data-preview-command") || "").trim();
    if (!command) return;
    const value = "value" in commandNode ? String(commandNode.value || "") : "";
    options.onCommand?.(command, value || "");
  };
  toolbar.addEventListener("mousedown", onMouseDown, true);
  toolbar.addEventListener("click", onClick, true);
  toolbar.addEventListener("change", onChange, true);
  doc.body.prepend(toolbar);
  return () => {
    toolbar.removeEventListener("mousedown", onMouseDown, true);
    toolbar.removeEventListener("click", onClick, true);
    toolbar.removeEventListener("change", onChange, true);
    toolbar.remove();
  };
}

function isDomElement(node: unknown): node is Element {
  return Boolean(node && (node as Node).nodeType === 1);
}

export function previewToolbarBlockTypeForNode(node: unknown, headingTags: string[] = []) {
  const tagName = String((node as { tagName?: unknown } | null)?.tagName || "").toLowerCase();
  if ((headingTags || []).includes(tagName)) {
    return tagName;
  }
  return "paragraph";
}

export function normalizePreviewFontSize(value: unknown) {
  return normalizeRichEditorFontSize(value);
}

export function previewFontSizeForNode(node: unknown) {
  if (!isDomElement(node)) return "16px";
  const inlineSize = normalizePreviewFontSize((node as HTMLElement).style?.fontSize || "");
  if (inlineSize) return inlineSize;
  try {
    return normalizePreviewFontSize(node.ownerDocument?.defaultView?.getComputedStyle?.(node)?.fontSize) || "16px";
  } catch {
    return "16px";
  }
}
