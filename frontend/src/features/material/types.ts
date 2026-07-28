export interface TemplateRecord {
  [key: string]: unknown;
}

export interface TemplateAssetRegistry extends TemplateRecord {
  componentCount?: number | undefined;
  stylePackCount?: number | undefined;
}

export interface TemplateComponentStatusState extends TemplateRecord {
  rebuilding?: boolean | undefined;
}

export interface TemplateStats extends TemplateRecord {
  articleTemplateCategoryCount?: number | undefined;
  learnedStyleCount?: number | undefined;
  templateAssetPackCount?: number | undefined;
}

export interface TemplateCardItem extends TemplateRecord {
  category?: string | undefined;
  description?: string | undefined;
  engine?: string | undefined;
  id?: number | string | undefined;
  label?: string | undefined;
  name?: string | undefined;
  notes?: string | undefined;
  previewKey?: string | undefined;
  previewKind?: string | undefined;
  sourceValue?: string | undefined;
  themeKey?: string | undefined;
}

export interface TemplateCardState extends TemplateRecord {
  loading?: boolean | undefined;
  rebuilding?: boolean | undefined;
  rebuildingTemplateKey?: string | undefined;
}

export interface TemplateCategoryDisplay {
  count: number;
  name: string;
}

export interface TemplateAssetDrawerItem extends TemplateRecord {
  category?: string | undefined;
  engine?: string | undefined;
  label?: string | undefined;
}

export type TemplateAssetPack = TemplateRecord | null;

export interface TemplateDrawerModeOption extends TemplateRecord {
  label?: string | undefined;
  value?: string | undefined;
}

export type TemplateAssetPackLoadingResolver = (item: TemplateAssetDrawerItem) => boolean;
export type TemplateAssetPreviewHintResolver = (item: TemplateAssetDrawerItem) => unknown;
export type TemplateCanRebuildResolver = (item: TemplateCardItem) => boolean;
export type TemplateEngineResolver = (engine: unknown) => boolean;
export type TemplateItemPreviewUrlResolver = (item: TemplateCardItem) => string;
export type TemplatePreviewUrlResolver = (item: TemplateAssetDrawerItem) => string;

export interface TemplateImportFormState extends TemplateRecord {
  category?: string | undefined;
  sourceUrl?: string | undefined;
  templateName?: string | undefined;
}

export interface TemplateImportUiState extends TemplateRecord {
  importingFile?: boolean | undefined;
  importingUrl?: boolean | undefined;
}

export interface TemplateUploadListItem extends File {
  originFileObj?: File | undefined;
  status?: string | undefined;
  uid?: string | undefined;
}

export type TemplateBeforeUploadHandler = (file: TemplateUploadListItem) => boolean | Promise<boolean>;
