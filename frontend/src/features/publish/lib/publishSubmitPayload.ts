interface PublishSubmitForm {
  title: string;
  summary: string;
}

type PublishCoverFileListItem = Blob | string | { originFileObj?: Blob | string };

export function resolvePublishCoverFile(coverFileList: PublishCoverFileListItem[] = []) {
  if (!coverFileList.length) return null;
  const firstCoverFile = coverFileList[0];
  if (firstCoverFile && typeof firstCoverFile === "object" && "originFileObj" in firstCoverFile) {
    return firstCoverFile.originFileObj || firstCoverFile;
  }
  return firstCoverFile;
}

export function buildPublishSubmitFormData(form: PublishSubmitForm, coverFileList: PublishCoverFileListItem[] = []) {
  const formData = new FormData();
  formData.append("title", form.title);
  formData.append("summary", form.summary);
  const coverFile = resolvePublishCoverFile(coverFileList);
  if (coverFile) {
    formData.append("coverFile", coverFile as Blob | string);
  }
  return formData;
}
