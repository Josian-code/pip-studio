import { describe, expect, it } from "vitest";

import type { InspirationDiscoveryChannel } from "../api";
import {
  buildSubscriptionTemplateFields,
  subscriptionTemplateAddress,
  subscriptionTemplateFieldHelp,
  subscriptionTemplateParameterError,
  subscriptionTemplateServerPrerequisite,
} from "./subscription-template";

function channel(overrides: Partial<InspirationDiscoveryChannel> = {}): InspirationDiscoveryChannel {
  return {
    channelId: 1,
    channelKey: "bilibili-user-video",
    channelName: "UP 主投稿",
    entryType: "route_template",
    followable: false,
    subscriptionAvailable: true,
    subscriptionStatus: "available",
    followed: false,
    platformId: 2,
    platformKey: "bilibili",
    platformName: "哔哩哔哩",
    subscriberCount: 0,
    templateProviderType: "rsshub",
    templateRoute: "/bilibili/user/video/:uid/:embed?",
    templateSchemaJson: JSON.stringify({
      type: "object",
      required: ["uid"],
      properties: {
        uid: {
          type: "string",
          title: "Uid",
          description:
            "填写该平台此项参数的值。通常可以从目标页面地址、账号主页或平台分类说明中找到。",
        },
        embed: {
          type: "string",
          title: "Embed",
        },
      },
    }),
    ...overrides,
  };
}

describe("subscription template helpers", () => {
  it("localizes common parameter labels and explains where to find them", () => {
    const fields = buildSubscriptionTemplateFields(channel());

    expect(fields).toHaveLength(2);
    expect(fields[0]).toMatchObject({
      key: "uid",
      title: "用户 ID",
      required: true,
      placeholder: "例如：12345678",
    });
    expect(fields[0]?.description).toContain("账号主页");
    expect(subscriptionTemplateFieldHelp(fields[0]!)).toContain("此项必填");
    expect(fields[1]).toMatchObject({
      key: "embed",
      title: "正文嵌入方式",
      required: false,
    });
  });

  it("shows the RSSHub rule and a live address without optional blank parameters", () => {
    const item = channel();

    expect(subscriptionTemplateAddress(item, {}, true)).toBe(
      "rsshub://bilibili/user/video/:uid/:embed?"
    );
    expect(subscriptionTemplateAddress(item, { uid: "2267573", embed: "" }, false)).toBe(
      "rsshub://bilibili/user/video/2267573"
    );
  });

  it("keeps direct feed templates as HTTP addresses", () => {
    const item = channel({
      templateProviderType: "direct",
      templateRoute: "https://example.com/feed/{keyword}.xml",
    });

    expect(subscriptionTemplateAddress(item, { keyword: "人工智能" }, false)).toBe(
      "https://example.com/feed/%E4%BA%BA%E5%B7%A5%E6%99%BA%E8%83%BD.xml"
    );
  });

  it("renders optional query fields independently of path order and preserves fixed query fields", () => {
    const item = channel({
      templateRoute: "https://api.fxtwitter.com/2/profile/{handle}?about_account=1",
      templateProviderType: "fxtwitter",
      templateSchemaJson: JSON.stringify({ required: ["handle"], properties: {
        lang: { transport: "query" }, handle: {}, count: { transport: "query", default: "20" },
      } }),
    });
    expect(subscriptionTemplateParameterError(item, { handle: "NASA" })).toBe("");
    expect(subscriptionTemplateAddress(item, { handle: "NASA" }, false)).toBe(
      "https://api.fxtwitter.com/2/profile/NASA?about_account=1&count=20"
    );
  });

  it("uses RSSHub parameter context and source links for CareerEngine", () => {
    const item = channel({
      channelName: "公众号（CareerEngine 来源）",
      platformKey: "wechat",
      platformName: "微信公众号",
      templateRoute: "/wechat/ce/:id",
      templateSchemaJson: JSON.stringify({
        type: "object",
        required: ["id"],
        properties: {
          id: {
            type: "string",
            title: "ID",
            description:
              "公众号 id，在 CareerEngine 搜索公众号，通过 URL 中找到对应的公众号 id",
            example: "595a5b14d7164e53908f1606",
            helpLinks: [
              {
                label: "CareerEngine",
                url: "https://search.careerengine.us/",
              },
            ],
          },
        },
      }),
    });

    expect(buildSubscriptionTemplateFields(item)[0]).toMatchObject({
      title: "公众号 ID",
      placeholder: "例如：595a5b14d7164e53908f1606",
      helpLinks: [
        {
          label: "CareerEngine",
          url: "https://search.careerengine.us/",
        },
      ],
    });
    expect(subscriptionTemplateAddress(item, {}, true)).toBe("rsshub://wechat/ce/:id");
  });

  it("preserves catch-all route segments and rejects skipped optional path parameters", () => {
    const item = channel({
      templateRoute: "/example/:section?/:path{.+}?",
      templateSchemaJson: JSON.stringify({
        type: "object",
        properties: {
          section: { type: "string", title: "栏目" },
          path: { type: "string", title: "页面路径" },
        },
      }),
    });

    expect(
      subscriptionTemplateAddress(item, { section: "news", path: "today/hot list" }, false)
    ).toBe("rsshub://example/news/today/hot%20list");
    expect(subscriptionTemplateParameterError(item, { section: "", path: "today" })).toBe(
      "请先填写栏目，路径参数不能跳项填写"
    );
  });

  it("hides RSSHub developer documentation links from the user form", () => {
    const fields = buildSubscriptionTemplateFields(channel({
      templateSchemaJson: JSON.stringify({
        type: "object",
        required: ["uid"],
        properties: {
          uid: {
            type: "string",
            title: "Uid",
            description:
              "填写该平台此项参数的值。通常可以从目标页面地址、账号主页或平台分类说明中找到。",
            helpLinks: [
              {
                label: "查看 RSSHub 路由说明",
                url: "https://docs.rsshub.app/routes/social-media",
              },
            ],
          },
        },
      }),
    }));

    expect(fields[0]).toMatchObject({
      title: "用户 ID",
      description: "打开哔哩哔哩的目标账号主页，从浏览器地址栏中复制用户 ID。",
      helpLinks: [],
    });
  });

  it("uses a user-facing label and source hint for The Paper account IDs", () => {
    const fields = buildSubscriptionTemplateFields(channel({
      channelName: "澎湃号",
      platformKey: "thepaper",
      platformName: "澎湃新闻",
      templateRoute: "/thepaper/user/:pphId",
      templateSchemaJson: JSON.stringify({
        type: "object",
        required: ["pphId"],
        properties: {
          pphId: {
            type: "string",
            title: "pphId",
            description:
              "填写该平台此项参数的值。通常可以从目标页面地址、账号主页或平台分类说明中找到。",
            example: "4221423",
          },
        },
      }),
    }));

    expect(fields[0]).toMatchObject({
      title: "澎湃号 ID",
      description: "打开目标澎湃号主页，从浏览器地址栏中复制澎湃号 ID。",
      placeholder: "例如：4221423",
    });
  });

  it("expands documented routeParams fields and renders one RSSHub path segment", () => {
    const item = channel({
      platformKey: "twitter",
      platformName: "Twitter",
      channelName: "用户动态",
      templateRoute: "/twitter/user/:id/:routeParams?",
      templateSchemaJson: JSON.stringify({
        type: "object",
        required: ["id"],
        properties: {
          id: {
            type: "string",
            title: "账号",
            transport: "path",
          },
          readable: {
            type: "string",
            title: "可读模式",
            transport: "routeParams",
          },
          includeReplies: {
            type: "string",
            title: "包含回复",
            transport: "routeParams",
          },
        },
        routeParameterKeys: ["readable", "includeReplies"],
        routeParameterRequired: false,
      }),
    });

    expect(buildSubscriptionTemplateFields(item).map((field) => field.transport)).toEqual([
      "path",
      "routeParams",
      "routeParams",
    ]);
    expect(
      subscriptionTemplateAddress(
        item,
        { id: "durov", readable: "1", includeReplies: "true" },
        false
      )
    ).toBe("rsshub://twitter/user/durov/readable=1&includeReplies=true");
    expect(
      subscriptionTemplateParameterError(item, {
        id: "durov",
        readable: "",
        includeReplies: "true",
      })
    ).toBe("");
  });

  it("requires at least one expanded route parameter when the route requires it", () => {
    const item = channel({
      templateRoute: "/example/:routeParams",
      templateSchemaJson: JSON.stringify({
        type: "object",
        properties: {
          category: {
            type: "string",
            title: "分类",
            transport: "routeParams",
          },
        },
        routeParameterKeys: ["category"],
        routeParameterRequired: true,
      }),
    });

    expect(subscriptionTemplateParameterError(item, { category: "" })).toBe(
      "请至少填写一个附加订阅参数"
    );
  });

  it("validates any-of parameter groups before submitting the template", () => {
    const item = channel({
      templateSchemaJson: JSON.stringify({
        type: "object",
        required: [],
        anyOfRequired: ["suis", "yorushika"],
        properties: {
          suis: { type: "string", title: "suis" },
          yorushika: { type: "string", title: "Yorushika" },
        },
      }),
    });

    const fields = buildSubscriptionTemplateFields(item);
    expect(fields.every((field) => field.anyOfRequired)).toBe(true);
    expect(subscriptionTemplateParameterError(item, {})).toContain("请至少填写");
    expect(subscriptionTemplateParameterError(item, { suis: "true" })).toBe("");
  });

  it("uses source instructions and masks credential parameters", () => {
    const item = channel({
      templateSchemaJson: JSON.stringify({
        type: "object",
        required: ["cookie"],
        properties: {
          cookie: {
            type: "string",
            title: "站点 Cookie",
            description: "填写站点 Cookie。",
            sourceDescription: "从浏览器开发者工具的请求头中复制完整 Cookie。",
            sensitive: true,
          },
        },
      }),
    });

    const [field] = buildSubscriptionTemplateFields(item);
    expect(field).toMatchObject({ sensitive: true, required: true });
    expect(subscriptionTemplateFieldHelp(field!)).toContain("浏览器开发者工具");
  });

  it("separates server prerequisites from user parameters", () => {
    const item = channel({
      templateSchemaJson: JSON.stringify({
        type: "object",
        required: ["uid"],
        properties: {
          uid: { type: "string", title: "用户 ID" },
        },
        serverPrerequisites: {
          providerType: "rsshub",
          requiredConfigKeys: ["BILIBILI_COOKIE_*"],
          message: "该渠道还需要部署管理员配置 RSSHub。",
        },
      }),
    });

    expect(subscriptionTemplateServerPrerequisite(item)).toContain("部署管理员");
    expect(subscriptionTemplateServerPrerequisite(item)).toContain("BILIBILI_COOKIE_*");
  });

  it("uses precise Chinese titles and does not repeat examples in tooltips", () => {
    const item = channel({
      platformKey: "12306",
      platformName: "12306",
      channelName: "售票信息",
      templateRoute: "/12306/:date/:from/:to",
      templateSchemaJson: JSON.stringify({
        type: "object",
        required: ["date", "from", "to"],
        properties: {
          date: {
            type: "string",
            title: "日期",
            description: "按渠道说明填写日期，格式以输入示例为准。示例：2026-07-20。",
            example: "2026-07-20",
          },
          from: {
            type: "string",
            title: "出发站",
            description: "填写出发站。示例：北京南。",
            example: "北京南",
          },
          to: {
            type: "string",
            title: "到达站",
            description: "填写到达站。示例：上海虹桥。",
            example: "上海虹桥",
          },
        },
      }),
    });

    const fields = buildSubscriptionTemplateFields(item);
    expect(fields.map((field) => field.title)).toEqual(["日期", "出发站", "到达站"]);
    expect(subscriptionTemplateFieldHelp(fields[1]!)).toContain("示例：北京南");
    expect(subscriptionTemplateFieldHelp(fields[1]!).match(/示例：北京南/g)).toHaveLength(1);
  });
});
