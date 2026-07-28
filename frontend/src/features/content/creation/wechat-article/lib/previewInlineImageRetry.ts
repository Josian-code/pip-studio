function isDomElement(node: unknown): node is Element {
  return Boolean(node && (node as { nodeType?: unknown }).nodeType === 1);
}

export function previewSlotPlainText(node: unknown) {
  if (!isDomElement(node)) return "";
  const clone = node.cloneNode(true);
  if (!isDomElement(clone)) return "";
  clone.querySelectorAll?.(".pip-inline-image-actions,button").forEach((child) => child.remove());
  return String(clone.textContent || "")
    .replace(/\s+/g, " ")
    .trim();
}

export function friendlyInlineImageErrorMessage(value = "") {
  const text = String(value || "").trim();
  if (!text) return "配图生成失败，请稍后重试。";
  if (
    /All providers failed|Last error|non-JSON|status=\d+|OpenAI returned|<empty response>|content-type=/i.test(text)
  ) {
    return "配图生成失败，请稍后重试或检查图片模型配置。";
  }
  return text;
}

export function inlineImageRetryPrompt(slot: Element | null | undefined) {
  const basePrompt = String(slot?.getAttribute?.("data-image-prompt") || "").trim();
  const sourceIndex = Number(slot?.getAttribute?.("data-preview-source-index"));
  const doc = slot?.ownerDocument;
  const nearby: string[] = [];
  if (doc && Number.isFinite(sourceIndex)) {
    [-2, -1, 1, 2].forEach((offset) => {
      const node = doc.querySelector(`[data-preview-source-index="${sourceIndex + offset}"]`);
      const text = previewSlotPlainText(node);
      if (text) nearby.push(text);
    });
  }
  const fallback = previewSlotPlainText(slot)
    .replace(/^All providers failed\.\s*/i, "")
    .trim();
  const parts = [
    basePrompt || fallback,
    nearby.length ? `插入位置附近正文：${nearby.join(" / ")}` : "",
    "重新生成时必须贴合这几段正文，不要做泛泛科技背景图、概念海报或无关人物场景。",
  ].filter(Boolean);
  return parts.join("\n");
}

export function ensureInlineImageRetryButtons(doc: Document | null | undefined) {
  if (!doc?.body) return;
  doc.querySelectorAll("[data-ai-inline-image-slot][data-image-status='failed']").forEach((slot) => {
    if (!isDomElement(slot)) return;
    const title = slot.querySelector("strong");
    if (title) {
      title.textContent = "配图生成失败";
    }
    const hint = Array.from(slot.querySelectorAll("span")).find(
      (node) => !node.classList?.contains("pip-inline-image-actions")
    );
    if (hint) {
      hint.textContent = "配图暂时没有生成成功，可以点击下方按钮重新生成。";
    }
    if (slot.querySelector("[data-inline-image-retry]")) return;
    const actions = doc.createElement("span");
    actions.className = "pip-inline-image-actions";
    actions.setAttribute("contenteditable", "false");
    const button = doc.createElement("button");
    button.type = "button";
    button.className = "pip-inline-image-retry";
    button.setAttribute("data-inline-image-retry", "1");
    button.textContent = "重新生成配图";
    actions.appendChild(button);
    slot.appendChild(actions);
  });
}
