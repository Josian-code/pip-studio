# Rich Editor Feature

`features/content/rich-editor` 是内容域内的可复用富文本编辑器包。生产主编辑器内核统一使用 Tiptap，基础工具栏、DOM/HTML 工具、插件和业务服务适配都收敛在 `engine/` 边界内。

## 目录

```text
features/content/rich-editor/
  index.ts
  ui/
    RichPreviewEditor.vue
    PreviewEditorToolbar.vue
  engine/
    base/
    core/
    plugins/
      ai/
      export/
      image/
      interaction/
      material-template/
      quote/
      schema/
      scroll/
      table/
      toolbar/
    createArticleRichEditorServices.ts
  styles/
```

- `ui/`：可直接渲染的编辑器组件，只负责编辑器实例、UI 装配和宿主回调接入。
- `engine/base/`：轻量可复用编辑器基础组件和工具栏 primitives。
- `engine/core/`：底层通用工具，例如原生复制、颜色归一化、HTML attribute/style 解析和序列化。
- `engine/plugins/`：编辑器功能点，每个能力独立文件，避免把 AI、图片、表格、引用、滚动、模板素材等逻辑塞回组件。
- `engine/createArticleRichEditorServices.ts`：业务服务适配层。只有这里允许把业务模块 API 包装成编辑器需要的 `services`。
- `styles/`：编辑器包自己的基础样式，业务页面只保留布局层覆盖。

## 接入

业务模块优先从包入口导入：

```js
import { RichEditor, createArticleRichEditorServices } from "@/features/content/rich-editor";
```

编辑器组件不直接导入文章、发布、账号等业务 API。需要 AI、图片上传、图片生成等服务时，由业务模块传入 `services`，或通过 adapter 包装后传入。

## 边界

- 新的编辑器功能点优先放进 `engine/plugins/<feature>/useXxx.ts` 或纯工具文件。
- 引用块相关的 HTML 样式和 node attrs 构造放在 `engine/plugins/quote/`，组件只保留编辑器实例、选区和焦点恢复逻辑。
- 表格单元格底色、表头文字色和 table node attrs 构造放在 `engine/plugins/table/`，组件只保留选区解析和 editor transaction。
- 多个编辑器共用的 DOM/HTML 工具放在同一个插件里，例如模板素材处理在 `engine/plugins/material-template/templateAssets.ts`。
- 预览编辑器的 active/hover 选中态、右键菜单、临时 DOM 状态清理等通用交互能力放在 `engine/plugins/interaction/`。
- 与具体公众号文章流程相关的生成、发布确认、渠道状态、页面编排，仍放在 `features/content/creation/wechat-article` 或 `features/content/editor`。
