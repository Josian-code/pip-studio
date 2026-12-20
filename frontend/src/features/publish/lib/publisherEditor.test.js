// @vitest-environment-options {"url":"https://editor.test/"}
import { afterEach, describe, expect, it, vi } from "vitest";
import { fillEditor } from "../../../../publish-helper/editor.js";
import manifest from "../../../../publish-helper/manifest.json";
import { publishDestinations } from "@/shared/config/publishDestinations";

const draft = { title: "原题", body: "第一段\n\n第二段", combined: "原题\n\n第一段\n\n第二段" };
function editor(html) {
  document.body.innerHTML = html;
  for (const el of document.querySelectorAll("input,textarea")) el.getClientRects = () => [{}];
}
afterEach(() => document.body.replaceChildren());

describe("助手对编辑器的写入边界", () => {
  it("只申请用户点击触发的权限，44 个网页渠道均能向普通空白表单填写，不点击提交", () => {
    expect(manifest.permissions.sort()).toEqual(["activeTab", "scripting", "storage"]);
    expect(manifest.host_permissions).toBeUndefined();
    expect(manifest.content_scripts).toBeUndefined();
    for (const [key, channel] of Object.entries(publishDestinations)) {
      if (channel.editor === "app") continue;
      for (const kind of ["article", "image"]) {
        if (!channel[kind]) continue;
        editor('<input name="title"><textarea name="content"></textarea><button>提交</button>');
        const send = vi.fn();
        document.querySelector("button").onclick = send;
        fillEditor(location.origin, key, kind, channel.editor, "auto", draft);
        const separate = kind === "article" || channel.editor === "note" || key === "reddit";
        expect(document.querySelector("input").value).toBe(separate ? draft.title : "");
        expect(document.querySelector("textarea").value).toBe(separate ? draft.body : draft.combined);
        expect(send).not.toHaveBeenCalled();
      }
    }
  });

  it("不覆盖旧稿、越过域名、写入登录或搜索字段，也不会猜测多个正文框", () => {
    const apply = (origin = location.origin) => fillEditor(origin, "zhihu", "article", "article", "auto", draft);
    editor('<input name="title" value="保留"><textarea name="content">旧稿</textarea>');
    apply();
    expect(document.querySelector("input").value).toBe("保留");
    expect(document.querySelector("textarea").value).toBe("旧稿");
    for (const html of ['<textarea name="content" maxlength="2"></textarea>',
      '<textarea name="content" placeholder="回复"></textarea>', '<textarea name="content" aria-label="搜索"></textarea>',
      '<form><input type="password"><textarea name="content"></textarea></form>',
      '<textarea name="body"></textarea><textarea name="content"></textarea>']) {
      editor(html);
      apply();
      for (const field of document.querySelectorAll("input,textarea")) expect(field.value).toBe("");
    }
    editor('<input name="title">');
    apply("https://another.test");
    expect(document.querySelector("input").value).toBe("");
  });
});
