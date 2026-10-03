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
import com.pip.studio.module.account.service.PlatformConfigPackageCodec;
import com.pip.studio.module.external.publish.testecho.client.TestEchoProtocolClient;

import java.util.List;

/** 同协议独立平台的可导入合成配置；不含验证结论、租户账号或生产规则。 */
public final class TestEchoConfigPackages {
    private static final String ADAPTER = "test_echo_adapter";
    private static final String STRATEGY = "test_echo_secret";
    private static final String STYLE = "test_clean";
    private static final String REFERENCE =
            "src/test/java/com/pip/studio/module/publish/service/fixture/TestEchoProtocolConfiguration.java";

    private TestEchoConfigPackages() {
    }

    /** 使用正式配置包编解码器生成规范摘要，不写入目录或激活规则。 */
    public static String alpha(PlatformConfigPackageCodec codec) {
        return alpha(codec, "test_echo_alpha", "test_echo_endpoint");
    }

    /** 平台键在编译后由测试数据指定，不修改协议或发布核心代码。 */
    public static String alpha(PlatformConfigPackageCodec codec, String platformKey, String endpointProfileKey) {
        return packageJson(codec, platformKey, "Echo Alpha", endpointProfileKey, """
                {
                  "type":"object",
                  "properties":{
                    "title":{"type":"string","minLength":1,"maxLength":72},
                    "content":{"type":"string","minLength":1},
                    "digest":{"type":"string","maxLength":160},
                    "author":{"type":"string","maxLength":40}
                  },
                  "required":["title","content"],
                  "additionalProperties":false
                }
                """, List.of(
                media("cover", List.of("image/jpeg", "image/png"), 0, 1, 3_145_728L, null, 2048),
                media("inlineImages", List.of("image/jpeg", "image/png"), 0, 8, 3_145_728L, null, 2048)));
    }

    /** 与 Alpha 不同的字典、必填作者与图片规格；仍无第二份协议代码。 */
    public static String beta(PlatformConfigPackageCodec codec) {
        return beta(codec, "test_echo_beta", "test_echo_endpoint");
    }

    /** 与 Alpha 共用已部署协议，但字段、图片约束和新平台身份由独立配置包提供。 */
    public static String beta(PlatformConfigPackageCodec codec, String platformKey, String endpointProfileKey) {
        return packageJson(codec, platformKey, "Echo Beta", endpointProfileKey, """
                {
                  "type":"object",
                  "properties":{
                    "title":{"type":"string","minLength":1,"maxLength":32},
                    "content":{"type":"string","minLength":1},
                    "digest":{"type":"string","maxLength":80},
                    "author":{"type":"string","enum":["editor","guest"]}
                  },
                  "required":["title","content","author"],
                  "additionalProperties":false
                }
                """, List.of(
                media("cover", List.of("image/png"), 1, 1, 1_048_576L, 320, 1080),
                media("inlineImages", List.of("image/png"), 0, 2, 1_048_576L, 320, 1080)));
    }

    /** 专用升级资产允许已实现的v1/v2；原Alpha/Beta的精确1/1规则保持不变。 */
    static String upgradeCompatibleBeta(PlatformConfigPackageCodec codec, String platformKey, String endpointProfileKey) {
        var original = codec.read(beta(codec, platformKey, endpointProfileKey)).manifest();
        var scene = original.scenes().getFirst();
        var spec = scene.rule();
        var compatible = new PlatformRuleSpecDTO(spec.schemaVersion(), spec.adapterKey(), 1, 2,
                spec.connectionStrategyKey(), spec.requiredScopes(), spec.fieldsSchema(), spec.fields(), spec.mediaRules(),
                spec.stylePolicyKey(), spec.stylePolicyVersion(), spec.protocolBinding());
        var updated = new PlatformConfigManifestDTO.SceneDTO(scene.sceneKey(), scene.name(), scene.contentType(),
                scene.presentationSubtype(), scene.deliveryMode(), scene.deliveryAction(), compatible, scene.references());
        return codec.encode(codec.create(new PlatformConfigManifestDTO(original.formatVersion(), original.platformKey(),
                original.name(), List.of(updated))));
    }

    private static String packageJson(PlatformConfigPackageCodec codec, String platformKey, String name, String endpointProfileKey,
            String fieldsSchema, List<PlatformRuleSpecDTO.MediaRuleDTO> mediaRules) {
        var spec = new PlatformRuleSpecDTO(2, ADAPTER, 1, 1, STRATEGY, List.of("draft.write"),
                JsonPayloads.parseJson(fieldsSchema),
                List.of(
                        new PlatformRuleSpecDTO.FieldDTO("title", "标题", PlatformFieldSourceEnum.CONTENT, false),
                        new PlatformRuleSpecDTO.FieldDTO("content", "正文", PlatformFieldSourceEnum.CONTENT, false),
                        new PlatformRuleSpecDTO.FieldDTO("digest", "摘要", PlatformFieldSourceEnum.USER, false),
                        new PlatformRuleSpecDTO.FieldDTO("author", "作者身份", PlatformFieldSourceEnum.USER, false)),
                mediaRules, STYLE, 1, new PlatformProtocolBindingSpecDTO(1,
                        TestEchoProtocolClient.PROTOCOL_KEY, TestEchoProtocolClient.CONTRACT_VERSION, endpointProfileKey));
        var scene = new PlatformConfigManifestDTO.SceneDTO(platformKey + ".article_draft", "图文草稿",
                CreationContentTypeEnum.ARTICLE, "richArticle", PlatformDeliveryModeEnum.SERVER_API,
                PlatformDeliveryActionEnum.SAVE_DRAFT, spec,
                List.of(new PlatformConfigManifestDTO.ReferenceDTO(
                        PlatformEvidenceTypeEnum.SOURCE_CODE, REFERENCE)));
        return codec.encode(codec.create(new PlatformConfigManifestDTO(
                PlatformConfigPackageCodec.PROTOCOL_FORMAT_VERSION, platformKey, name, List.of(scene))));
    }

    private static PlatformRuleSpecDTO.MediaRuleDTO media(String role, List<String> mimes,
            int minCount, int maxCount, long maxBytes, Integer minWidth, Integer maxWidth) {
        return new PlatformRuleSpecDTO.MediaRuleDTO(role, mimes, minCount, maxCount, maxBytes,
                minWidth, maxWidth, null, null);
    }
}
