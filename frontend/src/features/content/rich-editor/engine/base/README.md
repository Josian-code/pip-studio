# Reusable Rich Editor

这个目录是可复制到其它系统的编辑器工具包。

## 文件结构

- `ui/BaseRichEditor.vue`：基础 `contenteditable` 编辑器壳，支持 `v-model`、只读态、选区变化事件和 toolbar slot。
- `ui/BaseRichEditorToolbar.vue`：工具栏组合器，只负责排列工具、管理 tooltip、切换面板。
- `ui/toolbar/`：通用按钮、下拉、分隔线、面板 primitives。
- `ui/tools/`：每个工具或工具面板的独立组件，例如 `FontSizeTool.vue`、`ListStyleTool.vue`、`QuoteStylePanel.vue`。
- `tools/blockFormatTool.ts`：正文、H1-H7 标题工具配置。
- `tools/fontSizeTool.ts`：px 字号配置和字号归一化。
- `tools/listStyleTool.ts`：无序/有序序列列表配置。
- `tools/colorTools.ts`：文字颜色和背景色预设。
- `tools/quoteStyleTool.ts`：引用块样式预设。
- `tools/tableStyleTool.ts`：表格表头颜色预设。
- `index.ts`：统一导出入口。

## 接入方式

页面负责实现具体编辑命令，工具栏只发事件：

```vue
<BaseRichEditorToolbar
  :locked="!editorEnabled"
  :palette="toolbarPalette"
  :block-value="blockValue"
  :block-options="richEditorBlockFormatOptions"
  :font-size-value="fontSizeValue"
  :font-size-options="fontSizeOptions"
  @run-command="runEditorCommand"
  @heading-change="setHeading"
  @font-size-change="setFontSize"
  @toggle-palette="togglePalette"
/>
```

复用时从 `features/content/rich-editor` 导入需要的基础组件和工具，并把页面里的命令函数对接到这些事件即可。

## 代码边界

- 新工具优先放到 `ui/tools/`，不要直接写进 `BaseRichEditorToolbar.vue`。
- 跨工具通用 UI 放到 `ui/toolbar/`。
- 工具配置、归一化函数、选项表放到 `tools/`。
- 业务执行逻辑由接入页面或后续 command controller 提供，组件只发事件，不直接改文章状态。
