import { describe, expect, it } from "vitest";

import { md5 } from "./md5";

describe("md5", () => {
  it("creates known lowercase md5 digests", () => {
    expect(md5("")).toBe("d41d8cd98f00b204e9800998ecf8427e");
    expect(md5("Password1!")).toBe("0cef1fb10f60529028a71f58e54ed07b");
    expect(md5("密码Password1!")).toBe("a3a8c6b9432a54a33e478257be0c2b87");
  });
});
