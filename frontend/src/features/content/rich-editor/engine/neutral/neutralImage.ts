import { Node } from "@tiptap/core";
import { VueNodeViewRenderer } from "@tiptap/vue-3";
import NeutralImageNodeView from "../../ui/NeutralImageNodeView.vue";

/** 宿主负责鉴权和证据解析；编辑器只持有有明确释放时机的短期展示租约。 */
export interface NeutralImageResource {
  width: number;
  height: number;
  url: Promise<string>;
  release: () => void;
}
/** 尺寸同步来自原证据，字节只在 NodeView 接近可见区后获取。 */
export type NeutralImageResolver = (assetId: string) => {
  width: number;
  height: number;
  acquire: () => NeutralImageResource;
};

/** URL 型 Image 扩展会持久化 src 并解析外来 img；此节点只用 Tiptap Node API 存资产 ID。 */
export const NeutralImage = Node.create<{ resolveImage?: NeutralImageResolver | undefined }>({
  name: "image",
  group: "block",
  atom: true,
  draggable: true,
  addOptions: () => ({}),
  addAttributes: () => ({ assetId: { default: null }, alt: { default: "" } }),
  parseHTML: () => [],
  // 剪贴板/导出不带临时 URL；带媒体的 HTML 导出由宿主显式关闭，完整 JSON 仍可下载。
  renderHTML: ({ node }) => ["span", {}, String(node.attrs["alt"] || "图片")],
  addNodeView() {
    return VueNodeViewRenderer(NeutralImageNodeView);
  },
});
