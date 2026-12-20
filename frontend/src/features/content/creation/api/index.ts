// 供其它功能调用选区编辑，避免加载创作工作区和助手组件。
export { prepareContentEdit, adoptContentEdit, recoverContentEdit } from "./content-edit.api";
export type { ContentEdit } from "./content-edit.api";
export type { ContentRevisionWorkspace } from "./content-revision.api";
