package com.pip.studio.module.publish.service.fixture;

import com.pip.studio.common.enums.CreationContentTypeEnum;
import com.pip.studio.common.enums.PlatformDeliveryActionEnum;
import com.pip.studio.common.enums.PlatformDeliveryModeEnum;
import com.pip.studio.common.enums.PlatformEvidenceTypeEnum;
import com.pip.studio.common.enums.PlatformFieldSourceEnum;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.account.model.dto.PlatformConfigManifestDTO;
import com.pip.studio.module.account.model.dto.PlatformRuleSpecDTO;
import com.pip.studio.module.account.service.PlatformConfigPackageCodec;

import java.util.List;

/** 无授权凭据、无自动文案代填的测试客户端交接场景。 */
public final class TestHandoffConfigPackage {
    private TestHandoffConfigPackage() {
    }

    /** 导入只建草稿，不能由配置包赋予平台公开发布资格。 */
    public static String create(PlatformConfigPackageCodec codec) {
        var rule = new PlatformRuleSpecDTO(1, "test_handoff_adapter", 1, 1, "test_handoff_manual",
                List.of(), JsonPayloads.parseJson("""
                {
                  "type":"object",
                  "properties":{"handoffNote":{"type":"string","maxLength":200}},
                  "additionalProperties":false
                }
                """),
                List.of(new PlatformRuleSpecDTO.FieldDTO("handoffNote", "用户自用备注",
                        PlatformFieldSourceEnum.USER, false)),
                List.of(new PlatformRuleSpecDTO.MediaRuleDTO("images", List.of("image/png"), 1, 3,
                        2_097_152L, 320, 2048, 320, 2048)), "test_handoff", 1);
        var scene = new PlatformConfigManifestDTO.SceneDTO("test_handoff.image_handoff", "图片客户端交接",
                CreationContentTypeEnum.IMAGE, "imageGallery", PlatformDeliveryModeEnum.CLIENT_HANDOFF,
                PlatformDeliveryActionEnum.HANDOFF, rule,
                List.of(new PlatformConfigManifestDTO.ReferenceDTO(PlatformEvidenceTypeEnum.SOURCE_CODE,
                        "src/test/java/com/pip/studio/module/publish/service/fixture/TestHandoffProtocolConfiguration.java")));
        return codec.encode(codec.create(new PlatformConfigManifestDTO(
                PlatformConfigPackageCodec.FORMAT_VERSION, "test_handoff", "Test Handoff", List.of(scene))));
    }
}
