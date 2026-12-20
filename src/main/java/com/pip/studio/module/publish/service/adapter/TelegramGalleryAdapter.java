package com.pip.studio.module.publish.service.adapter;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.CreationContentTypeEnum;
import com.pip.studio.common.enums.PlatformDeliveryActionEnum;
import com.pip.studio.common.enums.PlatformDeliveryModeEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.account.model.dto.PlatformSceneRefDTO;
import com.pip.studio.module.account.service.PlatformStyleTemplateSchemaService;
import com.pip.studio.module.account.service.TelegramChannelCredentialService;
import com.pip.studio.module.external.account.client.TelegramBotConnectionClient;
import com.pip.studio.module.external.publish.telegram.client.TelegramBotClient;
import com.pip.studio.module.external.publish.telegram.model.dto.TelegramPhoto;
import com.pip.studio.module.material.service.ImmutableImageService;
import com.pip.studio.module.publish.model.dto.PublishAdapterDescriptorDTO;
import com.pip.studio.module.publish.model.dto.PublishDeliveryRequestDTO;
import com.pip.studio.module.publish.model.dto.PublishDeliveryResultDTO;
import com.pip.studio.module.publish.service.PublishMediaManifestValidationService;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Telegram 频道图集。一个目标只发送一条图片消息或一个相册。 */
@Component
public final class TelegramGalleryAdapter extends GalleryPackageProjector
        implements PublishAdapterDefinition, PublishDeliveryExecutor {
    public static final String KEY = "telegram_gallery_adapter";
    private static final String PLATFORM = TelegramBotConnectionClient.PLATFORM;
    private static final PlatformDeliveryActionEnum ACTION = PlatformDeliveryActionEnum.SUBMIT;
    private static final Set<String> MIMES = Set.of("image/jpeg", "image/png");
    private static final PublishAdapterDescriptorDTO DESCRIPTOR = new PublishAdapterDescriptorDTO(
            KEY, 1, List.of(new PublishAdapterDescriptorDTO.CombinationDTO(Set.of(PLATFORM),
                    CreationContentTypeEnum.IMAGE, "imageGallery", PlatformDeliveryModeEnum.SERVER_API,
                    ACTION, Set.of(TelegramBotConnectionClient.STRATEGY),
                    Map.of("title", "string", "content", "string"), Map.of("images", MIMES),
                    Map.of("professional-clean", Set.of(1)), true, true)), false, false, false);

    private final ObjectMapper mapper;
    private final TelegramSubmission submission;
    private final ImmutableImageService images;

    public TelegramGalleryAdapter(ObjectMapper mapper, PlatformStyleTemplateSchemaService schemas,
            TelegramBotClient bot, TelegramChannelCredentialService credentials, ImmutableImageService images) {
        super(mapper, schemas);
        this.mapper = mapper;
        this.submission = new TelegramSubmission(mapper, bot, credentials);
        this.images = images;
    }

    @Override
    public PublishAdapterDescriptorDTO descriptor() { return DESCRIPTOR; }

    @Override
    public String adapterKey() { return KEY; }

    @Override
    public int adapterVersion() { return DESCRIPTOR.version(); }

    @Override
    public boolean supports(PlatformSceneRefDTO scene) { return supportsScene(scene); }

    @Override
    public boolean supportsScene(PlatformSceneRefDTO scene) {
        return scene != null && PLATFORM.equals(scene.platformKey())
                && CreationContentTypeEnum.IMAGE.getValue().equals(scene.contentType())
                && "imageGallery".equals(scene.presentationSubtype())
                && ACTION.getDeliveryMode().getValue().equals(scene.deliveryMode())
                && ACTION.getValue().equals(scene.deliveryAction())
                && ACTION.getSuccessMeaning().equals(scene.successMeaning());
    }

    @Override
    public boolean supports(PublishDeliveryRequestDTO request) {
        return request != null && KEY.equals(request.adapterKey()) && PLATFORM.equals(request.platformKey())
                && CreationContentTypeEnum.IMAGE.getValue().equals(request.contentType())
                && "imageGallery".equals(request.presentationSubtype())
                && ACTION.getValue().equals(request.actionType())
                && request.executionSnapshot() == null && request.executionContractHash() == null;
    }

    private String caption(JsonNode fields) {
        String title = fields.path("title").asText("");
        String content = fields.path("content").asText("");
        return content.isEmpty() ? title : title + "\n\n" + content;
    }

    @Override
    public boolean acceptsFields(JsonNode fields) {
        if (!fields.isObject() || fields.size() != 2 || !fields.path("title").isTextual()
                || fields.path("title").textValue().isBlank() || !fields.path("content").isTextual()) return false;
        String value = caption(fields);
        return value.codePointCount(0, value.length()) <= TelegramBotClient.MAX_CAPTION;
    }

    @Override
    protected void validateProjection(ObjectNode fields, ObjectNode manifest) {
        requirePhotos(manifest);
    }

    private void requirePhotos(JsonNode manifest) {
        JsonNode photos = manifest.path("images");
        if (!manifest.isObject() || manifest.size() != 2 || !manifest.path("schemaVersion").isIntegralNumber()
                || !manifest.path("schemaVersion").canConvertToInt()
                || manifest.path("schemaVersion").intValue() != PublishMediaManifestValidationService.ASSET_MANIFEST_VERSION
                || !photos.isArray() || photos.isEmpty() || photos.size() > TelegramBotClient.MAX_PHOTOS) {
            throw new BusinessException(Code.PUBLISH_PLAN_INVALID, "Telegram 频道支持 1 至 10 张图片");
        }
        for (JsonNode photo : photos) {
            long w = photo.path("width").asInt(-1);
            long h = photo.path("height").asInt(-1);
            long bytes = photo.path("sizeBytes").asLong(-1);
            if (!MIMES.contains(photo.path("contentType").asText("")) || bytes <= 0
                    || bytes > TelegramBotClient.MAX_PHOTO_BYTES || w <= 0 || h <= 0 || w + h > 10000
                    || Math.max(w, h) > 20 * Math.min(w, h)) {
                throw new BusinessException(Code.PUBLISH_PLAN_INVALID,
                        "Telegram 图片需为 JPEG 或 PNG，单张不超过 10 MB，宽高之和不超过 10000，长短边之比不超过 20");
            }
        }
    }

    @Override
    public PublishDeliveryResultDTO execute(PublishDeliveryRequestDTO request, Runnable beforeCall,
            Runnable beforeEffect) throws Exception {
        if (!supports(request)) throw new BusinessException(Code.PUBLISH_PLAN_INVALID);
        JsonNode payload = mapper.readTree(request.payloadJson());
        JsonNode manifest = mapper.readTree(request.mediaManifestJson());
        if (payload == null || manifest == null || !request.contentType().equals(payload.path("contentType").textValue())
                || !request.presentationSubtype().equals(payload.path("presentationSubtype").textValue())
                || !acceptsFields(payload.path("fields"))) throw new BusinessException(Code.PUBLISH_PLAN_DATA_INVALID);
        requirePhotos(manifest);
        var files = new ArrayList<TelegramPhoto>();
        try {
            for (var item : manifest.path("images")) {
                var file = FrozenDeliveryImage.read(images, request, item);
                files.add(new TelegramPhoto(file.path(), file.image().contentType()));
            }
            return submission.submit(request, files, caption(payload.path("fields")), beforeCall, beforeEffect);
        } finally {
            files.forEach(file -> images.releaseDeliveryFile(file.path()));
        }
    }
}
