package com.pip.studio.module.account.service;

import com.pip.studio.common.enums.PlatformFieldSourceEnum;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.account.model.dto.PlatformRuleSpecDTO;

import java.util.List;

/** 只在离线测试使用的合成规则，不代表微信或任何真实平台已验收。 */
final class PlatformRuleTestFixtures {
    private PlatformRuleTestFixtures() {}

    static PlatformRuleSpecDTO rule(String schema) {
        return new PlatformRuleSpecDTO(1, "fixture.draft", 1, 2, "fixture.connection",
                List.of("draft.write"), JsonPayloads.parseJson(schema),
                List.of(
                        new PlatformRuleSpecDTO.FieldDTO("title", "标题", PlatformFieldSourceEnum.CONTENT, false),
                        new PlatformRuleSpecDTO.FieldDTO("hasCover", "使用封面", PlatformFieldSourceEnum.USER, false),
                        new PlatformRuleSpecDTO.FieldDTO("cover", "封面", PlatformFieldSourceEnum.MATERIAL, false)),
                List.of(new PlatformRuleSpecDTO.MediaRuleDTO("cover", List.of("image/png"), 0, 1, null,
                        null, null, null, null)),
                "fixture.plain", 1);
    }

    static PlatformRuleSpecDTO rule() {
        return rule("""
                {
                  "type": "object",
                  "properties": {
                    "title": {"type":"string", "minLength":1, "maxLength":64},
                    "hasCover": {"type":"boolean"},
                    "cover": {"type":"string", "minLength":1}
                  },
                  "required":["title","hasCover"],
                  "additionalProperties":false,
                  "if":{"properties":{"hasCover":{"const":true}},"required":["hasCover"]},
                  "then":{"required":["cover"]}
                }
                """);
    }
}
