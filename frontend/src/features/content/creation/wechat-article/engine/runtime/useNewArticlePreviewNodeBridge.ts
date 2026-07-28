import {
  previewNodeBlockCount as resolvePreviewNodeBlockCount,
  previewNodeIndex as resolvePreviewNodeIndex,
  previewNodeKey as resolvePreviewNodeKey,
} from "../../lib/previewNodeIdentity";
import { closestTemplateAssetPreviewNode as resolveClosestTemplateAssetPreviewNode } from "../../lib/templateAssetPreviewNode";
import { isGeneratedTemplateCoverPreviewNode as resolveGeneratedTemplateCoverPreviewNode } from "../../lib/templateCoverSource";
import type { AttributeNode } from "../../lib/previewNodeIdentity";

function attributeNode(node: unknown): AttributeNode | null {
  return node && typeof node === "object" ? (node as AttributeNode) : null;
}

export function useNewArticlePreviewNodeBridge() {
  function closestTemplateAssetPreviewNode(node: unknown) {
    return resolveClosestTemplateAssetPreviewNode(node);
  }

  function getPreviewNodeIndex(node: unknown) {
    return resolvePreviewNodeIndex(attributeNode(node));
  }

  function getPreviewNodeBlockCount(node: unknown) {
    return resolvePreviewNodeBlockCount(attributeNode(node));
  }

  function isGeneratedTemplateCoverPreviewNode(node: unknown) {
    return resolveGeneratedTemplateCoverPreviewNode(node);
  }

  function previewNodeKey(node: unknown) {
    return resolvePreviewNodeKey(node, {
      isGeneratedCover: resolveGeneratedTemplateCoverPreviewNode,
      closestTemplateAssetNode: closestTemplateAssetPreviewNode,
    });
  }

  return {
    closestTemplateAssetPreviewNode,
    getPreviewNodeBlockCount,
    getPreviewNodeIndex,
    isGeneratedTemplateCoverPreviewNode,
    previewNodeKey,
  };
}
