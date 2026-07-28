const templateContainerPattern =
  /(^|\n)\s*:::\s*(lead|summary|quote|compare|cards|cta)\b([^\n]*)\n([\s\S]*?)\n\s*:::\s*(?=\n|$)/gi;

function escapeHtml(text: unknown): string {
  return String(text || "")
    .replace(/&/g, "&amp;")
    .replace(/</g, "&lt;")
    .replace(/>/g, "&gt;")
    .replace(/"/g, "&quot;")
    .replace(/'/g, "&#39;");
}

function inlineMarkdownToHtml(text: unknown): string {
  return escapeHtml(String(text || ""))
    .replace(/\*\*([^*]+)\*\*/g, "<strong>$1</strong>")
    .replace(/\*([^*]+)\*/g, "<em>$1</em>")
    .replace(/`([^`]+)`/g, "<code>$1</code>");
}

function containerParagraphHtml(content: unknown): string {
  return String(content || "")
    .trim()
    .split(/\n\s*\n/)
    .map((chunk) => chunk.trim())
    .filter(Boolean)
    .map((chunk) => `<p>${inlineMarkdownToHtml(chunk)}</p>`)
    .join("");
}

function containerListLines(content: unknown): string[] {
  return String(content || "")
    .split(/\r?\n/)
    .map((line) => line.trim().replace(/^(?:[-*+]\s+|\d+[.)]\s+)/, ""))
    .filter(Boolean);
}

function splitMarkdownTableRow(line: unknown): string[] {
  const trimmed = String(line || "").trim();
  const withoutEdges = trimmed.replace(/^\|/, "").replace(/\|$/, "");
  return withoutEdges.split("|").map((cell) => cell.trim());
}

function isMarkdownTableSeparator(line: unknown): boolean {
  const cells = splitMarkdownTableRow(line);
  return cells.length >= 2 && cells.every((cell) => /^:?-{3,}:?$/.test(cell.replace(/\s+/g, "")));
}

function markdownTableBlockToHtml(block: unknown): string {
  const lines = String(block || "")
    .split(/\r?\n/)
    .map((line) => line.trim())
    .filter(Boolean);
  const separatorIndex = lines.findIndex((line) => isMarkdownTableSeparator(line));
  if (separatorIndex <= 0) return "";
  const headers = splitMarkdownTableRow(lines[separatorIndex - 1]).filter(Boolean);
  if (headers.length < 2) return "";
  const bodyRows = lines
    .slice(separatorIndex + 1)
    .filter((line) => line.includes("|") && !isMarkdownTableSeparator(line))
    .map((line) => splitMarkdownTableRow(line));
  const headerHtml = headers.map((cell) => `<th>${inlineMarkdownToHtml(cell)}</th>`).join("");
  const rowsHtml = bodyRows
    .map((row) => {
      const normalized = Array.from({ length: headers.length }, (_item, index) => row[index] || "");
      return `<tr>${normalized.map((cell) => `<td>${inlineMarkdownToHtml(cell)}</td>`).join("")}</tr>`;
    })
    .join("");
  return `<table><thead><tr>${headerHtml}</tr></thead>${rowsHtml ? `<tbody>${rowsHtml}</tbody>` : ""}</table>`;
}

function renderTemplateContainerHtml(kind: unknown, suffix: unknown, content: unknown): string {
  const block = String(kind || "").toLowerCase();
  const body = String(content || "").trim();
  if (!body) return "";
  if (block === "lead") {
    return `<section data-template-block="lead">${containerParagraphHtml(body)}</section>`;
  }
  if (block === "summary") {
    const items = containerListLines(body)
      .map((line) => `<li>${inlineMarkdownToHtml(line)}</li>`)
      .join("");
    return items ? `<section data-template-block="summary"><ul>${items}</ul></section>` : "";
  }
  if (block === "quote") {
    return `<blockquote data-template-block="quote">${containerParagraphHtml(body)}</blockquote>`;
  }
  if (block === "cards") {
    const cards = containerListLines(body)
      .map((line) => {
        const [rawTitle, ...rest] = line.split("::");
        const cardTitle = String(rawTitle || "").trim();
        const cardBody = String(rest.length ? rest.join("::") : rawTitle || "").trim();
        return `<article>${cardTitle ? `<h3>${inlineMarkdownToHtml(cardTitle)}</h3>` : ""}${cardBody ? `<p>${inlineMarkdownToHtml(cardBody)}</p>` : ""}</article>`;
      })
      .join("");
    return cards ? `<section data-template-block="cards">${cards}</section>` : "";
  }
  if (block === "compare") {
    const lines = containerListLines(body);
    let header = String(suffix || "").trim();
    if (!header && lines[0]?.includes("|")) {
      header = lines.shift() || "";
    }
    const [leftLabel = "左侧", rightLabel = "右侧"] = header.includes("|")
      ? header.split("|").map((item) => item.trim() || " ")
      : ["左侧", "右侧"];
    const rows = lines
      .filter((line) => line.includes("|"))
      .map((line) => {
        const [left = "", ...rightParts] = line.split("|");
        return `<tr><td>${inlineMarkdownToHtml(left.trim())}</td><td>${inlineMarkdownToHtml(rightParts.join("|").trim())}</td></tr>`;
      })
      .join("");
    return rows
      ? `<table data-template-block="compare"><thead><tr><th>${inlineMarkdownToHtml(leftLabel)}</th><th>${inlineMarkdownToHtml(rightLabel)}</th></tr></thead><tbody>${rows}</tbody></table>`
      : `<section data-template-block="compare">${containerParagraphHtml(body)}</section>`;
  }
  if (block === "cta") {
    return `<section data-template-block="cta">${containerParagraphHtml(body)}</section>`;
  }
  return containerParagraphHtml(body);
}

export function markdownishHtmlBlocks(source: unknown): string {
  const chunks = String(source || "").split(/\n{2,}/);
  return chunks
    .map((chunk) => {
      const trimmed = chunk.trim();
      if (!trimmed) return "";
      if (/^<[\s\S]*>$/.test(trimmed) && /<\/?[a-z][\s\S]*>/i.test(trimmed)) return trimmed;
      const heading = trimmed.match(/^(#{1,6})\s+(.+)$/);
      const headingMark = heading?.[1] || "";
      const headingText = heading?.[2] || "";
      if (headingMark && headingText) {
        const level = Math.min(6, headingMark.length);
        return `<h${level}>${inlineMarkdownToHtml(headingText)}</h${level}>`;
      }
      const tableHtml = markdownTableBlockToHtml(trimmed);
      if (tableHtml) return tableHtml;
      if (/^(?:[-*+]\s+|\d+[.)]\s+)/m.test(trimmed)) {
        const items = containerListLines(trimmed)
          .map((line) => `<li>${inlineMarkdownToHtml(line)}</li>`)
          .join("");
        return `<ul>${items}</ul>`;
      }
      return trimmed
        .split(/\n+/)
        .map((line) => line.trim())
        .filter(Boolean)
        .map((line) => `<p>${inlineMarkdownToHtml(line)}</p>`)
        .join("");
    })
    .filter(Boolean)
    .join("\n");
}

export function convertTemplateContainerSyntaxToHtml(html: unknown): string {
  const raw = String(html || "").trim();
  if (!/^\s*:::\s*(?:lead|summary|quote|compare|cards|cta)\b/im.test(raw)) return raw;
  const converted = raw
    .replace(
      templateContainerPattern,
      (_match: string, prefix: string, kind: string, suffix: string, body: string) =>
        `${prefix || "\n"}${renderTemplateContainerHtml(kind, suffix, body)}\n`
    )
    .replace(/^\s*:::\s*(?:[a-zA-Z][\w-]*)?[^\n]*$/gm, "")
    .trim();
  return markdownishHtmlBlocks(converted);
}

export function looksLikeHtmlMarkup(content: unknown): boolean {
  return /<\/?[a-z][\s\S]*>/i.test(String(content || ""));
}

export function looksLikeMarkdownBlockContent(content: unknown): boolean {
  const raw = String(content || "");
  return /(^|\n)\s{0,3}#{1,6}\s+\S/m.test(raw) || /(^|\n)\s*\|.+\|\s*(\n|$)/m.test(raw);
}
