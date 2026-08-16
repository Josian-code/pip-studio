import { describe, expect, it } from "vitest";

import { inspirationAdminRoutes } from "./inspiration-console.route";

describe("inspiration admin routes", () => {
  it("keeps old C-side admin links as an admin-only bridge to Vben", () => {
    const bridge = inspirationAdminRoutes[0];

    expect(inspirationAdminRoutes).toHaveLength(1);
    expect(bridge?.path).toBe("/admin/inspiration/news/:pathMatch(.*)*");
    expect(bridge?.name).toBe("InspirationNewsAdminRedirect");
    expect(bridge?.children).toBeUndefined();
    expect(bridge?.meta).toMatchObject({ requiresAdmin: true });
  });
});
