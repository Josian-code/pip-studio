# Rich Editor Feature

`features/content/rich-editor` 是内容域内的可复用富文本编辑器包。生产主编辑器内核统一使用 Tiptap，基础工具栏、DOM/HTML 工具、插件和业务服务适配都收敛在 `engine/` 边界内。

## 目录

```text
features/content/rich-editor/
  index.ts
  ui/
    RichPreviewEditor.vue
    PreviewEditorToolbar.vue
    NeutralRichTextEditor.vue
    NeutralRichTextToolbar.vue
  engine/
    base/
    core/
    neutral/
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
- `engine/neutral/`：中立正文版本 2/3 的受限 Tiptap Schema、原 JSON 读取校验、显式 Markdown 转换预览和纯文字本地 HTML 导出。v3 图片只存资产 ID 与说明；业务正文版本与服务端 `ContentRichTextService` 同步，不引入第二套编辑器内核。
- `engine/plugins/`：编辑器功能点，每个能力独立文件，避免把 AI、图片、表格、引用、滚动、模板素材等逻辑塞回组件。
- `engine/createArticleRichEditorServices.ts`：业务服务适配层。只有这里允许把业务模块 API 包装成编辑器需要的 `services`。
- `styles/`：编辑器包自己的基础样式，业务页面只保留布局层覆盖。

## 接入

业务模块优先从包入口导入：

```js
import { RichEditor, createArticleRichEditorServices } from "@/features/content/rich-editor";
```

编辑器组件不直接导入文章、发布、账号等业务 API。需要 AI、图片上传、图片生成等服务时，由业务模块传入 `services`，或通过 adapter 包装后传入。

### 中立正文接入

统一图文工作区使用 `NeutralRichTextEditor`，输入和更新事件均为 `RichTextDocument`，不是 HTML 字符串。存储封装由 content Owner 维护，编辑器实例仅存在于组件生命周期，不进入 Pinia。

- 旧 `RichPreviewEditor` 保持 HTML 输入/输出，其 `contentFormat` 不负责 Markdown 编解码；不能把它的 HTML 更新值写入原 Markdown 字段。
- 新 Schema 继续复用现有 Tiptap 扩展、ProseMirror 文档/选区/撤销/表格能力及 `engine/base` 的按钮、分隔线和颜色面板。工具栏用项目 Popover、Tooltip、Select、Modal，不复用旧 contenteditable 内核。
- 版本 2 只接入文字结构、链接、字体样式与不合并单元格的基础表格。版本 3 显式注册无 URL 的图片 Node/NodeView，复用 Tiptap 扩展 API；已安装 Image 扩展会存储 src、解析外来 img 和图片输入规则，不符合不可变 ID 契约，所以不直接启用。模板 HTML、平台样式与未接入费用确认的 AI 工具仍不注册；旧文章编辑器不受影响。
- v3 宿主提供 `resolveImage/validateImages`，负责通过 material 公开 API 获取原图片证据、临时展示租约和有界清单；编辑器不直接访问 material API。NodeView 复用 VueUse IntersectionObserver，在接近可见区域时才获取字节，离开/更新/卸载时释放租约；同一正文的重复图共享读取，宿主卸载清理资源。不支持 IntersectionObserver 的浏览器回退为有界全量读取。
- 图片选择保存原文档/选区，在同一编辑器且正文未改变时插入；交易仍受节点、正文体量和图片清单约束。宿主保留本工作行曾用的图片证据供撤销恢复；换正文/空间时整组件重建，不能借用另一空间的证据。
- v3 正文最多 20 个清单项（封面算一项），正文图片最多出现 40 次；多次出现同一资产只登记一个 inline 引用，同一资产也可作为封面。删除正文插图不删除素材或冻结行。封面独立于正文撤销栈，通过选择/更换/移除修改当前工作稿。
- Markdown 转换必须由宿主发起预览，再由用户确认调用 `/content/revision/convert`。原稿先保存；转换写入后原工作行变为只读历史，不能靠前端缓存或一次下载替代后端保留。
- 原始 HTML、图片、任务清单、不支持的链接/属性或超限内容拒绝转换，不静默删除。可表达的语义交给 Marked/Tiptap，空白和排版变化由用户检查预览，不承诺字节等价转换。
- 剪贴板本批按纯文本插入，带格式的粘贴在成功插入后明确提示格式未带入；文件粘贴和外部拖入拒绝。图片使用显式上传/选择入口；完整富文本/媒体剪贴板保真仍未实现。
- 未识别 JSON 不写回空正文；保留宿主原值并显示错误。跨正文行/外来正文替换时重建实例与撤销栈，保存回显不重建，避免撤销把另一份正文带入当前工作行。
- 本地 HTML 导出只对空媒体稿开放，从校验后的 Schema 生成并清洗，不是平台发送载荷。带图片/封面时仅保留完整原文 JSON 下载，不能静默丢图生成 HTML。JSON 含精确图片证据，但不内嵌图片字节，不是可离线恢复的媒体归档包。

## 边界

- 新的编辑器功能点优先放进 `engine/plugins/<feature>/useXxx.ts` 或纯工具文件。
- 引用块相关的 HTML 样式和 node attrs 构造放在 `engine/plugins/quote/`，组件只保留编辑器实例、选区和焦点恢复逻辑。
- 表格单元格底色、表头文字色和 table node attrs 构造放在 `engine/plugins/table/`，组件只保留选区解析和 editor transaction。
- 多个编辑器共用的 DOM/HTML 工具放在同一个插件里，例如模板素材处理在 `engine/plugins/material-template/templateAssets.ts`。
- 预览编辑器的 active/hover 选中态、右键菜单、临时 DOM 状态清理等通用交互能力放在 `engine/plugins/interaction/`。
- 与具体公众号文章流程相关的生成、发布确认、渠道状态、页面编排，仍放在 `features/content/creation/wechat-article` 或 `features/content/editor`。
