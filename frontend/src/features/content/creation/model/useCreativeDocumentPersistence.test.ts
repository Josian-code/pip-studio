// @vitest-environment jsdom
import { effectScope, ref } from "vue";
import { createPinia, setActivePinia } from "pinia";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { useCreativeDocumentPersistence } from "./useCreativeDocumentPersistence";
import type { CreativeDocumentFlowScope } from "./useCreativeDocumentPersistence";
import { creativeClone, useCreativeWorkspaceStore } from "./creative-workspace.store";
import type { ContentRevisionWorkspace, ContentRevisionSavePayload } from "../api/content-revision.api";

const mocks = vi.hoisted(() => ({ save: vi.fn(), read: vi.fn() }));
vi.mock("../api/content-revision.api", () => ({ saveContentRevision: mocks.save, getContentRevisionWorkspace: mocks.read }));
vi.mock("../ui/CreativeArticleDocument.vue", () => ({ default: { name: "ArticleWorkspace" } }));
vi.mock("../ui/CreativeGalleryDocument.vue", () => ({ default: { name: "GalleryWorkspace" } }));
vi.mock("@vueuse/core", () => ({
  useOnline: () => ref(true), useDocumentVisibility: () => ref("visible"),
  useTimeoutFn: () => ({ start: vi.fn(), stop: vi.fn(), isPending: ref(false) }),
}));

function head(): ContentRevisionWorkspace {
  return {
    contentItemId: "21", workspaceId: "11", version: "1", briefId: "31", contentType: "article",
    presentationSubtype: null, distributionIdentity: "21", frozenBodyId: null,
    working: { contentItemId: "21", contentBodyId: "41", workspaceId: "11", creationAccountId: null, creationSceneKey: null,
      versionNo: 1, bodyVersion: "1", status: "working", bodyHash: "a".repeat(64), briefVersionId: null,
      baseBodyId: null, frozenFromItemVersion: null, generation: null,
      document: { schemaVersion: 1, contentType: "article", presentationSubtype: null,
        title: "Original", summary: "", markdown: "Original body", media: [] } },
  };
}
function saved(payload: ContentRevisionSavePayload): ContentRevisionWorkspace {
  const value = head();
  value.version = "2";
  value.working!.bodyVersion = "2";
  value.working!.document = creativeClone(payload.document);
  value.working!.bodyHash = "b".repeat(64);
  return value;
}
function deferred<T>() {
  let resolve!: (value: T) => void;
  const promise = new Promise<T>((done) => { resolve = done; });
  return { promise, resolve };
}

describe("scoped creative document persistence", () => {
  let vueScope: ReturnType<typeof effectScope>;
  let store: ReturnType<typeof useCreativeWorkspaceStore>;
  let persistence: ReturnType<typeof useCreativeDocumentPersistence>;
  let ticket: CreativeDocumentFlowScope;
  let enabled: boolean;
  let interactive: boolean;
  let current: boolean;

  beforeEach(() => {
    vi.resetAllMocks();
    setActivePinia(createPinia());
    store = useCreativeWorkspaceStore();
    store.acceptHead(head());
    store.document.title = "Edited";
    enabled = false;
    interactive = false;
    current = true;
    ticket = { workspaceId: "11", contentItemId: "21", current: () => current };
    vueScope = effectScope();
    vueScope.run(() => {
      persistence = useCreativeDocumentPersistence({ workspaceId: () => "11", enabled: () => enabled,
        interactive: () => interactive, flowEnabled: (value) => value === ticket && current });
    });
    mocks.save.mockImplementation(async (payload: ContentRevisionSavePayload) => saved(payload));
  });
  afterEach(() => vueScope.stop());

  it("saves the dirty document under its own outer busy lock and returns the acknowledged double version", async () => {
    expect(persistence.canSave.value).toBe(false);
    const result = await persistence.ensureSavedForFlow(ticket);
    expect(result.kind).toBe("done");
    if (result.kind === "done") {
      expect(result.value.version).toBe("2");
      expect(result.value.working?.bodyVersion).toBe("2");
    }
    expect(mocks.save).toHaveBeenCalledOnce();
    expect(store.documentDirty).toBe(false);
    expect(persistence.pending.value).toBe(false);
  });

  it("rejects a forged scope and an interactive lock without issuing a save", async () => {
    expect((await persistence.ensureSavedForFlow({ ...ticket })).kind).toBe("blocked");
    interactive = true;
    expect((await persistence.ensureSavedForFlow(ticket)).kind).toBe("blocked");
    expect(mocks.save).not.toHaveBeenCalled();
  });

  it("does not resubmit an uncertain save or claim it is complete", async () => {
    mocks.save.mockRejectedValue(new Error("response lost"));
    expect(await persistence.ensureSavedForFlow(ticket)).toEqual({ kind: "waiting", reason: "recovery" });
    expect(await persistence.ensureSavedForFlow(ticket)).toEqual({ kind: "waiting", reason: "recovery" });
    expect(mocks.save).toHaveBeenCalledOnce();
    expect(store.documentDirty).toBe(true);
  });

  it("retains newer local edits while stopping the flow after the original save", async () => {
    const reply = deferred<ContentRevisionWorkspace>();
    mocks.save.mockReturnValue(reply.promise);
    const result = persistence.ensureSavedForFlow(ticket);
    const payload = mocks.save.mock.calls[0]![0] as ContentRevisionSavePayload;
    store.document.title = "Newer local edit";
    reply.resolve(saved(payload));
    expect((await result).kind).toBe("blocked");
    expect(store.document.title).toBe("Newer local edit");
    expect(store.documentDirty).toBe(true);
  });

  it("does not accept a late save into a different work in the same workspace", async () => {
    const reply = deferred<ContentRevisionWorkspace>();
    mocks.save.mockReturnValue(reply.promise);
    const result = persistence.ensureSavedForFlow(ticket);
    const payload = mocks.save.mock.calls[0]![0] as ContentRevisionSavePayload;
    const other = head();
    other.contentItemId = "99";
    other.working!.contentItemId = "99";
    store.acceptHead(other);
    current = false;
    reply.resolve(saved(payload));
    expect((await result).kind).toBe("blocked");
    expect(store.head?.contentItemId).toBe("99");
    expect(store.head?.version).toBe("1");
  });

  it("blocks a version conflict and allows a clean acknowledged head without another write", async () => {
    store.conflict = true;
    expect((await persistence.ensureSavedForFlow(ticket)).kind).toBe("blocked");
    store.acceptHead(head());
    const result = await persistence.ensureSavedForFlow(ticket);
    expect(result.kind).toBe("done");
    expect(mocks.save).not.toHaveBeenCalled();
  });
});
