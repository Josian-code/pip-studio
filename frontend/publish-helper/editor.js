// 在目标文档的隔离环境执行。只操作空编辑框或明确的图片选择器。
export function fillEditor(origin, key, kind, editor, action, draft) {
  if (location.origin !== origin || location.protocol !== "https:" || window.top !== window) return "页面已变化，请重新打开助手。";
  const visible = node => node.getClientRects().length && getComputedStyle(node).visibility !== "hidden";
  const allowed = node => node && visible(node) && !node.closest('[aria-hidden="true"], [inert], [aria-disabled="true"]')
    && !node.disabled && !node.readOnly && !node.closest('form:has(input[type="password"])')
    && !/评论|回复|搜索|私信|comment|reply|search|password|email|message/i.test(
      ["name", "placeholder", "aria-label", "data-placeholder", "autocomplete"].map(k => node.getAttribute(k)).join(" "))
    && (node.matches('textarea,input:not([type]),input[type="text"]') || node.isContentEditable);
  const choose = selectors => {
    for (const selector of selectors) {
      const matches = [...document.querySelectorAll(selector)].filter(allowed);
      if (matches.length === 1) return matches[0];
      if (matches.length > 1) return null;
    }
    return null;
  };
  if (action === "images") {
    const files = draft.images;
    if (!files?.length) return "请先在工作台核对原图。";
    const inputs = [...document.querySelectorAll('input[type="file"][accept]')].filter(node =>
      !node.disabled && !node.files.length && !node.closest('form:has(input[type="password"])')
      && !/avatar|profile|头像|封面/i.test([node.name, node.id, node.getAttribute("aria-label")].join(" "))
      && (node.multiple || files.length === 1) && files.every(file =>
        node.accept.toLowerCase().split(",").some(value => ["image/*", file.type,
          ...(file.type === "image/png" ? [".png"] : [".jpeg", ".jpg"])].includes(value.trim()))));
    if (inputs.length !== 1) return "没有找到唯一的空图片入口，请打开上传图片面板，或在工作台下载后手动选择。";
    const transfer = new DataTransfer();
    for (const [index, file] of files.entries()) {
      const bytes = Uint8Array.from(atob(file.data), ch => ch.charCodeAt(0));
      const suffix = file.type === "image/png" ? "png" : "jpg";
      transfer.items.add(new File([bytes], "pip-" + String(index + 1).padStart(2, "0") + "." + suffix, { type: file.type }));
    }
    const input = inputs[0];
    input.files = transfer.files;
    input.dispatchEvent(new Event("input", { bubbles: true }));
    input.dispatchEvent(new Event("change", { bubbles: true }));
    return "已向图片入口传入 " + files.length + " 张原图。请等待上传并核对数量和顺序。";
  }
  const titleSelectors = ['.WriteIndex-titleInput textarea', 'input.title-input', '#txtTitle', '#post-title-0',
    'input[placeholder*="标题"], textarea[placeholder*="标题"], input[placeholder*="title" i], textarea[placeholder*="title" i]',
    '[contenteditable="true"][data-placeholder*="标题"], [contenteditable="true"][aria-label*="title" i]',
    'input[name="title"],textarea[name="title"]'];
  const specialized = {
    x: '[data-testid="tweetTextarea_0"][contenteditable="true"]',
    zhihu: '.DraftEditor-root [contenteditable="true"]',
    xiaohongshu: '#post-textarea[contenteditable="true"], .tiptap[contenteditable="true"]',
    douyin: '.zone-container [contenteditable="true"], .zone-container[contenteditable="true"]',
    juejin: '.bytemd .cm-content[contenteditable="true"]',
    csdn: '.editor__inner [contenteditable="true"]',
    weibo: 'textarea[placeholder*="新鲜事"]',
    linkedin: '.ql-editor[contenteditable="true"]',
    devto: '#article_body_markdown',
    cnblogs: '#Editor_Edit_EditorBody',
    instagram: '[contenteditable="true"][aria-label*="说明"], [contenteditable="true"][aria-label*="caption" i]',
  };
  const bodySelectors = [specialized[key],
    'textarea[name="content"],textarea[name="body"],textarea[name="text"],textarea[name="description"]',
    'textarea[placeholder*="正文"],textarea[placeholder*="描述"],textarea[placeholder*="内容"]',
    '[contenteditable="true"].ProseMirror,[contenteditable="true"].ql-editor,[contenteditable="true"].cm-content',
    '[contenteditable="true"][data-lexical-editor="true"],[contenteditable="true"][role="textbox"]'].filter(Boolean);
  const put = (node, value) => {
    if (!allowed(node) || !value) return false;
    const field = node.matches("input,textarea");
    if ((field ? node.value : node.textContent).replace(/\u200b/g, "").trim() ||
        node.querySelector("img,video,iframe,table") || (node.maxLength >= 0 && value.length > node.maxLength)) return false;
    if (node.matches("input") && value.includes("\n")) return false;
    node.focus();
    if (field) {
      const prototype = node.matches("input") ? HTMLInputElement.prototype : HTMLTextAreaElement.prototype;
      Object.getOwnPropertyDescriptor(prototype, "value").set.call(node, value);
      node.dispatchEvent(new InputEvent("input", { bubbles: true, inputType: "insertText", data: value }));
      node.dispatchEvent(new Event("change", { bubbles: true }));
      return node.value === value;
    }
    if (document.activeElement !== node) return false;
    // 使用原生文字编辑操作，保留撤销能力，不向页面写入 HTML。
    if (!document.execCommand("insertText", false, value)) return false;
    const normalize = text => text.replace(/\s+/g, "");
    return normalize(node.innerText) === normalize(value);
  };
  if (action !== "auto") {
    const focused = document.activeElement;
    if (action === "body" && focused?.matches("input")) return "请先点选空正文框。";
    return put(focused, draft[action]) ? "已填写当前输入框，请核对内容。" : "请先点选空白编辑框，或复制后手动粘贴。";
  }
  const needsTitle = kind === "article" || editor === "note" || key === "reddit";
  const title = needsTitle ? choose(titleSelectors) : null;
  const body = choose(bodySelectors);
  if (body && title === body) return "标题与正文无法区分，请分别点选后填入。";
  const result = [];
  if (needsTitle) result.push(put(title, draft.title) ? "标题已填写" : "标题请手动核对");
  result.push(put(body, needsTitle ? draft.body : draft.combined) ? "正文已填写" : "正文请点选空框填入或复制");
  return result.join("，") + "。";
}
