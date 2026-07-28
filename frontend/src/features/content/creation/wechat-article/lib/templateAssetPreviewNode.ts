import { isDomElement } from "./dom";

export function closestTemplateAssetPreviewNode(node: unknown): Element | null {
  if (!isDomElement(node)) return null;
  const element = node as Element;
  return (
    element.closest?.(
      "[data-ww-source='template-asset'][data-preview-source-index], [data-template-asset-id][data-preview-source-index]"
    ) ||
    element.closest?.(
      "[data-ww-source='template-asset'][data-preview-block-index], [data-template-asset-id][data-preview-block-index]"
    ) ||
    element.closest?.(
      "[data-ww-source='template-asset'][data-preview-target='title'], [data-template-asset-id][data-preview-target='title']"
    ) ||
    element.closest?.(
      "[data-ww-source='template-asset'][data-template-component-root='1'], [data-template-asset-id][data-template-component-root='1']"
    ) ||
    null
  );
}
