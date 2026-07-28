type PreviewTextNode = {
  innerText?: unknown | undefined;
  textContent?: unknown | undefined;
  ownerDocument?: {
    body?: {
      innerText?: unknown | undefined;
    };
  };
};

type PreviewAiContext = {
  before: string;
  after: string;
};

export function previewNodeText(node?: PreviewTextNode | null): string {
  return String(node?.innerText || node?.textContent || "")
    .replace(/\s+\n/g, "\n")
    .trim();
}

export function previewAiContext(node?: PreviewTextNode | null, selectedText = ""): PreviewAiContext {
  const bodyText = String(node?.ownerDocument?.body?.innerText || "");
  const nodeText = previewNodeText(node);
  const marker = selectedText || nodeText;
  const index = marker ? bodyText.indexOf(marker) : -1;
  if (index >= 0) {
    return {
      before: bodyText.slice(Math.max(0, index - 1000), index),
      after: bodyText.slice(index + marker.length, index + marker.length + 800),
    };
  }
  const nodeIndex = nodeText ? bodyText.indexOf(nodeText) : -1;
  return {
    before: nodeIndex >= 0 ? bodyText.slice(Math.max(0, nodeIndex - 1000), nodeIndex) : bodyText.slice(0, 1000),
    after:
      nodeIndex >= 0
        ? bodyText.slice(nodeIndex + nodeText.length, nodeIndex + nodeText.length + 800)
        : bodyText.slice(-800),
  };
}
