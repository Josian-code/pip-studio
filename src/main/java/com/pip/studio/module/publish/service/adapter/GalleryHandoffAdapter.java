package com.pip.studio.module.publish.service.adapter;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.CreationContentTypeEnum;
import com.pip.studio.common.enums.PlatformDeliveryActionEnum;
import com.pip.studio.common.enums.PlatformDeliveryModeEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.account.model.dto.PlatformSceneRefDTO;
import com.pip.studio.module.account.service.PlatformStyleTemplateSchemaService;
import com.pip.studio.module.publish.model.dto.PublishAdapterDescriptorDTO;
import com.pip.studio.module.publish.model.dto.PublishDeliveryRequestDTO;
import com.pip.studio.module.publish.model.dto.PublishDeliveryResultDTO;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.Set;

/** 用户选择接收应用、账号和最终发送时机。只生成可校验的本地交接产物。 */
@Component
public final class GalleryHandoffAdapter extends GalleryPackageProjector
        implements PublishAdapterDefinition, PublishDeliveryExecutor {
    public static final String KEY = "gallery_handoff_adapter";
    public static final String STRATEGY = "gallery_manual";
    private static final Set<String> PLATFORMS = Set.of(
            "xiaohongshu", "douyin", "kuaishou", "wechat_channels", "bilibili", "baijia",
            "toutiao", "weibo", "dewu", "tiktok", "facebook", "instagram",
            "threads", "x", "pinterest", "linkedin", "tumblr", "reddit",
            "bluesky", "mastodon");
    private static final PlatformDeliveryActionEnum ACTION = PlatformDeliveryActionEnum.HANDOFF;
    private static final PublishAdapterDescriptorDTO DESCRIPTOR = new PublishAdapterDescriptorDTO(
            KEY, 1, List.of(new PublishAdapterDescriptorDTO.CombinationDTO(PLATFORMS,
                    CreationContentTypeEnum.IMAGE, "imageGallery", PlatformDeliveryModeEnum.CLIENT_HANDOFF,
                    ACTION, Set.of(STRATEGY), Map.of("title", "string", "content", "string"),
                    Map.of("images", Set.of("image/jpeg", "image/png")),
                    Map.of("professional-clean", Set.of(1)), true, true)), false, false, false);

    public GalleryHandoffAdapter(ObjectMapper mapper, PlatformStyleTemplateSchemaService schemas) {
        super(mapper, schemas);
    }

    public static boolean isLocal(String platformKey, String adapterKey) {
        return KEY.equals(adapterKey) && platformKey != null && PLATFORMS.contains(platformKey);
    }

    @Override
    public PublishAdapterDescriptorDTO descriptor() {
        return DESCRIPTOR;
    }

    @Override
    public String adapterKey() {
        return KEY;
    }

    @Override
    public int adapterVersion() {
        return DESCRIPTOR.version();
    }

    @Override
    public boolean supports(PlatformSceneRefDTO scene) {
        return supportsScene(scene);
    }

    @Override
    public boolean supportsScene(PlatformSceneRefDTO scene) {
        return scene != null && isLocal(scene.platformKey(), KEY)
                && (scene.platformKey() + ".image.handoff").equals(scene.sceneKey())
                && CreationContentTypeEnum.IMAGE.getValue().equals(scene.contentType())
                && "imageGallery".equals(scene.presentationSubtype())
                && ACTION.getDeliveryMode().getValue().equals(scene.deliveryMode())
                && ACTION.getValue().equals(scene.deliveryAction())
                && ACTION.getSuccessMeaning().equals(scene.successMeaning());
    }

    @Override
    public boolean supports(PublishDeliveryRequestDTO request) {
        return request != null && isLocal(request.platformKey(), request.adapterKey())
                && (request.platformKey() + ".image.handoff").equals(request.sceneKey())
                && CreationContentTypeEnum.IMAGE.getValue().equals(request.contentType())
                && "imageGallery".equals(request.presentationSubtype())
                && ACTION.getValue().equals(request.actionType())
                && request.executionSnapshot() == null && request.executionContractHash() == null;
    }

    @Override
    public PublishDeliveryResultDTO execute(PublishDeliveryRequestDTO request, Runnable beforeExternalCall,
            Runnable beforeExternalEffect) {
        if (!supports(request)) throw new BusinessException(Code.PUBLISH_PLAN_INVALID);
        // Worker 在完成事务内验原图并写入 JobArtifact 和回执，这里没有平台调用。
        return new PublishDeliveryResultDTO(true, false, "handoffReady",
                "图集和文案已就绪，请在对应平台核对账号后发布", null, null);
    }
}
