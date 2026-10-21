import { readFileSync } from "node:fs";
import path from "node:path";
import { imageSize } from "image-size";
import { describe, expect, it } from "vitest";

import {
  portalAbilityCards,
  portalHeroCards,
  portalSecurityCards,
  portalToolGroups,
  portalWorkbenchTabs,
} from "./portal-content";

describe("portal published assets", () => {
  it("ships every referenced WebP with the original image dimensions", () => {
    const assets = [
      ...portalHeroCards.flatMap((card) => [card.asset, card.detailAsset]),
      ...portalAbilityCards.map((card) => card.asset),
      ...portalWorkbenchTabs.map((tab) => tab.asset),
      ...portalToolGroups.flatMap((group) =>
        group.cards.map((card) => card.asset).filter((asset): asset is string => Boolean(asset))
      ),
      ...portalSecurityCards.map((card) => card.asset),
    ];
    const finale = readFileSync(path.resolve("src/features/portal/ui/blocks/PortalFinaleSection.vue"), "utf8");
    assets.push(finale.match(/assets\/images\/(portal-assets\/cta\/[^"']+\.webp)/)![0]);

    for (const asset of assets) {
      expect(asset).toMatch(/\.webp$/);
      const relativePath = asset.split("assets/images/")[1]!;
      const published = path.resolve("public", relativePath);
      const sourceSize = imageSize(readFileSync(published.replace(/\.webp$/, ".png")));
      const publishedSize = imageSize(readFileSync(published));
      expect([publishedSize.width, publishedSize.height]).toEqual([sourceSize.width, sourceSize.height]);
    }
  });
});
