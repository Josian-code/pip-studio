package com.pip.studio.module.publish.service.adapter;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.enums.CreationContentTypeEnum;
import com.pip.studio.common.enums.PlatformDeliveryActionEnum;
import com.pip.studio.common.enums.PlatformDeliveryModeEnum;
import com.pip.studio.module.account.model.dto.PlatformSceneRefDTO;
import com.pip.studio.module.account.service.PlatformStyleTemplateSchemaService;
import org.springframework.stereotype.Component;

import java.util.Set;

/** 微信图集字段与原图片顺序投影；不接收客户端提供的图片 URL、标题或媒体清单。 */
@Component
public final class WechatGalleryPackageProjector extends GalleryPackageProjector {
    /** 微信公众号稳定平台身份。 */
    private static final String WECHAT_PLATFORM = "wechat_mp";
    /** 公众号图片草稿的成品子型。 */
    private static final String IMAGE_GALLERY = "imageGallery";
    public WechatGalleryPackageProjector(ObjectMapper objectMapper, PlatformStyleTemplateSchemaService schemas) {
        super(objectMapper, schemas);
    }

    @Override
    public Set<String> editableFields() {
        return Set.of();
    }

    @Override
    public String adapterKey() {
        return WechatDraftAdapterDefinition.ADAPTER_KEY;
    }

    @Override
    public boolean supports(PlatformSceneRefDTO scene) {
        return scene != null && WECHAT_PLATFORM.equals(scene.platformKey())
                && CreationContentTypeEnum.IMAGE.getValue().equals(scene.contentType())
                && IMAGE_GALLERY.equals(scene.presentationSubtype())
                && PlatformDeliveryModeEnum.SERVER_API.getValue().equals(scene.deliveryMode())
                && PlatformDeliveryActionEnum.SAVE_DRAFT.getValue().equals(scene.deliveryAction());
    }
}
