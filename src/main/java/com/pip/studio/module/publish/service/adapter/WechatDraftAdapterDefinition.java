package com.pip.studio.module.publish.service.adapter;

import com.pip.studio.common.enums.CreationContentTypeEnum;
import com.pip.studio.common.enums.PlatformDeliveryActionEnum;
import com.pip.studio.common.enums.PlatformDeliveryModeEnum;
import com.pip.studio.module.external.publish.wechat.client.PublishClient;
import com.pip.studio.module.publish.model.dto.PublishAdapterDescriptorDTO;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** 只声明当前微信草稿协议事实；旧可变文章链路不冒充新版本化准备/提交。 */
@Component
public final class WechatDraftAdapterDefinition implements PublishAdapterDefinition {
    /** 兼容已有 PublishAttempt 中的微信连接器键。 */
    public static final String ADAPTER_KEY = "wechat_mp_draft_adapter";
    /** 当前代码声明的契约版本，不随后台规则保存而变化。 */
    public static final int ADAPTER_VERSION = 1;
    /** 官方公众号真实平台身份，不允许复制品牌名称绕过同平台约束。 */
    private static final Set<String> PLATFORM_KEYS = Set.of("wechat_mp");
    /** 已部署手动 AppID/Secret 连接策略。 */
    private static final Set<String> CONNECTION_KEYS = Set.of("wechat_app_secret");
    /** 本版规则可使用的内部字符串字段类型。 */
    private static final String STRING_TYPE = "string";
    /** 本实现保守声明的图片输入格式，扩展须核实上传及处理链路。 */
    private static final Set<String> IMAGE_MIMES = Set.of("image/jpeg", "image/png");
    /** 现有协议只提供文章与 newspic 两种草稿，不提供查询、供应商幂等或撤回。 */
    private static final PublishAdapterDescriptorDTO DESCRIPTOR = new PublishAdapterDescriptorDTO(
            ADAPTER_KEY, ADAPTER_VERSION, List.of(
                    new PublishAdapterDescriptorDTO.CombinationDTO(PLATFORM_KEYS, CreationContentTypeEnum.ARTICLE,
                            "richArticle", PlatformDeliveryModeEnum.SERVER_API, PlatformDeliveryActionEnum.SAVE_DRAFT,
                            CONNECTION_KEYS, Map.of("title", STRING_TYPE, "content", STRING_TYPE,
                                    "digest", STRING_TYPE, "author", STRING_TYPE),
                            Map.of("cover", IMAGE_MIMES, "inlineImages", IMAGE_MIMES),
                            Map.of("professional-clean", Set.of(1)), true, true),
                    new PublishAdapterDescriptorDTO.CombinationDTO(PLATFORM_KEYS, CreationContentTypeEnum.IMAGE,
                            "imageGallery", PlatformDeliveryModeEnum.SERVER_API, PlatformDeliveryActionEnum.SAVE_DRAFT,
                            CONNECTION_KEYS, Map.of("title", STRING_TYPE, "content", STRING_TYPE),
                            Map.of("images", IMAGE_MIMES),
                            Map.of("professional-clean", Set.of(1)), true, true)),
            false, false, false);

    /** 必须具备实际协议 Bean 才能注册；不通过创建声明触发平台调用。 */
    public WechatDraftAdapterDefinition(PublishClient client) {
        Objects.requireNonNull(client, "微信草稿协议实现缺失");
    }

    @Override
    public PublishAdapterDescriptorDTO descriptor() {
        return DESCRIPTOR;
    }
}
