import { apiGet, apiPostForm, apiPostJson } from "@/shared/api/request";

export type Period = "week" | "month" | "first" | "total";
export type ViewKind = "read" | "watch" | "play";
export type Metric = "views" | "likes" | "comments" | "shares" | "favorites";
export type Values = Record<Metric, number | null>;
export type Sort = "published" | Metric;
export interface Filters {
  accountId: string;
  endDate: string;
  period: Period;
  keyword: string;
  sort: Sort;
  newOnly: boolean;
  page: number;
  size: number;
}
export interface Consumption {
  kind: ViewKind;
  value: number | null;
  posts: number;
  covered: number;
}
export interface Account {
  consumption: Consumption[];
  fansDate: string | null;
  accountId: string;
  identityVersion: number;
  name: string;
  platformKey: string;
  platformName: string;
  viewKind: ViewKind | null;
  posts: number;
  newPosts: number;
  lastDate: string | null;
  followers: number | null;
  values: Values;
  coverage: Values;
}
export interface Classification {
  contentType: string | null;
  category: string | null;
}
export interface Post extends Classification {
  postId: string;
  accountId: string;
  version: string;
  title: string;
  externalId: string | null;
  originalUrl: string | null;
  viewKind: ViewKind;
  publishedOn: string;
  observedOn: string | null;
  baseOn: string | null;
  endOn: string;
  baseSourceId: string | null;
  endSourceId: string | null;
  sourceId: string | null;
  sourceType: string | null;
  values: Values;
  latest: Values;
}
export interface Work {
  groupId: string;
  contentItemId: string | null;
  title: string;
  publishedOn: string;
  posts: number;
  values: Values;
  coverage: Values;
  noteId: string | null;
  note: string | null;
  versions: Post[];
}
export interface Review {
  noteId: string;
  text: string;
  createdAt: string;
  period: Period;
  endDate: string;
  values: Values;
}
export interface FollowerPoint {
  date: string;
  followers: number | null;
  sourceId: string | null;
}
export interface Point extends Classification {
  publishedOn: string;
  title: string;
  date: string;
  values: Values;
  sourceId: string;
  sourceType: string;
}
export interface Batch {
  sourceId: string;
  accountId: string;
  sourceType: string;
  count: number;
  status: string;
  createdAt: string;
}
export interface Page<T> {
  records: T[];
  totalCount: number;
}
export interface Overview {
  endDate: string;
  accounts: Account[];
  works: Page<Work>;
  writable: boolean;
}
export interface Preview {
  token: string | null;
  accepted: number;
  duplicate: number;
  invalid: number;
  ignored: string[];
  rows: Array<{
    number: number;
    title: string | null;
    date: string | null;
    contentType: string | null;
    category: string | null;
    action: "create" | "duplicate" | "update" | "error";
    message: string;
    viewKind: ViewKind | null;
    values: Values | null;
    followers: number | null;
  }>;
}
export interface ImportTask {
  jobId: string;
  status: string;
  message: string;
}
export interface Entry extends Values, Classification {
  publishAttemptId: string | null;
  accountId: string;
  identityVersion: number;
  observedOn: string;
  publishedOn: string | null;
  title: string | null;
  externalId: string | null;
  originalUrl: string | null;
  viewKind: ViewKind | null;
  followers: number | null;
  expectedSourceId: string | null;
  groupId: string | null;
}
export interface WriteResult {
  sourceId: string | null;
  groupId: string | null;
  count: number;
}

export interface BoardFilter {
  platformKey: string;
  accountId: string;
  endDate: string;
  days: number;
}
export interface PublicationDay {
  date: string;
  posts: number;
  groups: number;
}
export interface Distribution {
  key: string;
  posts: number;
}
export interface Board extends Omit<Overview, "works"> {
  startDate: string | null;
  posts: number;
  groups: number;
  daily: PublicationDay[];
  receipts: { receivedOn: string; status: string; targets: number }[];
  formats: Distribution[];
  categories: Distribution[];
}
export interface Publication extends Pick<
  Post,
  "accountId" | "postId" | "title" | "viewKind" | "publishedOn" | "observedOn" | "values"
> {
  category: string;
  contentType: string;
  groupId: string;
}
export interface Drill {
  publishedFrom?: string;
  publishedTo?: string;
  platformKey?: string;
  accountId?: string;
  category?: string;
  contentType?: string;
}
const root = "/operation/analytics/";

export const analyticsApi = {
  board: (workspaceId: string, filters: BoardFilter, signal: AbortSignal) =>
    apiGet<Board>(root + "board", { query: { workspaceId, ...filters }, signal }),
  publications: (workspaceId: string, endDate: string, filters: Drill, page: number, signal: AbortSignal) =>
    apiGet<Page<Publication>>(root + "publications", { query: { workspaceId, endDate, ...filters, page }, signal }),
  overview: (workspaceId: string, filters: Partial<Filters>, signal?: AbortSignal) =>
    apiGet<Overview>(root + "works", { query: { workspaceId, ...filters }, signal }),
  detail: (workspaceId: string, groupId: string, period: Period, endDate: string) =>
    apiGet<Work>(root + "detail", { query: { workspaceId, groupId, period, endDate } }),
  history: (workspaceId: string, postId: string, endDate: string, page: number) =>
    apiGet<Point[]>(root + "history", { query: { workspaceId, postId, endDate, page } }),
  reviews: (workspaceId: string, postId: string, page: number, signal: AbortSignal) =>
    apiGet<Review[]>(root + "reviews", { query: { workspaceId, postId, page }, signal }),
  followers: (workspaceId: string, accountId: string, observedOn: string, signal: AbortSignal) =>
    apiGet<FollowerPoint>(root + "followers", { query: { workspaceId, accountId, observedOn }, signal }),
  batches: (workspaceId: string, accountId: string, page: number) =>
    apiGet<Page<Batch>>(root + "batches", { query: { workspaceId, accountId, page } }),
  record: (workspaceId: string, row: Entry) => apiPostJson<WriteResult>(root + "record", { workspaceId, ...row }),
  undo: (workspaceId: string, sourceId: string) => apiPostJson<WriteResult>(root + "undo", { workspaceId, sourceId }),
  note: (workspaceId: string, work: Work, period: Period, endDate: string, text: string) =>
    apiPostJson<WriteResult>(root + "note", {
      workspaceId,
      groupId: work.groupId,
      previousNoteId: work.noteId,
      endDate,
      period,
      text,
    }),
  link: (workspaceId: string, post: Post, groupId: string | null) =>
    apiPostJson<WriteResult>(root + "link", { workspaceId, postId: post.postId, version: post.version, groupId }),
  preview(workspaceId: string, account: Account, observedOn: string, file: File, signal: AbortSignal) {
    const form = new FormData();
    form.set("workspaceId", workspaceId);
    form.set("accountId", account.accountId);
    form.set("identityVersion", String(account.identityVersion));
    form.set("observedOn", observedOn);
    form.set("file", file);
    return apiPostForm<Preview>(root + "import/preview", form, { signal, timeoutMs: 90000 });
  },
  confirm: (workspaceId: string, accountId: string, token: string) =>
    apiPostJson<ImportTask>(root + "import/confirm", { workspaceId, accountId, token }),
  status: (workspaceId: string, jobId: string) =>
    apiGet<ImportTask>(root + "import/status", { query: { workspaceId, jobId } }),
};
