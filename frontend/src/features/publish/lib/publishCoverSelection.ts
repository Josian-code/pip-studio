export interface CoverUploadFileLike extends File {
  uid?: string | undefined;
}

export interface CoverFileListItem {
  uid: string;
  name: string;
  status: "done";
  originFileObj: File;
}

interface CroppedCoverFileOptions {
  defaultName?: string | undefined;
  defaultType?: string | undefined;
  getLastModified?: (() => number) | undefined;
}

const DEFAULT_CROPPED_COVER_NAME = "cover-900x383.jpg";
const DEFAULT_CROPPED_COVER_TYPE = "image/jpeg";

export function buildUploadedCoverFileItem(file: CoverUploadFileLike, fallbackUid: string): CoverFileListItem {
  return {
    uid: file.uid || fallbackUid,
    name: file.name,
    status: "done",
    originFileObj: file,
  };
}

export function normalizeCroppedCoverFile(fileLike: Blob | File, options: CroppedCoverFileOptions = {}): File {
  if (fileLike instanceof File) return fileLike;

  const defaultName = options.defaultName || DEFAULT_CROPPED_COVER_NAME;
  const defaultType = options.defaultType || DEFAULT_CROPPED_COVER_TYPE;

  return new File([fileLike], defaultName, {
    type: fileLike.type || defaultType,
    lastModified: options.getLastModified ? options.getLastModified() : Date.now(),
  });
}

export function buildCroppedCoverFileItem(file: File, uid: string): CoverFileListItem {
  return {
    uid,
    name: file.name || DEFAULT_CROPPED_COVER_NAME,
    status: "done",
    originFileObj: file,
  };
}
