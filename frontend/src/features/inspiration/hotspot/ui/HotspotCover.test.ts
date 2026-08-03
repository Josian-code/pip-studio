import { createApp, h, nextTick } from "vue";
import { afterEach, describe, expect, it, vi } from "vitest";

import HotspotCover from "./HotspotCover.vue";

describe("HotspotCover", () => {
  afterEach(() => {
    vi.restoreAllMocks();
    document.body.innerHTML = "";
  });

  it("uses the platform logo when no content cover is available", () => {
    const host = mountCover({
      platformLogoUrl: "assets/images/platform-logos/hacker-news.png",
      platformName: "Hacker News",
      title: "热点标题",
    });

    expect(host.querySelector(".hotspot-cover")?.classList.contains("is-platform-fallback")).toBe(true);
    expect(host.querySelector(".platform-avatar")).toBeNull();
    expect(host.querySelector<HTMLImageElement>(".hotspot-cover__platform-logo")?.getAttribute("src"))
      .toBe("/assets/images/platform-logos/hacker-news.png");
  });

  it("falls back to the platform logo when the content cover fails to load", async () => {
    const host = mountCover({
      coverUrl: "https://img.example.com/missing.png",
      platformLogoUrl: "assets/images/platform-logos/hacker-news.png",
      platformName: "Hacker News",
      title: "热点标题",
    });

    const coverImage = host.querySelector<HTMLImageElement>(".hotspot-cover > img");
    expect(coverImage?.getAttribute("src")).toBe("https://img.example.com/missing.png");
    expect(coverImage?.getAttribute("referrerpolicy")).toBe("no-referrer");
    expect(host.querySelector(".hotspot-cover")?.classList.contains("is-platform-fallback")).toBe(false);
    coverImage?.dispatchEvent(new Event("error"));
    await nextTick();

    expect(host.querySelector(".hotspot-cover")?.classList.contains("is-platform-fallback")).toBe(true);
    expect(host.querySelector(".platform-avatar")).toBeNull();
    expect(host.querySelector<HTMLImageElement>(".hotspot-cover__platform-logo")?.getAttribute("src"))
      .toBe("/assets/images/platform-logos/hacker-news.png");
  });

  it("uses the local default image instead of initials when the platform logo fails", async () => {
    const host = mountCover({
      platformLogoUrl: "assets/images/platform-logos/missing.png",
      platformName: "缺失平台",
      title: "热点标题",
    });

    const platformLogo = host.querySelector<HTMLImageElement>(".hotspot-cover__platform-logo");
    platformLogo?.dispatchEvent(new Event("error"));
    await nextTick();

    expect(host.querySelector(".platform-avatar")).toBeNull();
    expect(host.querySelector<HTMLImageElement>(".hotspot-cover__platform-logo")?.getAttribute("src"))
      .toBe("/assets/images/platform-logos/platform-default.svg");
  });

  it("centers the complete logo and fills the remaining cover with its edge color", async () => {
    const pixels = new Uint8ClampedArray(48 * 48 * 4);
    for (let offset = 0; offset < pixels.length; offset += 4) {
      pixels[offset] = 36;
      pixels[offset + 1] = 132;
      pixels[offset + 2] = 255;
      pixels[offset + 3] = 255;
    }
    vi.spyOn(HTMLCanvasElement.prototype, "getContext").mockReturnValue({
      drawImage: vi.fn(),
      getImageData: vi.fn(() => ({ data: pixels })),
    } as unknown as CanvasRenderingContext2D);

    const host = mountCover({
      platformLogoUrl: "assets/images/platform-logos/blue-platform.png",
      platformName: "蓝色平台",
      title: "热点标题",
    });
    host.querySelector<HTMLImageElement>(".hotspot-cover__platform-logo")
      ?.dispatchEvent(new Event("load"));
    await nextTick();

    expect(host.querySelector<HTMLElement>(".hotspot-cover")?.style.backgroundColor)
      .toBe("rgb(36, 132, 255)");
  });

  it("uses a light neutral background for a transparent black platform logo", async () => {
    const pixels = createTransparentLogoPixels([0, 0, 0]);
    vi.spyOn(HTMLCanvasElement.prototype, "getContext").mockReturnValue({
      drawImage: vi.fn(),
      getImageData: vi.fn(() => ({ data: pixels })),
    } as unknown as CanvasRenderingContext2D);

    const host = mountCover({
      platformLogoUrl: "assets/images/platform-logos/transparent-black.svg",
      platformName: "透明黑色标识平台",
      title: "热点标题",
    });
    host.querySelector<HTMLImageElement>(".hotspot-cover__platform-logo")
      ?.dispatchEvent(new Event("load"));
    await nextTick();

    expect(host.querySelector<HTMLElement>(".hotspot-cover")?.style.backgroundColor)
      .toBe("rgb(242, 244, 247)");
  });

  it("uses a dark neutral background for a transparent white platform logo", async () => {
    const pixels = createTransparentLogoPixels([255, 255, 255]);
    vi.spyOn(HTMLCanvasElement.prototype, "getContext").mockReturnValue({
      drawImage: vi.fn(),
      getImageData: vi.fn(() => ({ data: pixels })),
    } as unknown as CanvasRenderingContext2D);

    const host = mountCover({
      platformLogoUrl: "assets/images/platform-logos/transparent-white.svg",
      platformName: "透明白色标识平台",
      title: "热点标题",
    });
    host.querySelector<HTMLImageElement>(".hotspot-cover__platform-logo")
      ?.dispatchEvent(new Event("load"));
    await nextTick();

    expect(host.querySelector<HTMLElement>(".hotspot-cover")?.style.backgroundColor)
      .toBe("rgb(37, 42, 52)");
  });

  it("uses a same-family light background so a transparent colorful logo stays visible", async () => {
    const pixels = createTransparentLogoPixels([36, 132, 255]);
    vi.spyOn(HTMLCanvasElement.prototype, "getContext").mockReturnValue({
      drawImage: vi.fn(),
      getImageData: vi.fn(() => ({ data: pixels })),
    } as unknown as CanvasRenderingContext2D);

    const host = mountCover({
      platformLogoUrl: "assets/images/platform-logos/transparent-blue.svg",
      platformName: "透明彩色标识平台",
      title: "热点标题",
    });
    host.querySelector<HTMLImageElement>(".hotspot-cover__platform-logo")
      ?.dispatchEvent(new Event("load"));
    await nextTick();

    expect(host.querySelector<HTMLElement>(".hotspot-cover")?.style.backgroundColor)
      .toBe("rgb(220, 235, 255)");
  });

  it("keeps the transparent HotUKDeals flame visible against its fallback cover", async () => {
    const pixels = createTransparentLogoPixels([251, 76, 1]);
    vi.spyOn(HTMLCanvasElement.prototype, "getContext").mockReturnValue({
      drawImage: vi.fn(),
      getImageData: vi.fn(() => ({ data: pixels })),
    } as unknown as CanvasRenderingContext2D);

    const host = mountCover({
      platformLogoUrl: "assets/images/platform-logos/catalog/hotukdeals-logo.svg",
      platformName: "HotUKDeals",
      title: "Forza Horizon 6",
    });
    host.querySelector<HTMLImageElement>(".hotspot-cover__platform-logo")
      ?.dispatchEvent(new Event("load"));
    await nextTick();

    expect(host.querySelector<HTMLImageElement>(".hotspot-cover__platform-logo")).not.toBeNull();
    expect(host.querySelector<HTMLElement>(".hotspot-cover")?.style.backgroundColor)
      .toBe("rgb(254, 226, 214)");
  });

  it("keeps a wide transparent wordmark visible on a neutral background", async () => {
    const pixels = createTransparentLogoPixels([45, 64, 155]);
    vi.spyOn(HTMLCanvasElement.prototype, "getContext").mockReturnValue({
      drawImage: vi.fn(),
      getImageData: vi.fn(() => ({ data: pixels })),
    } as unknown as CanvasRenderingContext2D);

    const host = mountCover({
      platformLogoUrl: "assets/images/platform-logos/wabei.png",
      platformName: "挖贝网",
      title: "热点标题",
    });
    const platformLogo = host.querySelector<HTMLImageElement>(".hotspot-cover__platform-logo");
    Object.defineProperties(platformLogo, {
      naturalWidth: { configurable: true, value: 897 },
      naturalHeight: { configurable: true, value: 266 },
    });
    platformLogo?.dispatchEvent(new Event("load"));
    await nextTick();

    expect(host.querySelector(".hotspot-cover__platform-logo-stage")?.classList.contains("is-wide"))
      .toBe(true);
    expect(host.querySelector<HTMLElement>(".hotspot-cover")?.style.backgroundColor)
      .toBe("rgb(242, 244, 247)");
  });
});

function mountCover(props: InstanceType<typeof HotspotCover>["$props"]) {
  const host = document.createElement("div");
  const app = createApp({
    render: () => h(HotspotCover, props),
  });
  document.body.appendChild(host);
  app.mount(host);
  return host;
}

function createTransparentLogoPixels(
  color: readonly [red: number, green: number, blue: number]
) {
  const pixels = new Uint8ClampedArray(48 * 48 * 4);
  for (let y = 12; y < 36; y += 1) {
    for (let x = 12; x < 36; x += 1) {
      const offset = (y * 48 + x) * 4;
      pixels[offset] = color[0];
      pixels[offset + 1] = color[1];
      pixels[offset + 2] = color[2];
      pixels[offset + 3] = 255;
    }
  }
  return pixels;
}
