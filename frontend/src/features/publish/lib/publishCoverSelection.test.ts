import { describe, expect, it } from "vitest";

import {
  buildCroppedCoverFileItem,
  buildUploadedCoverFileItem,
  normalizeCroppedCoverFile,
} from "./publishCoverSelection";

describe("publishCoverSelection", () => {
  it("builds an uploaded cover file item without changing the original file", () => {
    const file = new File(["cover"], "cover.png", { type: "image/png" });
    Object.defineProperty(file, "uid", {
      value: "upload-1",
    });

    expect(buildUploadedCoverFileItem(file, "fallback-uid")).toEqual({
      uid: "upload-1",
      name: "cover.png",
      status: "done",
      originFileObj: file,
    });
  });

  it("uses the fallback uid for uploaded cover files without an upload uid", () => {
    const file = new File(["cover"], "cover.png", { type: "image/png" });

    expect(buildUploadedCoverFileItem(file, "fallback-uid")).toMatchObject({
      uid: "fallback-uid",
      name: "cover.png",
      status: "done",
      originFileObj: file,
    });
  });

  it("keeps a cropped File instance unchanged", () => {
    const file = new File(["cover"], "cropped.png", { type: "image/png", lastModified: 123 });

    expect(normalizeCroppedCoverFile(file)).toBe(file);
  });

  it("wraps a cropped blob as the default cover file", () => {
    const blob = new Blob(["cover"], { type: "image/webp" });
    const file = normalizeCroppedCoverFile(blob, { getLastModified: () => 123 });

    expect(file).toBeInstanceOf(File);
    expect(file.name).toBe("cover-900x383.jpg");
    expect(file.type).toBe("image/webp");
    expect(file.lastModified).toBe(123);
  });

  it("builds a cropped cover file item with the generated uid", () => {
    const file = new File(["cover"], "cropped.png", { type: "image/png" });

    expect(buildCroppedCoverFileItem(file, "cover-crop-123")).toEqual({
      uid: "cover-crop-123",
      name: "cropped.png",
      status: "done",
      originFileObj: file,
    });
  });
});
