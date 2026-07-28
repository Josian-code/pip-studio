import { cleanImageCaptionText, imageCaptionFromPrompt } from "./previewImages";

type HeadingBodySplit = {
  body: string;
  heading: string;
};

function splitHeadingInlineBodyText(text: unknown = ""): HeadingBodySplit | null {
  const value = String(text || "")
    .replace(/\s+/g, " ")
    .trim();
  if (value.length < 24) return null;
  const firstSpace = value.match(/\s+/);
  if (firstSpace?.index !== undefined) {
    const heading = value.slice(0, firstSpace.index).trim();
    const body = value.slice(firstSpace.index + firstSpace[0].length).trim();
    const headingHasLatinOrDigit = /[A-Za-z0-9]/.test(heading);
    const bodyLooksLikeSentence =
      /(?:是|这|已经|现在|今年|去年|从|在|把|给|对|要|能|需要|可能|大概率|如果|但|不过|OpenAI|DeepSeek|OpenClaw|\d)/i.test(
        body
      );
    if (
      heading.length >= 4 &&
      heading.length <= 18 &&
      body.length >= 10 &&
      !headingHasLatinOrDigit &&
      bodyLooksLikeSentence
    ) {
      return { heading: heading.replace(/[：:]$/, ""), body };
    }
  }
  for (const punctuation of ["。", "！", "？"]) {
    const index = value.indexOf(punctuation);
    if (index >= 8 && index <= 28 && value.slice(index + 1).trim().length >= 10) {
      return { heading: value.slice(0, index).trim(), body: value.slice(index + 1).trim() };
    }
  }
  return null;
}

export function repairHeadingBodyBoundaries(wrapper: ParentNode | null | undefined): void {
  if (!wrapper) return;
  wrapper.querySelectorAll("h2, h3").forEach((heading) => {
    if (heading.closest("[data-standard-tail='1']")) return;
    if (heading.tagName?.toLowerCase() === "h3" && heading.closest("[data-template-block='cards']")) return;
    const split = splitHeadingInlineBodyText(heading.textContent || "");
    if (!split) return;
    heading.textContent = split.heading;
    const paragraph = document.createElement("p");
    paragraph.textContent = split.body;
    heading.insertAdjacentElement("afterend", paragraph);
  });
  wrapper.querySelectorAll("h2, h3").forEach((heading) => {
    let sibling = heading.nextSibling;
    while (sibling && sibling.nodeType === Node.TEXT_NODE && !String(sibling.textContent || "").trim()) {
      sibling = sibling.nextSibling;
    }
    if (sibling?.nodeType !== Node.TEXT_NODE || !String(sibling.textContent || "").trim()) return;
    const paragraph = document.createElement("p");
    paragraph.textContent = String(sibling.textContent || "").trim();
    sibling.replaceWith(paragraph);
  });
}

export function wrapTopLevelTextNodesAsParagraphs(wrapper: Element | null | undefined): void {
  if (!wrapper) return;
  Array.from(wrapper.childNodes || []).forEach((node) => {
    if (node.nodeType !== Node.TEXT_NODE) return;
    const raw = String(node.textContent || "");
    if (!raw.trim()) {
      node.remove();
      return;
    }
    const blocks = raw
      .split(/\n\s*\n/)
      .map((block) => block.replace(/\s*\n\s*/g, " ").trim())
      .filter(Boolean);
    blocks.forEach((block) => {
      const heading = block.match(/^(#{2,6})\s+(.+)$/);
      const headingMark = heading?.[1] || "";
      const headingText = heading?.[2] || "";
      if (headingMark && headingText) {
        const level = Math.min(6, headingMark.length);
        const replacement = document.createElement(`h${level}`);
        replacement.textContent = headingText.trim();
        wrapper.insertBefore(replacement, node);
        return;
      }
      const paragraph = document.createElement("p");
      paragraph.textContent = block;
      wrapper.insertBefore(paragraph, node);
    });
    node.remove();
  });
}

export function buildEditableHtmlSource(bodyHtml: unknown = ""): string {
  return String(bodyHtml || "").trim();
}

export function normalizeGeneratedInlineImageCaptions(root: ParentNode | null | undefined): void {
  if (!root?.querySelectorAll) return;
  root.querySelectorAll("[data-generated-inline-image='1']").forEach((block) => {
    const currentCaption = String(block.getAttribute("data-image-caption") || "").trim();
    const promptCaption = imageCaptionFromPrompt(block.getAttribute("data-image-prompt") || "");
    const nextCaption = cleanImageCaptionText(currentCaption) || promptCaption;
    const captionNodes = Array.from(block.querySelectorAll("figcaption,span")).filter((node) => {
      const text = String(node.textContent || "").trim();
      return text && (!cleanImageCaptionText(text) || text === currentCaption);
    });
    if (nextCaption) {
      block.setAttribute("data-image-caption", nextCaption);
      const caption = captionNodes[0];
      if (caption) {
        caption.textContent = nextCaption;
      }
      return;
    }
    block.removeAttribute("data-image-caption");
    captionNodes.forEach((node) => node.remove());
  });
}
