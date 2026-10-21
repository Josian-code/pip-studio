import { createApp, h, nextTick, ref } from "vue";
import { expect, it, vi } from "vitest";
import AccountBasicRecordEditor from "./AccountBasicRecordEditor.vue";

it("previews a selected image, rejects invalid files and keeps hidden historical fields", async () => {
  const value = ref({ name: "原名称", displayName: "历史昵称", avatarUrl: "", accountUrl: "https://example.com/home",
    accountType: "page", externalAccountId: "old-id", authorName: "署名" });
  const preview = ref("");
  const picked = vi.fn(() => { preview.value = "blob:avatar-preview"; });
  const host = document.body.appendChild(document.createElement("div"));
  const app = createApp({ render: () => h(AccountBasicRecordEditor, { value: value.value, avatarPreview: preview.value,
    "onUpdate:value": (next) => { value.value = next; }, "onAvatar-file": picked,
    "onAvatar-clear": () => { preview.value = ""; },
  }) });
  app.mount(host);
  async function choose(file: File) {
    const input = host.querySelector<HTMLInputElement>('input[type="file"]')!;
    Object.defineProperty(input, "files", { configurable: true, value: [file] });
    input.dispatchEvent(new Event("change", { bubbles: true }));
    await nextTick();
  }
  try {
    const fileInput = host.querySelector<HTMLInputElement>('input[type="file"]')!;
    const openPicker = vi.spyOn(fileInput, "click").mockImplementation(() => {});
    const avatar = host.querySelector<HTMLButtonElement>('button[aria-label="上传账号头像"]')!;
    avatar.click();
    expect(openPicker).toHaveBeenCalledOnce();
    expect(avatar.textContent).not.toContain("上传头像");
    const name = host.querySelector<HTMLInputElement>('input[aria-label="账号名称"]')!;
    name.value = "新名称";
    name.dispatchEvent(new Event("input", { bubbles: true }));
    await nextTick();
    expect(value.value).toMatchObject({ name: "新名称", displayName: "历史昵称", externalAccountId: "old-id", authorName: "署名" });
    for (const file of [new File(["invalid"], "image.svg", { type: "image/svg+xml" }),
      new File([new Uint8Array(2 * 1024 * 1024 + 1)], "large.png", { type: "image/png" })]) {
      await choose(file);
      expect(host.querySelector('[role="alert"]')?.textContent).toContain("2 MiB");
    }
    expect(picked).not.toHaveBeenCalled();
    await choose(new File(["fixture"], "avatar.png", { type: "image/png" }));
    expect(picked).toHaveBeenCalledOnce();
    expect(host.querySelector('img')?.getAttribute("src")).toBe("blob:avatar-preview");
    expect(host.querySelector('[role="alert"]')).toBeNull();
    [...host.querySelectorAll('button')].find((button) => button.textContent === "移除头像")!.click();
    await nextTick();
    expect(host.querySelector('img')).toBeNull();
    expect(value.value.avatarUrl).toBe("");
  } finally { app.unmount(); host.remove(); }
});
