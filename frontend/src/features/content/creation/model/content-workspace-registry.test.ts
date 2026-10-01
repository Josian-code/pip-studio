import { describe, expect, it, vi } from "vitest";
import type { ContentDocument } from "../api/content-revision.api";
import { contentDocumentHasBody, contentWorkspaceRegistry, createContentWorkspaceRegistry } from "./content-workspace-registry";

vi.mock("../ui/CreativeArticleDocument.vue", () => ({ default: { name: "ArticleWorkspace" } }));
vi.mock("../ui/CreativeGalleryDocument.vue", () => ({ default: { name: "GalleryWorkspace" } }));

const article: ContentDocument = {
  schemaVersion: 1, contentType: "article", presentationSubtype: null,
  title: "Title", summary: "", markdown: "Body", media: [],
};

describe("content workspace registry", () => {
  it("registers every supported historical schema without mutating null subtype", () => {
    for (const schemaVersion of [1, 2, 3]) {
      expect(contentWorkspaceRegistry.resolve({ contentType: "article", schemaVersion, presentationSubtype: null })?.kind)
        .toBe("article");
    }
    expect(contentWorkspaceRegistry.resolve({ contentType: "image", schemaVersion: 4, presentationSubtype: "imageGallery" })?.kind)
      .toBe("gallery");
    expect(contentWorkspaceRegistry.resolve(article)?.exportKind).toBe("article");
    expect(article.presentationSubtype).toBeNull();
  });

  it("rejects unknown, malformed, mismatched and unavailable combinations", () => {
    for (const value of [null, {}, { contentType: "article", schemaVersion: "1" },
      { contentType: "article", schemaVersion: 4 }, { contentType: "image", schemaVersion: 1 },
      { contentType: "article", schemaVersion: 99 }, { contentType: "audio", schemaVersion: 4 },
      { contentType: "video", schemaVersion: 4 }, { ...article, presentationSubtype: "imageGallery" }]) {
      expect(contentWorkspaceRegistry.resolve(value)).toBeNull();
    }
    expect(contentWorkspaceRegistry.supports("audio")).toBe(false);
    expect(contentWorkspaceRegistry.supports("video")).toBe(false);
  });

  it("refuses duplicate registrations and invalid default declarations", () => {
    const registration = contentWorkspaceRegistry.resolve(article)!;
    expect(() => createContentWorkspaceRegistry([registration, registration])).toThrow();
    expect(() => createContentWorkspaceRegistry([{ ...registration, schemaVersions: [0] }])).toThrow();
    expect(() => createContentWorkspaceRegistry([{ ...registration, presentationSubtype: "" }])).toThrow();
  });

  it("takes body readiness from the selected host instead of guessing by non-image", () => {
    expect(contentDocumentHasBody(article)).toBe(true);
    expect(contentDocumentHasBody({ ...article, markdown: " " })).toBe(false);
    expect(contentDocumentHasBody({ ...article, presentationSubtype: "unsupported" })).toBe(false);
    expect(contentDocumentHasBody({ schemaVersion: 4, contentType: "image", presentationSubtype: null,
      title: "Title", summary: "", markdown: "", media: [] })).toBe(false);
  });

  it("creates independent documents and rejects unavailable types and subtypes", () => {
    const first = contentWorkspaceRegistry.createDocument("article");
    const second = contentWorkspaceRegistry.createDocument("article");
    first.title = "Changed";
    first.media.push({ assetId: "1", role: "cover", image: {
      schemaVersion: 1, contentType: "image/png", sizeBytes: 1, width: 1, height: 1, checksum: "checksum",
    } });
    expect(second.title).toBe("");
    expect(second.media).toEqual([]);
    expect(contentWorkspaceRegistry.createDocument("image").schemaVersion).toBe(4);
    expect(contentWorkspaceRegistry.supports("article", "imageGallery")).toBe(false);
    expect(contentWorkspaceRegistry.supports("article", "")).toBe(false);
    expect(contentWorkspaceRegistry.supports("article", null)).toBe(true);
    expect(() => contentWorkspaceRegistry.createDocument("audio")).toThrow();
    expect(() => contentWorkspaceRegistry.createDocument("image", "richArticle")).toThrow();
  });

  it("rejects factory documents outside the registered contract", () => {
    const registration = contentWorkspaceRegistry.resolve(article)!;
    expect(() => createContentWorkspaceRegistry([{ ...registration, initialDocument: () => ({
      schemaVersion: 4, contentType: "image", presentationSubtype: null,
      title: "", summary: "", markdown: "", media: [],
    }) }])).toThrow();
  });
});
