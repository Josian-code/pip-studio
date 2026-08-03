import assert from "node:assert/strict";
import fs from "node:fs";
import path from "node:path";
import test from "node:test";
import { fileURLToPath } from "node:url";

import {
  INSPIRATION_TYPES,
  classifyRecommendedInspirationType,
} from "./hotspot-inspiration-type-classifier.mjs";

const rootDir = path.resolve(path.dirname(fileURLToPath(import.meta.url)), "..");

function classify(platformKey, channel = {}) {
  return classifyRecommendedInspirationType({
    f_channel_key: "test-channel",
    f_channel_name: "Test channel",
    f_subscription_enabled: true,
    f_meta_json: {},
    f_config_json: {},
    ...channel,
  }, {
    f_platform_key: platformKey,
    f_meta_json: {},
  }).type;
}

test("classifies social, image, video and audio platforms by entry shape", () => {
  assert.equal(classify("twitter"), "social");
  assert.equal(classify("youtube"), "video");
  assert.equal(classify("xiaoyuzhou"), "audio");
  assert.equal(classify("flickr"), "image");
});

test("does not rewrite hotlist-only channel presentation types", () => {
  assert.equal(classifyRecommendedInspirationType({
    f_channel_key: "hotlist-only",
    f_channel_name: "音乐榜",
    f_subscription_enabled: false,
    f_recommended_inspiration_type: "audio",
    f_meta_json: {},
    f_config_json: {},
  }, {
    f_platform_key: "example",
  }).type, "audio");
  assert.equal(classifyRecommendedInspirationType({
    f_channel_key: "hotlist-only-video",
    f_channel_name: "热搜",
    f_subscription_enabled: false,
    f_meta_json: {
      sourceClassification: { categoryKeys: ["video"] },
    },
    f_config_json: {},
  }, {
    f_platform_key: "bilibili",
  }).type, "video");
});

test("corrects known video hotlists that were imported as articles", () => {
  for (const channelKey of [
    "catalog-hot-autohome-video-ranking-466a1d3b40c6",
    "iqiyi-hot-ranklist",
    "qqvideo-hot-search",
  ]) {
    assert.equal(classifyRecommendedInspirationType({
      f_channel_key: channelKey,
      f_channel_name: "视频热榜",
      f_subscription_enabled: false,
      f_recommended_inspiration_type: "article",
      f_meta_json: {},
      f_config_json: {},
    }, {
      f_platform_key: "example",
    }).type, "video");
  }
});

test("classifies mixed platforms by route instead of one platform-wide type", () => {
  assert.equal(classify("bilibili", {
    f_config_json: { route: "/bilibili/user/video/:uid" },
    f_channel_name: "UP 主投稿",
  }), "video");
  assert.equal(classify("bilibili", {
    f_config_json: { route: "/bilibili/user/dynamic/:uid" },
    f_channel_name: "UP 主动态",
  }), "social");
  assert.equal(classify("bilibili", {
    f_config_json: { route: "/bilibili/user/article/:uid" },
    f_channel_name: "UP 主专栏",
  }), "article");
  assert.equal(classify("bilibili", {
    f_config_json: { route: "/bilibili/audio/:id" },
    f_channel_name: "歌单",
  }), "audio");
  assert.equal(classify("youtube", {
    f_config_json: { route: "/youtube/community/:handle" },
  }), "social");
  assert.equal(classify("pixiv", {
    f_config_json: { route: "/pixiv/novel/series/:id" },
  }), "article");
  assert.equal(classify("pixiv", {
    f_config_json: { route: "/pixiv/ranking/:mode" },
  }), "image");
});

test("does not classify forums or topical feeds as social or media by platform topic", () => {
  assert.equal(classify("v2ex", {
    f_source_url: "https://www.v2ex.com/index.xml",
    f_channel_name: "V2EX",
  }), "article");
  assert.equal(classify("xclient-info", {
    f_source_url: "https://xclient.info/feed",
    f_channel_name: "精品 MAC 应用分享",
    f_meta_json: { sourceClassification: { categoryKeys: ["music"] } },
  }), "article");
  assert.equal(classify("douban", {
    f_source_url: "https://www.douban.com/feed/review/movie",
    f_channel_name: "豆瓣影评",
  }), "article");
  assert.equal(classify("autocarindia-com", {
    f_source_url: "https://autocarindia.com/rss/bike-reviews",
    f_channel_name: "Autocar India - All Bike Reviews",
    f_meta_json: { sourceClassification: { confidence: "medium", categoryKeys: ["podcast"] } },
  }), "article");
  assert.equal(classify("1point3acres", {
    f_config_json: { route: "/1point3acres/user/:id/threads" },
    f_channel_name: "用户主题帖",
    f_meta_json: { routeCategories: ["bbs"] },
  }), "article");
  assert.equal(classify("wallstreetcn", {
    f_config_json: { route: "/wallstreetcn/live" },
    f_channel_name: "实时快讯",
  }), "article");
  assert.equal(classify("themoviedb", {
    f_config_json: { route: "/themoviedb/tv/:id/seasons/:season/episodes" },
    f_channel_name: "TV Show Episodes",
  }), "article");
  assert.equal(classify("amazonaws-com", {
    f_source_url: "https://prod-qt-images.s3.amazonaws.com/production/sunstar/feed.xml",
    f_channel_name: "SunStar",
  }), "article");
  assert.equal(classify("mittrchina", {
    f_config_json: { route: "/mittrchina/hot" },
    f_channel_name: "MIT 科技评论 - 本周热榜",
  }), "article");
  assert.equal(classify("ifi-audio", {
    f_config_json: { route: "/ifi-audio/download/:type/:id" },
    f_channel_name: "Download Hub",
  }), "article");
});

test("uses channel content evidence for mixed Typlog and NetEase channels", () => {
  assert.equal(classify("typlog", {
    f_source_url: "https://byebyephotography.typlog.io/feed/audio.xml",
    f_channel_name: "告别摄影",
    f_meta_json: { sourceClassification: { categoryKeys: ["photo"] } },
  }), "image");
  assert.equal(classify("typlog", {
    f_source_url: "https://oneatatime.typlog.io/feed/audio.xml",
    f_channel_name: "一人有一个",
    f_meta_json: { sourceClassification: { categoryKeys: ["podcast"] } },
  }), "audio");
  assert.equal(classify("163", {
    f_config_json: { route: "/163/music/user/playrecords/:uid" },
    f_channel_name: "用户听歌排行",
  }), "audio");
  assert.equal(classify("163", {
    f_config_json: { route: "/163/music/user/events/:id" },
    f_channel_name: "用户动态",
  }), "social");
});

test("classifies mixed catalog platforms by the selected route", () => {
  assert.equal(classify("cntv", {
    f_config_json: { route: "/cntv/:column" },
  }), "video");
  assert.equal(classify("nicovideo", {
    f_config_json: { route: "/nicovideo/mylist/:id" },
  }), "video");
  assert.equal(classify("ganjingworld", {
    f_config_json: { route: "/ganjingworld/channel/articles/:id" },
  }), "article");
  assert.equal(classify("ganjingworld", {
    f_config_json: { route: "/ganjingworld/channel/posts/:id" },
  }), "social");
  assert.equal(classify("ganjingworld", {
    f_config_json: { route: "/ganjingworld/channel/shorts/:id" },
  }), "video");
  assert.equal(classify("linkedin", {
    f_config_json: { route: "/linkedin/company/:id/posts" },
  }), "social");
  assert.equal(classify("linkedin", {
    f_config_json: { route: "/linkedin/jobs/:keywords" },
  }), "article");
  assert.equal(classify("qq", {
    f_config_json: { route: "/qq/kg/:userId" },
  }), "audio");
  assert.equal(classify("qq", {
    f_config_json: { route: "/qq/kg/reply/:playId" },
  }), "social");
  assert.equal(classify("otobanana", {
    f_config_json: { route: "/otobanana/user/:id/cast" },
  }), "audio");
  assert.equal(classify("otobanana", {
    f_config_json: { route: "/otobanana/user/:id" },
  }), "social");
  assert.equal(classify("bbc", {
    f_source_url: "https://podcasts.files.bbci.co.uk/p002w557.rss",
  }), "audio");
  assert.equal(classify("bbc", {
    f_source_url: "https://feeds.bbci.co.uk/news/rss.xml",
  }), "article");
  assert.equal(classify("xueqiu", {
    f_config_json: { route: "/xueqiu/timeline/:group" },
  }), "social");
  assert.equal(classify("xueqiu", {
    f_config_json: { route: "/xueqiu/stock_info/:id/news" },
  }), "article");
  assert.equal(classify("sdo", {
    f_config_json: { route: "/sdo/ff14risingstones/timeline" },
  }), "social");
  assert.equal(classify("sdo", {
    f_config_json: { route: "/sdo/ff14risingstones/posts/:id" },
  }), "article");
  assert.equal(classify("pingwest", {
    f_config_json: { route: "/pingwest/status" },
  }), "article");
});

test("classifies every subscribable canonical channel into a supported type", () => {
  const catalog = JSON.parse(fs.readFileSync(path.join(
    rootDir,
    "docs/product-planning/data/hotspot-reference-coverage/canonical-channel-catalog.json",
  ), "utf8"));
  const platforms = new Map(catalog.platforms.map((platform) => [String(platform.f_id), platform]));
  const invalid = catalog.channels
    .filter((channel) => channel.f_subscription_enabled)
    .map((channel) => ({
      channel,
      classified: classifyRecommendedInspirationType(
        channel,
        platforms.get(String(channel.f_platform_id)),
      ),
    }))
    .filter(({ classified }) => !INSPIRATION_TYPES.has(classified.type));
  assert.deepEqual(invalid, []);
});
