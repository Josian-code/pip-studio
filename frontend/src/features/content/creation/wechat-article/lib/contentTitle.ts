type ContentFormat = "html" | string;

interface SeparatedTitleContent {
  title: string;
  body: string;
}

export function extractMarkdownTitle(markdown: unknown, fallback = "") {
  const lines = String(markdown || "").split(/\r?\n/);
  for (const rawLine of lines) {
    const line = rawLine.trim();
    if (!line) continue;
    if (line.startsWith("# ") && !line.startsWith("## ")) {
      return line.replace(/^#\s+/, "").trim() || fallback || "未命名标题";
    }
    break;
  }
  return fallback || "";
}

export function extractHtmlTitle(html: unknown, fallback = "") {
  const wrapper = document.createElement("div");
  wrapper.innerHTML = String(html || "");
  const heading = wrapper.querySelector("h1");
  return heading?.textContent?.trim() || fallback || "";
}

export function extractContentTitle(content: unknown, format: ContentFormat, fallback = "") {
  return format === "html" ? extractHtmlTitle(content, fallback) : extractMarkdownTitle(content, fallback);
}

export function titleCompareKey(text: unknown = "") {
  return String(text || "")
    .replace(/<[^>]+>/g, "")
    .replace(/^[#>\s*`_~「」《》“”"'【】（）()[\]:：|/\\\-—]+/, "")
    .replace(/[#>\s*`_~「」《》“”"'【】（）()[\]:：|/\\\-—]+$/, "")
    .replace(/^(?:标题|文章标题|推荐标题|当前标题)\s*[:：]\s*/i, "")
    .replace(/[\s#>*`_~「」《》“”"'【】（）()[\]:：|/\\\-—,，。.!！?？]+/g, "")
    .toLowerCase();
}

export function looksLikeDuplicateTitleText(text: unknown = "", title: unknown = "") {
  const textKey = titleCompareKey(text);
  const titleKey = titleCompareKey(title);
  if (!textKey || !titleKey) return false;
  if (textKey === titleKey) return true;
  const [shorter, longer] = [textKey, titleKey].sort((a, b) => a.length - b.length);
  if (!shorter || !longer) return false;
  return shorter.length >= 8 && longer.startsWith(shorter) && shorter.length / Math.max(1, longer.length) >= 0.78;
}

function stripDuplicateTitlePrefixText(text: unknown = "", title: unknown = "") {
  const raw = String(text || "").trim();
  const titleValue = String(title || "").trim();
  if (!raw || !titleValue) return null;
  const candidates = [
    ...new Set([
      titleValue,
      titleValue.replace(
        /^[ #>*`_~「」《》“”"'【】（）()[\]:：|/\\\-—]+|[ #>*`_~「」《》“”"'【】（）()[\]:：|/\\\-—]+$/g,
        ""
      ),
    ]),
  ]
    .filter(Boolean)
    .sort((a, b) => b.length - a.length);
  for (const candidate of candidates) {
    if (raw === candidate || looksLikeDuplicateTitleText(raw, candidate)) return "";
    if (raw.startsWith(candidate)) {
      const rest = raw.slice(candidate.length).replace(/^[\s:：,，。.!！?？\-—|｜]+/, "");
      if (titleCompareKey(rest).length >= 6) return rest;
    }
  }
  return null;
}

export function stripLeadingDuplicateHtmlTitle(wrapper: Element | null | undefined, fallbackTitle = "") {
  const title = String(fallbackTitle || "").trim();
  if (!title || !wrapper) return;
  const children = Array.from(wrapper.children || []);
  const firstMeaningful = children.find((node) => {
    const text = node.textContent?.trim() || "";
    return Boolean(text || node.querySelector?.("img, table, pre, section"));
  });
  if (!firstMeaningful) return;
  const tagName = firstMeaningful.tagName?.toLowerCase?.() || "";
  if (!["h2", "h3", "p", "section", "div"].includes(tagName)) return;
  const text = firstMeaningful.textContent?.trim() || "";
  if (looksLikeDuplicateTitleText(text, title)) {
    firstMeaningful.remove();
    return;
  }
  const remaining = stripDuplicateTitlePrefixText(text, title);
  if (remaining === null) return;
  if (!remaining) {
    firstMeaningful.remove();
    return;
  }
  const replacement = document.createElement(tagName === "h2" || tagName === "h3" ? "p" : tagName);
  replacement.textContent = remaining;
  firstMeaningful.replaceWith(replacement);
}

export function separateLeadingTitle(markdown: unknown, fallback = ""): SeparatedTitleContent {
  const lines = String(markdown || "").split(/\r?\n/);
  const firstContentIndex = lines.findIndex((line) => line.trim());
  if (firstContentIndex < 0) {
    return {
      title: fallback || "",
      body: "",
    };
  }

  const firstLine = lines[firstContentIndex]?.trim() || "";
  if (firstLine.startsWith("# ") && !firstLine.startsWith("## ")) {
    const title = firstLine.replace(/^#\s+/, "").trim() || fallback || "";
    const bodyLines = [...lines.slice(0, firstContentIndex), ...lines.slice(firstContentIndex + 1)];
    while (bodyLines.length && !String(bodyLines[0] || "").trim()) {
      bodyLines.shift();
    }
    return {
      title,
      body: bodyLines.join("\n").trim(),
    };
  }

  return {
    title: fallback || "",
    body: String(markdown || "").trim(),
  };
}

export function separateLeadingHtmlTitle(html: unknown, fallback = ""): SeparatedTitleContent {
  const wrapper = document.createElement("div");
  wrapper.innerHTML = String(html || "");
  const children = Array.from(wrapper.children);
  const firstMeaningful = children.find((node) => {
    if (node.tagName === "H1") return true;
    const text = node.textContent?.trim() || "";
    return Boolean(text || node.querySelector?.("img, table, pre, section"));
  });
  if (firstMeaningful?.tagName === "H1") {
    const title = firstMeaningful.textContent?.trim() || fallback || "";
    firstMeaningful.remove();
    return {
      title,
      body: wrapper.innerHTML.trim(),
    };
  }
  return {
    title: fallback || "",
    body: String(html || "").trim(),
  };
}

export function separateLeadingTitleFromContent(content: unknown, format: ContentFormat, fallback = "") {
  return format === "html" ? separateLeadingHtmlTitle(content, fallback) : separateLeadingTitle(content, fallback);
}
