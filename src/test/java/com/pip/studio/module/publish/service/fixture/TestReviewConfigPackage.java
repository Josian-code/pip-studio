package com.pip.studio.module.publish.service.fixture;

import com.pip.studio.common.enums.CreationContentTypeEnum;
import com.pip.studio.common.enums.PlatformDeliveryActionEnum;
import com.pip.studio.common.enums.PlatformDeliveryModeEnum;
import com.pip.studio.common.enums.PlatformEvidenceTypeEnum;
import com.pip.studio.common.enums.PlatformFieldSourceEnum;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.account.model.dto.PlatformConfigManifestDTO;
import com.pip.studio.module.account.model.dto.PlatformRuleSpecDTO;
import com.pip.studio.module.account.model.dto.PlatformProtocolBindingSpecDTO;
import com.pip.studio.module.external.publish.testreview.client.TestReviewProtocolClient;
import com.pip.studio.module.account.service.PlatformConfigPackageCodec;

import java.util.List;

/** 测试审核协议的图片组配置；导入后仍需独立资格和规则治理。 */
public final class TestReviewConfigPackage {
    private TestReviewConfigPackage() {
    }

    /** 生成合法的独立投稿配置封套，不创建正式账号或已核实回执。 */
    public static String create(PlatformConfigPackageCodec codec) {
        return create(codec, OwnerFlowEnvironment.REVIEW_ENDPOINT_PROFILE);
    }

    /** 指定无秘密的受控端点引用，不接受HTTP地址。 */
    public static String create(PlatformConfigPackageCodec codec, String endpointProfile) {
        var rule = new PlatformRuleSpecDTO(2, "test_review_adapter", 1, 1, "test_review_secret",
                List.of("post.write"), JsonPayloads.parseJson("""
                {
                  "type":"object",
                  "properties":{
                    "title":{"type":"string","minLength":1,"maxLength":48},
                    "content":{"type":"string","maxLength":300},
                    "category":{"type":"string","enum":["tech","culture"]}
                  },
                  "required":["title","content","category"],
                  "additionalProperties":false
                }
                """),
                List.of(
                        new PlatformRuleSpecDTO.FieldDTO("title", "标题", PlatformFieldSourceEnum.CONTENT, false),
                        new PlatformRuleSpecDTO.FieldDTO("content", "配文", PlatformFieldSourceEnum.CONTENT, false),
                        new PlatformRuleSpecDTO.FieldDTO("category", "分类", PlatformFieldSourceEnum.USER, false)),
                List.of(new PlatformRuleSpecDTO.MediaRuleDTO("images", List.of("image/png"), 1, 3,
                        2_097_152L, 320, 2048, 320, 2048)),
                "test_review", 1, new PlatformProtocolBindingSpecDTO(1, TestReviewProtocolClient.PROTOCOL_KEY,
                        TestReviewProtocolClient.CONTRACT_VERSION, endpointProfile));
        var scene = new PlatformConfigManifestDTO.SceneDTO("test_review.image_submit", "图集投稿",
                CreationContentTypeEnum.IMAGE, "imageGallery", PlatformDeliveryModeEnum.SERVER_API,
                PlatformDeliveryActionEnum.SUBMIT, rule,
                List.of(new PlatformConfigManifestDTO.ReferenceDTO(PlatformEvidenceTypeEnum.SOURCE_CODE,
                        "src/test/java/com/pip/studio/module/publish/service/fixture/TestReviewProtocolConfiguration.java")));
        return codec.encode(codec.create(new PlatformConfigManifestDTO(
                PlatformConfigPackageCodec.FORMAT_VERSION, "test_review", "Test Review", List.of(scene))));
    }
}
