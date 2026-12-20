import { fillEditor } from "./editor.js";

const panel = document.querySelector("#panel");
const notice = document.querySelector("#message");
const version = chrome.runtime.getManifest().version;
document.querySelector("#version").textContent = "v" + version;

function add(tag, text, parent = panel) {
  const element = document.createElement(tag);
  element.textContent = text;
  parent.append(element);
  return element;
}

function button(label, run, parent = panel, primary = false) {
  const control = add("button", label, parent);
  if (primary) control.className = "primary";
  control.addEventListener("click", async () => {
    const actions = [...panel.querySelectorAll("button")];
    actions.forEach(item => { item.disabled = true; });
    notice.textContent = "处理中…";
    try {
      notice.textContent = await run() || "";
    } catch {
      notice.textContent = "操作未完成。请保持原工作台和目标编辑器打开，或返回交接材料手动操作。";
    } finally {
      actions.forEach(item => { item.disabled = false; });
    }
  });
}

// 函数经 scripting 在已授权标签页的隔离环境中执行。禁止取任意 URL 或站点会话。
function inspectStudio(appVersion) {
  const marker = document.querySelector("[data-pip-publisher]");
  if (!marker) return null;
  marker.dataset.pipPublisher = appVersion;
  marker.dispatchEvent(new Event("pip-publisher-ready"));
  return [...document.querySelectorAll("[data-pip-draft]")].slice(0, 50).map(({ dataset: d }) => ({
    id: d.pipDraft, key: d.platform, kind: d.kind, account: d.account,
  }));
}

async function readDraft(ref, imageIndex) {
  const row = [...document.querySelectorAll("[data-pip-draft]")].find(item => item.dataset.pipDraft === ref.id);
  if (!row || row.dataset.platform !== ref.key || row.dataset.kind !== ref.kind) return null;
  const { title, body, media, account } = row.dataset;
  const images = JSON.parse(media);
  if (imageIndex < 0) return { title, body, account, images: images.length };
  const file = images[imageIndex];
  if (!file || !file.url.startsWith("blob:" + location.origin + "/")
      || !["image/png", "image/jpeg"].includes(file.type)) return null;
  const blob = await (await fetch(file.url, { credentials: "omit" })).blob();
  if (blob.size > 10000000 || !blob.size || blob.type !== file.type) return null;
  const reader = new FileReader();
  return await new Promise(resolve => {
    reader.onerror = () => resolve(null);
    reader.onload = () => resolve({ type: file.type, data: reader.result.split(",")[1] });
    reader.readAsDataURL(blob);
  });
}

async function runIn(target, func, ...args) {
  const [response] = await chrome.scripting.executeScript({ target, func, args });
  if (!response?.documentId) throw new Error("无法定位文档");
  return response;
}

async function main() {
  const destinations = await (await fetch(chrome.runtime.getURL("destinations.json"))).json();
  const [tab] = await chrome.tabs.query({ active: true, currentWindow: true });
  const url = new URL(tab.url);
  const local = ["localhost", "127.0.0.1", "[::1]"].includes(url.hostname);
  if (url.protocol !== "https:" && !(url.protocol === "http:" && local)) {
    add("p", "请在使用 HTTPS 的工作台或对应平台的编辑器中点击助手。");
    return;
  }
  const current = await runIn({ tabId: tab.id }, inspectStudio, version);
  const target = { tabId: tab.id, documentIds: [current.documentId] };
  function destination(ref) {
    if (!ref || !Object.hasOwn(destinations, ref.key) || !["image", "article"].includes(ref.kind)) return null;
    const channel = destinations[ref.key];
    const href = channel[ref.kind];
    return channel.editor !== "app" && href ? { ...channel, href } : null;
  }

  if (Array.isArray(current.result)) {
    const drafts = current.result.filter(item => destination(item));
    add("h2", drafts.length ? "选择目标账号" : "已连接当前工作台");
    add("p", drafts.length ? "打开对应编辑器，登录后再次点击助手。" : "确认发布包后，在任务结果中点击「准备网页助手」，再打开本面板。");
    for (const { id, key, kind, account } of drafts) {
      const ref = { id, key, kind };
      const channel = destination(ref);
      button(channel.name + " · " + account + "  ↗", async () => {
        // 仅短暂记录文档定位，正文、账号、原图均不进扩展存储。
        await chrome.storage.session.set({ source: { target, ref, origin: url.origin, expires: Date.now() + 1800000 } });
        await chrome.tabs.create({ url: channel.href });
      });
    }
    return;
  }

  const { source } = await chrome.storage.session.get("source");
  if (!source || source.expires < Date.now()) {
    await chrome.storage.session.remove("source");
    add("p", "请先在 Pip Studio 的发布结果页准备网页助手，并从助手打开对应平台。");
    return;
  }
  const index = (await runIn(source.target, inspectStudio, version)).result;
  const matching = index?.filter(item => {
    const channel = destination(item);
    return channel && item.id === source.ref?.id && item.key === source.ref.key && item.kind === source.ref.kind
      && new URL(channel.href).origin === url.origin;
  });
  if (matching?.length !== 1) {
    add("p", "当前网址与已准备的平台不匹配。请回工作台选择目标，跨域跳转后可手动复制和下载。");
    return;
  }
  const { id, key, kind } = matching[0];
  const ref = { id, key, kind };
  const channel = destination(ref);
  async function read(index = -1) {
    const result = (await runIn(source.target, readDraft, ref, index)).result;
    if (!result) throw new Error("交接材料失效");
    return result;
  }
  const draft = await read();
  const combined = draft.body ? draft.title + "\n\n" + draft.body : draft.title;
  add("h2", channel.name + " · " + draft.account);
  add("p", "来自 " + source.origin + "。请确认当前登录账号。");
  add("p", channel.hint);
  add("pre", combined);
  async function fill(action, payload) {
    const active = (await chrome.storage.session.get("source")).source;
    if (active?.ref?.id !== ref.id || active.target.tabId !== source.target.tabId) throw new Error("已改选其他目标");
    const latest = await read();
    if (latest.account !== draft.account || latest.title !== draft.title || latest.body !== draft.body
        || latest.images !== draft.images || source.expires < Date.now()) throw new Error("交接材料变化");
    return (await runIn(target, fillEditor, url.origin, key, kind, channel.editor, action, payload)).result;
  }
  if (draft.images > 0) {
    if (kind === "image") {
      button("选择并上传 " + draft.images + " 张原图", async () => {
        if (draft.images > 20) throw new Error("超出单次限制");
        const images = [];
        for (let i = 0; i < draft.images; i++) {
          const file = await read(i);
          if (images.reduce((size, item) => size + item.data.length, file.data.length) > 30000000)
            return "图片总量较大，请从交接材料下载原图并按顺序手动上传。";
          images.push(file);
        }
        return fill("images", { images });
      });
    } else {
      add("p", "含 " + draft.images + " 张图片。封面和正文图片请从交接材料下载，按标记插入并删除占位文字。");
    }
  }
  button("填写空白编辑器", () => fill("auto", { title: draft.title, body: draft.body, combined }), panel, true);
  const fields = add("div", "");
  fields.className = "row";
  for (const [name, label] of [["title", "标题"], ["body", kind === "image" ? "配文" : "正文"]]) {
    if (draft[name]) button("当前框填" + label, () => fill(name, { [name]: draft[name] }), fields);
  }
  const copies = add("div", "");
  copies.className = "row";
  for (const [text, label] of [[draft.title, "标题"], [draft.body, "正文"], [combined, "全部"]]) {
    if (text) button("复制" + label, async () => {
      await navigator.clipboard.writeText(text);
      return "已复制" + label + "，请在编辑器粘贴并核对。";
    }, copies);
  }
  button("返回工作台选择下一项", () => chrome.tabs.update(source.target.tabId, { active: true }).then(() => ""));
}

main().catch(() => {
  notice.textContent = "暂时无法读取当前页面。请从工作台重新选择目标，或使用交接材料手动填写。";
});
