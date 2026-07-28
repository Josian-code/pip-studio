const publishPreviewHeadingStyles = {
  h1: { fontSize: "34px", lineHeight: "1.24", fontWeight: "800", margin: "34px 0 20px" },
  h2: {
    fontSize: "30px",
    lineHeight: "1.28",
    fontWeight: "800",
    margin: "30px 0 18px",
    paddingLeft: "14px",
    borderWidth: "4px",
  },
  h3: {
    fontSize: "26px",
    lineHeight: "1.35",
    fontWeight: "750",
    margin: "26px 0 15px",
    paddingLeft: "12px",
    borderWidth: "4px",
  },
  h4: {
    fontSize: "22px",
    lineHeight: "1.45",
    fontWeight: "700",
    margin: "22px 0 12px",
    paddingLeft: "10px",
    borderWidth: "3px",
  },
};

const publishPreviewScrollbarStyle = `
  html,
  body {
    scrollbar-width: none !important;
    -ms-overflow-style: none !important;
  }

  html::-webkit-scrollbar,
  body::-webkit-scrollbar,
  *::-webkit-scrollbar {
    width: 0 !important;
    height: 0 !important;
    display: none !important;
  }
`;

function normalizePublishHexColor(value = "") {
  const text = String(value || "")
    .trim()
    .toLowerCase();
  const hex = text.match(/^#([\da-f]{3}|[\da-f]{6})$/i);
  if (hex) {
    const raw = hex[1] || "";
    return raw.length === 3
      ? `#${raw
          .split("")
          .map((item) => item + item)
          .join("")}`
      : `#${raw}`;
  }
  const rgb = text.match(/rgba?\(\s*(\d{1,3})\s*,\s*(\d{1,3})\s*,\s*(\d{1,3})/i);
  if (!rgb) return "";
  return `#${rgb
    .slice(1, 4)
    .map((item) =>
      Math.max(0, Math.min(255, Number(item) || 0))
        .toString(16)
        .padStart(2, "0")
    )
    .join("")}`;
}

function publishPreviewHeadingAccent(node: HTMLElement) {
  const styleText = String(node?.getAttribute?.("style") || "");
  return (
    normalizePublishHexColor(
      styleText.match(
        /(?:border-left|border-bottom|background(?:-image)?)\s*:[^;]*(#[\da-f]{3,6}|rgba?\([^)]+\))/i
      )?.[1] || ""
    ) || "#1d1d1f"
  );
}

function normalizePublishPreviewHeading(node: HTMLElement) {
  if (!node || node.closest?.("[data-ww-source='template-asset'], [data-template-asset-id]")) return;
  const tagName = String(node.tagName || "").toLowerCase();
  const style = publishPreviewHeadingStyles[tagName as keyof typeof publishPreviewHeadingStyles];
  if (!style) return;
  node.style.fontSize = style.fontSize;
  node.style.lineHeight = style.lineHeight;
  node.style.fontWeight = style.fontWeight;
  node.style.margin = style.margin;
  node.style.letterSpacing = "0";
  node.style.display = "block";
  if (tagName !== "h1") {
    node.style.paddingLeft = "paddingLeft" in style ? style.paddingLeft : "";
    node.style.borderLeft = `${"borderWidth" in style ? style.borderWidth : "0"} solid ${publishPreviewHeadingAccent(node)}`;
    node.style.paddingBottom = "0";
    node.style.borderBottom = "0";
    node.style.backgroundImage = "none";
    node.style.backgroundSize = "auto";
    node.style.backgroundPosition = "initial";
    node.style.backgroundRepeat = "initial";
  }
}

function sanitizePublishInlineImageSlots(doc: Document) {
  const providerErrorPattern =
    /All providers failed|Last error|non-JSON|status=\d+|OpenAI returned|<empty response>|content-type=/i;
  doc.querySelectorAll<HTMLElement>("[data-ai-inline-image-slot]").forEach((slot) => {
    const status = String(slot.getAttribute?.("data-image-status") || "").toLowerCase();
    const text = String(slot.textContent || "");
    if (status !== "failed" && !providerErrorPattern.test(text)) return;
    slot.setAttribute("data-image-status", "failed");
    const title = slot.querySelector("strong");
    if (title) title.textContent = "配图生成失败";
    const hint = Array.from(slot.querySelectorAll("span")).find((node) => !node.querySelector?.("button"));
    if (hint) hint.textContent = "配图暂时没有生成成功，可以返回编辑页重新生成。";
  });
}

export function normalizePublishPreviewDocument(srcdoc: string) {
  const raw = String(srcdoc || "").trim();
  if (!raw || typeof window === "undefined" || typeof window.DOMParser === "undefined") return raw;
  const parsed = new window.DOMParser().parseFromString(raw, "text/html");
  if (!parsed?.documentElement || !parsed.body) return raw;
  parsed.body.querySelectorAll<HTMLElement>("h1, h2, h3, h4").forEach((node) => normalizePublishPreviewHeading(node));
  sanitizePublishInlineImageSlots(parsed);
  const styleNode = parsed.createElement("style");
  styleNode.setAttribute("data-publish-preview-scrollbar", "hidden");
  styleNode.textContent = publishPreviewScrollbarStyle;
  parsed.head?.appendChild(styleNode);
  const doctype = raw.toLowerCase().startsWith("<!doctype") ? "<!doctype html>\n" : "";
  return `${doctype}${parsed.documentElement.outerHTML}`;
}
