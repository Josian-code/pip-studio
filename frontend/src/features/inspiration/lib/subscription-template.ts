import type { InspirationDiscoveryChannel } from "../api";

export interface SubscriptionTemplateField {
  anyOfRequired: boolean;
  defaultValue: string;
  description: string;
  example: string;
  helpText: string;
  helpLinks: Array<{ label: string; url: string }>;
  key: string;
  options: Array<{ label: string; value: string }>;
  placeholder: string;
  required: boolean;
  sensitive: boolean;
  title: string;
  transport: "path" | "routeParams" | "query";
}

const PARAMETER_LABELS: Record<string, string> = {
  account: "账号",
  address: "地址",
  aid: "内容 ID",
  app: "应用",
  appid: "应用 ID",
  author: "作者",
  biz: "公众号 Biz",
  blog: "博客",
  board: "榜单",
  boardid: "榜单 ID",
  bookid: "图书 ID",
  branch: "分支",
  bvid: "视频 BV 号",
  cat: "分类",
  cate: "分类",
  category: "分类",
  categoryid: "分类 ID",
  caty: "分类",
  channel: "频道",
  channelid: "频道 ID",
  cid: "频道 ID",
  city: "城市",
  code: "代码",
  column: "栏目",
  community: "社区",
  configid: "配置 ID",
  country: "国家或地区",
  from: "出发站",
  to: "到达站",
  area: "地区",
  major: "专业 ID",
  school: "学校 ID",
  model: "产品型号",
  media: "媒体类型",
  readable: "易读排版",
  addlinkforpics: "图片链接",
  authornamebold: "作者名加粗",
  forcewebapi: "强制使用 Web API",
  heightofpics: "图片高度",
  medianumber: "媒体编号",
  sizeofauthoravatar: "作者头像尺寸",
  sizeofquotedauthoravatar: "引用作者头像尺寸",
  widthofpics: "图片宽度",
  excludesticky: "排除置顶内容",
  minreplies: "最少回复数",
  maxreplies: "最多回复数",
  revealspoilers: "显示剧透图片",
  creator: "创作者",
  date: "日期",
  department: "部门",
  domain: "域名",
  embed: "正文嵌入方式",
  feed: "订阅源",
  fid: "栏目 ID",
  filter: "筛选条件",
  folder: "文件夹",
  fulltext: "是否获取全文",
  gid: "分组 ID",
  gids: "分组 ID",
  group: "分组",
  handle: "账号名",
  id: "内容 ID",
  image: "图片",
  img: "图片",
  journal: "期刊",
  key: "标识",
  keyword: "关键词",
  keywords: "关键词",
  kw: "关键词",
  lang: "语言",
  language: "语言",
  limit: "返回数量",
  locale: "地区语言",
  location: "地区",
  login: "登录名",
  loginuid: "用户 ID",
  mode: "模式",
  name: "名称",
  number: "编号",
  onlymedia: "仅媒体内容",
  option: "选项",
  order: "排序方式",
  owner: "仓库所有者",
  page: "页码",
  params: "附加参数",
  path: "页面路径",
  period: "时间范围",
  platform: "平台",
  pphid: "澎湃号 ID",
  q: "关键词",
  query: "搜索条件",
  region: "地区",
  repo: "仓库名",
  reposlug: "仓库名",
  routeparams: "附加路由参数",
  section: "栏目",
  site: "站点",
  slug: "页面标识",
  sort: "排序方式",
  sortby: "排序字段",
  sorttype: "排序方式",
  source: "来源",
  state: "地区或状态",
  sub: "子分类",
  tab: "栏目",
  tag: "标签",
  tagid: "标签 ID",
  team: "团队",
  tid: "分类 ID",
  topic: "话题",
  topicid: "话题 ID",
  type: "类型",
  types: "类型",
  uid: "用户 ID",
  url: "页面地址",
  user: "用户名",
  userid: "用户 ID",
  username: "用户名",
};

const PARAMETER_EXAMPLES: Record<string, string> = {
  category: "news",
  channelid: "UCxxxxxxxx",
  country: "CN",
  embed: "留空使用默认值",
  keyword: "人工智能",
  lang: "zh-CN",
  language: "zh-CN",
  limit: "20",
  order: "latest",
  owner: "microsoft",
  page: "1",
  region: "CN",
  repo: "vscode",
  reposlug: "vscode",
  sort: "latest",
  tag: "AI",
  topic: "人工智能",
  type: "all",
  uid: "12345678",
  userid: "12345678",
  username: "zhangsan",
};

const GENERIC_PARAMETER_DESCRIPTION =
  "填写该平台此项参数的值。通常可以从目标页面地址、账号主页或平台分类说明中找到。";

const SENSITIVE_PARAMETER_PATTERN =
  /(authorization|clientsecret|cookie|credential|oauth|password|passwd|secret|session|signature|token)/i;

function normalizedParameterKey(value: string) {
  return value.replace(/[^A-Za-z0-9]/g, "").toLowerCase();
}

function hasChineseText(value: string) {
  return /[\u3400-\u9fff]/.test(value);
}

function parameterTitle(key: string, configuredTitle: string) {
  const mapped = PARAMETER_LABELS[normalizedParameterKey(key)];
  const title = configuredTitle.trim();
  if (mapped && (!title || !hasChineseText(title))) return mapped;
  if (title) return title;
  return mapped || "订阅参数";
}

function contextualParameterTitle(
  key: string,
  configuredTitle: string,
  description: string
) {
  const title = parameterTitle(key, configuredTitle);
  const normalizedKey = normalizedParameterKey(key);
  if (!["id", "aid"].includes(normalizedKey) || hasChineseText(configuredTitle)) {
    return title;
  }
  const contexts: Array<[string, string]> = [
    ["公众号", "公众号 ID"],
    ["用户", "用户 ID"],
    ["账号", "账号 ID"],
    ["频道", "频道 ID"],
    ["栏目", "栏目 ID"],
    ["分类", "分类 ID"],
    ["话题", "话题 ID"],
    ["视频", "视频 ID"],
    ["文章", "文章 ID"],
    ["图书", "图书 ID"],
  ];
  return contexts.find(([keyword]) => description.includes(keyword))?.[1] || title;
}

function parameterSourceHint(key: string, title: string, platformName: string) {
  const normalizedKey = normalizedParameterKey(key);
  const platform = platformName || "平台";
  if (normalizedKey === "pphid") {
    return "打开目标澎湃号主页，从浏览器地址栏中复制澎湃号 ID。";
  }
  if (["uid", "userid", "loginuid"].includes(normalizedKey)) {
    return `打开${platform}的目标账号主页，从浏览器地址栏中复制用户 ID。`;
  }
  if (
    ["account", "author", "creator", "handle", "login", "user", "username"].includes(
      normalizedKey
    )
  ) {
    return `打开${platform}的目标账号主页，从地址栏或主页资料中复制账号名。`;
  }
  if (["channel", "channelid", "cid", "column", "fid", "section"].includes(normalizedKey)) {
    return `打开${platform}的目标频道或栏目页，从地址栏中复制频道或栏目标识。`;
  }
  if (["owner", "repo", "reposlug", "branch"].includes(normalizedKey)) {
    return `打开目标代码仓库，${title}可以从仓库地址中直接找到。`;
  }
  if (
    ["cat", "cate", "category", "categoryid", "caty", "tab", "tid", "type"].includes(
      normalizedKey
    )
  ) {
    return `打开${platform}对应的分类或榜单页面，从地址栏或页面分类入口中找到${title}。`;
  }
  if (["keyword", "keywords", "kw", "q", "query"].includes(normalizedKey)) {
    return `填写你希望持续订阅的搜索词，不需要从${platform}页面复制。`;
  }
  if (["lang", "language", "locale"].includes(normalizedKey)) {
    return "填写语言代码，例如 zh-CN 或 en；不确定时可先留空使用默认值。";
  }
  if (["embed", "fulltext", "onlymedia", "routeparams"].includes(normalizedKey)) {
    return "这是高级可选项，不确定时留空即可，不影响创建基础订阅。";
  }
  if (["url", "domain", "path", "site", "slug"].includes(normalizedKey)) {
    return `打开${platform}的目标页面，从浏览器地址栏中复制对应的${title}。`;
  }
  return `打开${platform}对应的账号、栏目或内容页面，从地址栏或页面资料中查找${title}。`;
}

function parameterExample(key: string, configuredExample: string) {
  return configuredExample.trim() || PARAMETER_EXAMPLES[normalizedParameterKey(key)] || "";
}

function parameterPlaceholder(
  configuredPlaceholder: string,
  configuredTitle: string,
  title: string,
  example: string
) {
  const placeholder = configuredPlaceholder.trim();
  if (placeholder && (hasChineseText(configuredTitle) || !configuredTitle.trim())) {
    return placeholder;
  }
  return example && example !== "留空使用默认值"
    ? `例如：${example}`
    : `请输入${title}`;
}

function normalizedPreviewAddress(value: string) {
  const schemeIndex = value.indexOf("://");
  const prefix = schemeIndex < 0 ? "" : value.slice(0, schemeIndex + 3);
  const remainder = schemeIndex < 0 ? value : value.slice(schemeIndex + 3);
  const queryIndex = remainder.indexOf("?");
  const path = queryIndex < 0 ? remainder : remainder.slice(0, queryIndex);
  const query = queryIndex < 0 ? "" : remainder.slice(queryIndex);
  return `${prefix}${path.replace(/\/{2,}/g, "/").replace(/\/$/, "")}${query}`;
}

function renderTemplateRoute(
  routeTemplate: string,
  values: Record<string, string>,
  preserveMissing: boolean
) {
  let rendered = routeTemplate.replace(
    /\{(?:(?:urlEncode):)?([A-Za-z][A-Za-z0-9_]*)\}/g,
    (placeholder, key: string) => {
      const value = String(values[key] || "").trim();
      return value ? encodeURIComponent(value) : placeholder;
    }
  );
  let skippedOptional = false;
  rendered = rendered.replace(
    /(^|\/):([A-Za-z][A-Za-z0-9_]*)(?:\{([^}]*)\})?(\?)?/g,
    (
      placeholder,
      prefix: string,
      key: string,
      pattern: string | undefined,
      optional: string | undefined
    ) => {
      const value = String(values[key] || "").trim();
      if (value) {
        if (skippedOptional && optional) return placeholder;
        const encoded =
          key === "routeParams"
            ? value
            : pattern
              ? value.split("/").map((part) => encodeURIComponent(part)).join("/")
              : encodeURIComponent(value);
        return `${prefix}${encoded}`;
      }
      if (optional) {
        skippedOptional = true;
        return preserveMissing ? placeholder : "";
      }
      return placeholder;
    }
  );
  return normalizedPreviewAddress(rendered);
}

export function buildSubscriptionTemplateFields(
  item: InspirationDiscoveryChannel | null
): SubscriptionTemplateField[] {
  if (!item) return [];
  try {
    const schema = JSON.parse(item.templateSchemaJson || "{}") as Record<string, unknown>;
    const properties =
      schema["properties"] && typeof schema["properties"] === "object"
        ? (schema["properties"] as Record<string, unknown>)
        : {};
    const required = Array.isArray(schema["required"])
      ? new Set(schema["required"].map((value) => String(value)))
      : new Set<string>();
    const anyOfRequired = Array.isArray(schema["anyOfRequired"])
      ? new Set(schema["anyOfRequired"].map((value) => String(value)))
      : new Set<string>();
    return Object.entries(properties).map(([key, raw]) => {
      const property =
        raw && typeof raw === "object" ? (raw as Record<string, unknown>) : {};
      const configuredTitle = String(property["title"] || "");
      const configuredDescription = String(property["description"] || "").trim();
      const sourceDescription = String(property["sourceDescription"] || "").trim();
      const title = contextualParameterTitle(key, configuredTitle, configuredDescription);
      const example = parameterExample(
        key,
        String(
          property["example"] ||
            (Array.isArray(property["examples"]) ? property["examples"][0] || "" : "")
        )
      );
      const sourceHint = parameterSourceHint(key, title, item.platformName);
      const configuredLinks = Array.isArray(property["helpLinks"])
        ? property["helpLinks"]
            .filter((value) => value && typeof value === "object")
            .map((value) => {
              const link = value as Record<string, unknown>;
              return {
                label: String(link["label"] || ""),
                url: String(link["url"] || ""),
              };
            })
            .filter(
              (link) =>
                /^https?:\/\//i.test(link.url) &&
                !/docs\.rsshub\.app/i.test(link.url) &&
                !/RSSHub\s*路由说明/i.test(link.label)
            )
        : [];
      const options = Array.isArray(property["options"])
        ? property["options"]
            .filter((value) => value && typeof value === "object")
            .map((value) => {
              const option = value as Record<string, unknown>;
              return {
                label: String(option["label"] || option["value"] || ""),
                value: String(option["value"] || ""),
              };
            })
            .filter((option) => option.value)
        : [];
      return {
        anyOfRequired: anyOfRequired.has(key),
        defaultValue: String(property["default"] || ""),
        description:
          configuredDescription &&
          configuredDescription !== GENERIC_PARAMETER_DESCRIPTION &&
          hasChineseText(configuredDescription)
            ? configuredDescription.replace(/\bid\b/gi, "ID")
            : sourceHint,
        example,
        helpText:
          [
            configuredDescription &&
            configuredDescription !== GENERIC_PARAMETER_DESCRIPTION &&
            configuredDescription !== sourceHint
              ? configuredDescription
              : "",
            sourceDescription &&
            sourceDescription !== configuredDescription &&
            sourceDescription !== GENERIC_PARAMETER_DESCRIPTION
              ? sourceDescription
              : "",
            sourceHint,
          ]
            .filter(Boolean)
            .join(" "),
        helpLinks: configuredLinks,
        key,
        options,
        placeholder: parameterPlaceholder(
          String(property["placeholder"] || ""),
          configuredTitle,
          title,
          example
        ),
        required: required.has(key),
        sensitive:
          property["sensitive"] === true ||
          SENSITIVE_PARAMETER_PATTERN.test(normalizedParameterKey(key)),
        title,
        transport: property["transport"] === "query" ? "query"
          : property["transport"] === "routeParams" ? "routeParams" : "path",
      };
    });
  } catch {
    return [];
  }
}

export function subscriptionTemplateFieldHelp(field: SubscriptionTemplateField) {
  const helpText = field.helpText || `填写${field.title}。`;
  return [
    helpText,
    field.example && !helpText.includes(field.example) ? `示例：${field.example}` : "",
    field.required && !helpText.includes("必填") ? "此项必填。" : "",
    field.anyOfRequired && !helpText.includes("任选")
      ? "此项与同组参数任选一项填写。"
      : "",
    !field.required && !field.anyOfRequired && !helpText.includes("可选")
      ? "此项可选，留空时使用平台默认值。"
      : "",
  ]
    .filter(Boolean)
    .join(" ");
}

export function subscriptionTemplateServerPrerequisite(
  item: InspirationDiscoveryChannel | null
) {
  if (!item) return "";
  try {
    const schema = JSON.parse(item.templateSchemaJson || "{}") as Record<string, unknown>;
    const prerequisite =
      schema["serverPrerequisites"] && typeof schema["serverPrerequisites"] === "object"
        ? (schema["serverPrerequisites"] as Record<string, unknown>)
        : {};
    const requiredConfigKeys = Array.isArray(prerequisite["requiredConfigKeys"])
      ? prerequisite["requiredConfigKeys"].map((value) => String(value)).filter(Boolean)
      : [];
    if (!requiredConfigKeys.length) return "";
    const message = String(prerequisite["message"] || "").trim();
    const keySummary = `所需服务端配置：${requiredConfigKeys.join("、")}。`;
    return message ? `${message}${message.endsWith("。") ? "" : "。"}${keySummary}` : keySummary;
  } catch {
    return "";
  }
}

export function subscriptionTemplateParameterError(
  item: InspirationDiscoveryChannel | null,
  values: Record<string, string>
) {
  const fields = buildSubscriptionTemplateFields(item);
  const missingRequired = fields.find(
    (field) => field.required && !String(values[field.key] || field.defaultValue).trim()
  );
  if (missingRequired) return `请填写${missingRequired.title}`;

  const anyOfRequired = fields.filter((field) => field.anyOfRequired);
  if (
    anyOfRequired.length > 0 &&
    !anyOfRequired.some((field) => {
      const value = String(values[field.key] || "").trim().toLowerCase();
      return value && !["false", "0", "off", "no"].includes(value);
    })
  ) {
    return `请至少填写${anyOfRequired.map((field) => field.title).join("、")}中的一项`;
  }

  try {
    const schema = JSON.parse(item?.templateSchemaJson || "{}") as Record<string, unknown>;
    const routeParameterKeys = Array.isArray(schema["routeParameterKeys"])
      ? schema["routeParameterKeys"].map((value) => String(value))
      : [];
    if (
      schema["routeParameterRequired"] === true &&
      !routeParameterKeys.some((key) => String(values[key] || "").trim())
    ) {
      return "请至少填写一个附加订阅参数";
    }
  } catch {
    return "订阅参数配置无效";
  }

  let skippedOptional: SubscriptionTemplateField | null = null;
  for (const field of fields.filter((candidate) => candidate.transport === "path")) {
    const value = String(values[field.key] || field.defaultValue).trim();
    if (!field.required && !value) {
      skippedOptional = field;
      continue;
    }
    if (skippedOptional && value) {
      return `请先填写${skippedOptional.title}，路径参数不能跳项填写`;
    }
  }
  return "";
}

export function subscriptionTemplateAddress(
  item: InspirationDiscoveryChannel | null,
  values: Record<string, string>,
  preserveMissing: boolean
) {
  if (!item?.templateRoute) return "订阅地址由系统自动生成";
  const providerType = String(item.templateProviderType || "").toLowerCase();
  const renderedValues = { ...values };
  try {
    const schema = JSON.parse(item.templateSchemaJson || "{}") as Record<string, unknown>;
    const routeParameterKeys = Array.isArray(schema["routeParameterKeys"])
      ? schema["routeParameterKeys"].map((value) => String(value))
      : [];
    const routeParameters = routeParameterKeys
      .map((key) => [key, String(values[key] || "").trim()] as const)
      .filter(([, value]) => value)
      .map(([key, value]) => `${encodeURIComponent(key)}=${encodeURIComponent(value)}`);
    if (routeParameters.length) {
      renderedValues["routeParams"] = routeParameters.join("&");
    }
  } catch {
    return "订阅参数配置无效";
  }
  const renderedRoute = renderTemplateRoute(
    item.templateRoute,
    renderedValues,
    preserveMissing
  );
  if (/^https?:\/\//i.test(renderedRoute)) {
    const query = buildSubscriptionTemplateFields(item)
      .filter((field) => field.transport === "query")
      .sort((a, b) => a.key < b.key ? -1 : a.key > b.key ? 1 : 0)
      .map((field) => [field.key, String(values[field.key] || field.defaultValue).trim()] as const)
      .filter(([, value]) => value)
      .map(([key, value]) => `${encodeURIComponent(key)}=${encodeURIComponent(value)}`);
    return query.length ? renderedRoute + (renderedRoute.includes("?") ? "&" : "?") + query.join("&") : renderedRoute;
  }
  if (providerType === "rss-bridge") {
    const query = Object.entries(values)
      .filter(([, value]) => String(value || "").trim())
      .map(([key, value]) => `${encodeURIComponent(key)}=${encodeURIComponent(value.trim())}`)
      .join("&");
    return `rss-bridge://${renderedRoute.replace(/^\/+/, "")}${query ? `?${query}` : ""}`;
  }
  return `rsshub://${renderedRoute.replace(/^\/+/, "")}`;
}

export function subscriptionTemplateInputId(key: string) {
  return `inspiration-template-${key.replace(/[^A-Za-z0-9_-]/g, "-")}`;
}
