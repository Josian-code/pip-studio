import { createPinia, setActivePinia } from "pinia";
import { createApp, h, nextTick, type App } from "vue";
import { afterEach, beforeEach, expect, it, vi } from "vitest";
import { getDashboard, getDashboardWorks } from "../../api";
import { useDashboardPageRuntime } from "./useDashboardPageRuntime";

vi.mock("../../api", () => ({ getDashboard:vi.fn(), getDashboardWorks:vi.fn(), getDashboardIdeas:vi.fn() }));
vi.mock("@/features/content/creation", () => ({ listStickerDrafts:() => [] }));

let app: App | undefined;
let root: HTMLElement;
let runtime: ReturnType<typeof useDashboardPageRuntime>;
let pinia: ReturnType<typeof createPinia>;
async function visit(owner: string) {
  app?.unmount();
  root.scrollTop = 0;
  app = createApp({ setup() {
    runtime = useDashboardPageRuntime({ owner });
    return () => h("section", { ref:runtime.contentSectionRef });
  } });
  app.use(pinia);
  app.mount(root);
  await vi.waitFor(() => expect(runtime.state.loading).toBe(false));
  await nextTick();
}

beforeEach(() => {
  vi.resetAllMocks();
  pinia = createPinia();
  setActivePinia(pinia);
  root = document.createElement("main");
  root.className = "studio-content";
  document.body.appendChild(root);
  vi.mocked(getDashboard).mockResolvedValue({works:[{id:"3"}],ideas:[{id:"2"}],
    pagination:{works:{hasMore:true,nextOffset:1,total:3}}});
});
afterEach(() => {
  app?.unmount();
  app = undefined;
  root.remove();
});

it("同一账号回到首页恢复作品标签和位置，换账号后不带入",async () => {
  await visit("u1-space1");
  runtime.contentMode.value = "works";
  root.scrollTop = 472;
  await visit("u1-space1");
  expect(runtime.contentMode.value).toBe("works");
  expect(root.scrollTop).toBe(472);
  await visit("u2-space1");
  expect(runtime.contentMode.value).toBe("ideas");
  expect(root.scrollTop).toBe(0);
});

it("切换工作空间后忽略旧页面迟到的更多作品", async () => {
  await visit("u1-space1");
  runtime.contentMode.value = "works";
  let complete: () => void = () => {};
  vi.mocked(getDashboardWorks).mockImplementationOnce(() => new Promise(resolve => {
    complete = () => resolve({items:[{id:"private"}]});
  }));
  const late = runtime.loadMoreActiveContent();
  expect(getDashboardWorks).toHaveBeenCalledOnce();
  await visit("u1-space2");
  complete();
  await late;
  expect(runtime.state.works).toEqual([{id:"3"}]);
  expect(runtime.contentMode.value).toBe("ideas");
});

it("最近工作稿与旧文章合并排序，长 ID 精确打开原作品，翻页只计算旧文章偏移", async () => {
  const id = "9154321098765432101";
  vi.mocked(getDashboard).mockResolvedValueOnce({
    recentWorks:[{ contentItemId:id, title:"今天的草稿", updatedAt:"2026-12-20 12:45:00" }],
    works:[{ id, title:"旧文章", updatedAt:"2026-12-20 13:00:00" }],
    pagination:{works:{hasMore:true,nextOffset:1,total:2}},
  });
  vi.mocked(getDashboardWorks).mockResolvedValueOnce({items:[{id:"6",title:"昨天",updatedAt:"2026-12-19 12:00:00"}]});
  await visit("owner-works");
  runtime.contentMode.value = "works";
  expect(runtime.activePagination.value.total).toBe(3);
  await runtime.loadMoreActiveContent();
  expect(getDashboardWorks).toHaveBeenCalledWith(expect.objectContaining({offset:1}));
  const items = runtime.activeItems.value;
  expect(items.map(item => item["title"])).toEqual(["旧文章","今天的草稿","昨天"]);
  expect(runtime.workPath(items[0]!)).toBe("/articles/edit?contentItemId=" + id);
  expect(runtime.workPath(items[1]!)).toBe("/creation?itemId=" + id);
  expect(items[1]!["key"]).toBe("work:" + id);
});
