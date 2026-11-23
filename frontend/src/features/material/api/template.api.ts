import { apiGet, apiPostForm, apiPostJson } from "@/shared/api/request";

interface TemplateApiRecord {
  [key: string]: unknown;
}

export interface TemplateItem extends TemplateApiRecord {
  category?: string | undefined;
  description?: string | undefined;
  engine?: string | undefined;
  id?: string | number | undefined;
  label?: string | undefined;
  name?: string | undefined;
  notes?: string | undefined;
  previewKey?: string | undefined;
  previewKind?: string | undefined;
  sourceValue?: string | undefined;
  themeKey?: string | undefined;
}

export interface TemplateCategory {
  count?: number | undefined;
  name: string;
}

export interface TemplateLibraryPayload extends TemplateApiRecord {
  account?: TemplateApiRecord | null | undefined;
  articleTemplates?: {
    available?: boolean | undefined;
    categories?: TemplateCategory[] | undefined;
    items?: TemplateItem[] | undefined;
  };
  assetRegistry?: {
    componentCount?: number | undefined;
    stylePackCount?: number | undefined;
  };
  builtInThemes?: TemplateItem[] | undefined;
  learnedStyles?: TemplateItem[] | undefined;
  session?: {
    user?: {
      role?: string | undefined;
    };
  };
  stats?: {
    articleTemplateCategoryCount?: number | undefined;
    articleTemplateCount?: number | undefined;
    builtInThemeCount?: number | undefined;
    learnedStyleCount?: number | undefined;
    templateAssetComponentCount?: number | undefined;
    templateAssetPackCount?: number | undefined;
  };
}

export interface TemplateAssetPackResponse extends TemplateApiRecord {
  ok?: boolean | undefined;
  pack?: TemplateApiRecord | null | undefined;
}

export interface TemplateImportUrlPayload {
  category?: string | undefined;
  sourceUrl: string;
  templateName?: string | undefined;
}

export interface TemplateAssetRebuildPayload {
  mode?: string | undefined;
  templateKey?: string | undefined;
}

export interface TemplateImportResult extends TemplateApiRecord {
  library?: TemplateLibraryPayload | undefined;
  manifest?: TemplateApiRecord | undefined;
  message?: string | undefined;
  pack?: TemplateApiRecord | undefined;
  packs?: TemplateApiRecord[] | undefined;
}

export interface TemplateDeleteResult extends TemplateApiRecord {
  deleted?: boolean | undefined;
  library?: TemplateLibraryPayload | undefined;
  message?: string | undefined;
  ok?: boolean | undefined;
}

/**
 * 查询素材模板库。
 * @returns 内置模板、学习风格、资产包统计和账号上下文，不改变后端业务状态。
 */
export function getTemplateLibrary(workspaceId?: string) {
  return apiGet<TemplateLibraryPayload>("/material/template/list", { query: { workspaceId } });
}

/**
 * 查询指定模板资产包。
 * @param key 模板或资产包标识。
 * @returns 模板资产包详情，不改变后端业务状态。
 */
export function getTemplateAssetPack(key: string | number, workspaceId?: string) {
  return apiGet<TemplateAssetPackResponse>("/material/template/assetPack", { query: { key, workspaceId } });
}

/**
 * 导入本地模板文件。
 * @param formData 模板文件和导入参数表单。
 * @returns 导入结果和最新模板库，会写入后端素材模板事实。
 */
export function importTemplateFile(formData: FormData) {
  return apiPostForm<TemplateImportResult>("/material/template/import", formData);
}

/**
 * 从 URL 导入模板。
 * @param payload 模板名称、分类和来源地址。
 * @returns 导入结果和最新模板库，会写入后端素材模板事实。
 */
export function importTemplateUrl(payload: TemplateImportUrlPayload) {
  return apiPostJson<TemplateImportResult>("/material/template/import", payload);
}

/**
 * 重建模板资产包。
 * @param payload 重建模式和模板标识。
 * @returns 重建结果和最新模板资产，会更新后端模板资产事实。
 */
export function rebuildTemplateAssets(payload: TemplateAssetRebuildPayload) {
  return apiPostJson<TemplateImportResult>("/material/template/rebuild", payload);
}

/**
 * 删除用户学习的模板风格。
 * @param styleId 学习风格标识。
 * @returns 删除结果和最新模板库，会删除后端学习风格事实。
 */
export function deleteLearnedTemplate(styleId: string | number) {
  return apiPostJson<TemplateDeleteResult>("/material/template/deleteLearned", {}, { query: { styleId } });
}
