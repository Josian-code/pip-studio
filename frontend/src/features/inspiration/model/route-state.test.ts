import { describe, expect, it } from "vitest";

import {
  inspirationDiscoverPath,
  inspirationMenuPath,
  inspirationPath,
  normalizeInspirationRoute,
  routeTypeForSubscription,
  subscriptionTypeForRoute,
} from "./route-state";

describe("inspiration route state", () => {
  it("defaults to the public hotlist workspace", () => {
    expect(normalizeInspirationRoute({})).toEqual({
      channelId: undefined,
      itemId: undefined,
      platformId: undefined,
      type: "hotlist",
      view: "hotlist",
    });
  });

  it("supports article subscriptions", () => {
    expect(normalizeInspirationRoute({ type: "article" })).toMatchObject({
      type: "article",
      view: "subscription",
    });
  });

  it("keeps the hotlist type selected while carrying the subscription layout type", () => {
    expect(
      normalizeInspirationRoute({
        channelId: "901",
        subscriptionType: "video",
        type: "hotlist",
        view: "subscription",
      })
    ).toMatchObject({
      channelId: "901",
      subscriptionType: "video",
      type: "hotlist",
      view: "subscription",
    });
    expect(
      inspirationMenuPath("hotlist", {
        channelId: 901,
        subscriptionType: "video",
        view: "subscription",
      })
    ).toBe("/ideas?type=hotlist&view=subscription&channelId=901&subscriptionType=video");
  });

  it("builds ID-based hotlist and subscription routes", () => {
    expect(inspirationPath("video", "subscription", 901)).toEqual({
      path: "/ideas",
      query: {
        channelId: "901",
        type: "video",
        view: "subscription",
      },
    });
    expect(subscriptionTypeForRoute("hotlist")).toBe("");
    expect(subscriptionTypeForRoute("article")).toBe("article");
    expect(routeTypeForSubscription("article")).toBe("article");
    expect(
      inspirationMenuPath("hotlist", {
        platformId: 301,
        view: "hotlist",
      })
    ).toBe("/ideas?type=hotlist&platformId=301");
  });

  it("keeps platform, channel and reading item IDs in route state", () => {
    expect(inspirationPath("video", "subscription", 901, 5001, 301)).toEqual({
      path: "/ideas",
      query: {
        channelId: "901",
        itemId: "5001",
        platformId: "301",
        type: "video",
        view: "subscription",
      },
    });
  });

  it("restores discovery mode, type, platform and search keyword", () => {
    expect(
      normalizeInspirationRoute(
        {
          keyword: "B站",
          mode: "platform",
          platformId: "301",
          subscriptionTypeKey: "multimedia",
          type: "video",
        },
        "/ideas/discover"
      )
    ).toEqual({
      channelId: undefined,
      discoverMode: "platform",
      keyword: "B站",
      platformId: "301",
      subscriptionTypeKey: "multimedia",
      type: "video",
      view: "discover",
    });
    expect(
      inspirationDiscoverPath("video", {
        mode: "category",
        subscriptionTypeKey: "multimedia",
      })
    ).toEqual({
      path: "/ideas/discover",
      query: {
        mode: "category",
        subscriptionTypeKey: "multimedia",
        type: "video",
      },
    });

    expect(
      normalizeInspirationRoute(
        {
          allChannels: "true",
          mode: "platform",
          originKeyword: "X",
          platformId: "301",
          type: "image",
        },
        "/ideas/discover"
      )
    ).toEqual({
      allChannels: true,
      channelId: undefined,
      discoverMode: "platform",
      keyword: undefined,
      originKeyword: "X",
      platformId: "301",
      subscriptionTypeKey: undefined,
      type: "image",
      view: "discover",
    });
    expect(
      inspirationDiscoverPath("image", {
        allChannels: true,
        mode: "platform",
        originKeyword: "X",
        platformId: 301,
      })
    ).toEqual({
      path: "/ideas/discover",
      query: {
        allChannels: "true",
        mode: "platform",
        originKeyword: "X",
        platformId: "301",
        type: "image",
      },
    });
  });
});
