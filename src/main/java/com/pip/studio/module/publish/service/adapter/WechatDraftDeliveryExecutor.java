package com.pip.studio.module.publish.service.adapter;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.CreationContentTypeEnum;
import com.pip.studio.common.enums.PlatformDeliveryActionEnum;
import com.pip.studio.common.enums.PlatformDeliveryModeEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.account.model.dto.PlatformAccountPublishCredentialDTO;
import com.pip.studio.module.account.model.dto.PlatformSceneRefDTO;
import com.pip.studio.module.account.service.PlatformAccountService;
import com.pip.studio.module.external.account.model.dto.PlatformCredentialContextDTO;
import com.pip.studio.module.external.publish.wechat.client.PublishClient;
import com.pip.studio.module.external.publish.wechat.model.dto.WechatArticleDraftRequest;
import com.pip.studio.module.external.publish.wechat.model.dto.WechatDraftCreationResult;
import com.pip.studio.module.external.publish.wechat.model.dto.WechatInlineImage;
import com.pip.studio.module.external.publish.wechat.model.dto.WechatNewspicDraftRequest;
import com.pip.studio.module.material.service.MediaReferenceService;
import com.pip.studio.module.material.service.ImmutableImageService;
import com.pip.studio.module.material.model.dto.ImmutableImageDeliveryDTO;
import com.pip.studio.module.publish.model.dto.PublishDeliveryRequestDTO;
import com.pip.studio.module.publish.model.dto.PublishDeliveryResultDTO;
import com.pip.studio.module.publish.service.PublishArticleProjectionService;
import com.pip.studio.module.publish.service.PublishMediaManifestValidationService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import lombok.RequiredArgsConstructor;
import org.jsoup.Jsoup;
import org.springframework.stereotype.Component;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * 公众号冻结发布包执行器。复用现有微信协议客户端，不把草稿成功误记为公开发布。
 */
@Component
@RequiredArgsConstructor
public final class WechatDraftDeliveryExecutor implements PublishDeliveryExecutor {
    /** 已部署的微信草稿适配器键。 */
    private static final String ADAPTER_KEY = WechatDraftAdapterDefinition.ADAPTER_KEY;
    /** 已实现的公众号图文表现子型。 */
    private static final String RICH_ARTICLE = "richArticle";
    /** 已实现的公众号图集表现子型。 */
    private static final String IMAGE_GALLERY = "imageGallery";
    /** 官方公众号平台身份，不根据场景名称推断。 */
    private static final String PLATFORM_KEY = "wechat_mp";
    private final PublishClient publishClient;
    private final PlatformAccountService platformAccountService;
    private final MediaReferenceService mediaReferenceService;
    private final ImmutableImageService immutableImageService;
    private final ObjectMapper objectMapper;

    @Override
    public String adapterKey() {
        return ADAPTER_KEY;
    }

    @Override
    public int adapterVersion() {
        return WechatDraftAdapterDefinition.ADAPTER_VERSION;
    }

    @Override
    public boolean supportsScene(PlatformSceneRefDTO scene) {
        return scene != null && PLATFORM_KEY.equals(scene.platformKey())
                && PlatformDeliveryModeEnum.SERVER_API.getValue().equals(scene.deliveryMode())
                && PlatformDeliveryActionEnum.SAVE_DRAFT.getValue().equals(scene.deliveryAction())
                && PlatformDeliveryActionEnum.SAVE_DRAFT.getSuccessMeaning().equals(scene.successMeaning())
                && (CreationContentTypeEnum.ARTICLE.getValue().equals(scene.contentType())
                    && RICH_ARTICLE.equals(scene.presentationSubtype())
                    || CreationContentTypeEnum.IMAGE.getValue().equals(scene.contentType())
                    && IMAGE_GALLERY.equals(scene.presentationSubtype()));
    }

    @Override
    public boolean supports(PublishDeliveryRequestDTO request) {
        return request != null && ADAPTER_KEY.equals(request.adapterKey())
                && PLATFORM_KEY.equals(request.platformKey())
                && PlatformDeliveryActionEnum.SAVE_DRAFT.getValue().equals(request.actionType())
                && (CreationContentTypeEnum.ARTICLE.getValue().equals(request.contentType())
                        && RICH_ARTICLE.equals(request.presentationSubtype())
                    || CreationContentTypeEnum.IMAGE.getValue().equals(request.contentType())
                        && IMAGE_GALLERY.equals(request.presentationSubtype()));
    }

    /**
     * 按冻结 fields/mediaManifest 构造微信草稿请求并执行；凭据只在本次外部调用中短暂读取。
     */
    @Override
    public PublishDeliveryResultDTO execute(PublishDeliveryRequestDTO request) throws Exception {
        return execute(request, () -> {
        }, () -> {
        });
    }

    @Override
    public PublishDeliveryResultDTO execute(PublishDeliveryRequestDTO request, Runnable beforeExternalCall,
            Runnable beforeExternalEffect)
            throws Exception {
        if (!supports(request)) {
            throw new BusinessException(Code.PUBLISH_PLAN_INVALID, "微信公众号当前不支持该成品形式或交付动作");
        }
        Runnable callGuard = beforeExternalCall == null ? () -> {
        } : beforeExternalCall;
        Runnable effectGuard = beforeExternalEffect == null ? callGuard : beforeExternalEffect;
        callGuard.run();
        JsonNode payload = objectMapper.readTree(request.payloadJson());
        JsonNode fields = payload.path("fields");
        if (!fields.isObject()) {
            throw new BusinessException(Code.PUBLISH_PLAN_DATA_INVALID);
        }
        PlatformAccountPublishCredentialDTO credential = platformAccountService.wechatPublishCredentialForContext(
                WorkspaceRequestContext.builder().workspaceId(request.workspaceId())
                        .operatorUserId(request.operatorUserId()).build(), request.platformAccountId());
        if (credential == null || credential.getWechatAppId() == null || credential.getWechatSecret() == null
                || credential.getWechatAppId().isBlank() || credential.getWechatSecret().isBlank()) {
            throw new BusinessException(Code.ACCOUNT_CREDENTIAL_UNAVAILABLE);
        }
        JsonNode media = parseObject(request.mediaManifestJson());
        boolean assetManifest = media.has("schemaVersion");
        if (assetManifest && (!media.path("schemaVersion").isIntegralNumber()
                || media.path("schemaVersion").intValue()
                    != PublishMediaManifestValidationService.ASSET_MANIFEST_VERSION
                || media.size() > 3)) {
            throw new BusinessException(Code.PUBLISH_PLAN_DATA_INVALID);
        }
        WechatDraftCreationResult result;
        if (CreationContentTypeEnum.IMAGE.getValue().equals(request.contentType())) {
            if (!assetManifest || media.size() != 2 || !media.path("images").isArray()
                    || media.path("images").isEmpty() || media.path("images").size() > 20) {
                throw new BusinessException(Code.PUBLISH_PLAN_DATA_INVALID, "图集缺少冻结原图清单");
            }
            List<Path> paths = new ArrayList<>();
            try {
                for (JsonNode item : media.path("images")) {
                    paths.add(verifiedImage(request, item).path());
                }
                result = publishClient.createNewspicDraft(new WechatNewspicDraftRequest(
                        credential.getWechatAppId(), credential.getWechatSecret(),
                        text(fields, "title"), paths, firstText(fields, "content", "caption"),
                        credentialContext(credential)), callGuard, effectGuard);
            } finally {
                delete(paths);
            }
        } else {
            List<WechatInlineImage> inlineImages = List.of();
            Path cover = null;
            try {
                if (assetManifest) verifyImageSources(text(fields, "content"), media);
                inlineImages = resolveInlineImages(request, media.path("inlineImages"), assetManifest);
                cover = resolveOptional(request, media, "cover", assetManifest);
                result = publishClient.createArticleDraft(new WechatArticleDraftRequest(
                        credential.getWechatAppId(), credential.getWechatSecret(),
                        text(fields, "title"), text(fields, "content"),
                        text(fields, "digest"), cover,
                        text(fields, "author", credential.getWechatAuthor()),
                        inlineImages, credentialContext(credential)), callGuard, effectGuard);
            } finally {
                delete(inlineImages.stream().map(WechatInlineImage::imagePath).toList());
                if (cover != null) delete(List.of(cover));
            }
        }
        return new PublishDeliveryResultDTO(true, false, "submit",
                "已保存到微信公众号草稿箱", result.mediaId(), response(result));
    }

    private PlatformCredentialContextDTO credentialContext(PlatformAccountPublishCredentialDTO credential) {
        return new PlatformCredentialContextDTO(credential.getWorkspaceId(), credential.getPlatformAccountId(),
                credential.getIdentityVersion(), credential.getAuthVersion());
    }

    private JsonNode parseObject(String value) throws Exception {
        JsonNode node = value == null || value.isBlank() ? objectMapper.createObjectNode() : objectMapper.readTree(value);
        if (node == null || !node.isObject()) throw new BusinessException(Code.PUBLISH_PLAN_DATA_INVALID);
        return node;
    }

    private List<WechatInlineImage> resolveInlineImages(PublishDeliveryRequestDTO request, JsonNode values,
            boolean assetManifest) {
        List<WechatInlineImage> result = new ArrayList<>();
        if (!values.isArray()) {
            if (assetManifest && !values.isMissingNode()) throw new BusinessException(Code.PUBLISH_PLAN_DATA_INVALID);
            return result;
        }
        try {
            for (JsonNode value : values) {
                if (assetManifest) {
                    var image = verifiedImage(request, value);
                    result.add(new WechatInlineImage(imageSource(image.image().assetId()), image.path()));
                    continue;
                }
                String ref = value.isTextual() ? value.asText() : value.path("ref").asText("");
                if (ref.isBlank()) ref = value.path("path").asText("");
                if (ref.isBlank()) throw new BusinessException(Code.MEDIA_FILE_INVALID);
                result.add(new WechatInlineImage(value.path("sourceUrl").asText(ref),
                        mediaReferenceService.resolveWorkspaceMediaPath(request.workspaceId(), ref)));
            }
            return result;
        } catch (RuntimeException exception) {
            delete(result.stream().map(WechatInlineImage::imagePath).toList());
            throw exception;
        }
    }

    private Path resolveOptional(PublishDeliveryRequestDTO request, JsonNode media, String name,
            boolean assetManifest) {
        JsonNode values = media.path(name);
        if (values.isMissingNode()) return null;
        if (!values.isArray() || values.size() > 1) {
            throw new BusinessException(Code.PUBLISH_PLAN_DATA_INVALID, "封面媒体清单格式无效");
        }
        if (values.isEmpty()) return null;
        JsonNode item = values.get(0);
        if (assetManifest) return verifiedImage(request, item).path();
        String ref = item.isTextual() ? item.asText() : item.path("ref").asText("");
        if (ref.isBlank()) throw new BusinessException(Code.PUBLISH_PLAN_DATA_INVALID, "封面媒体引用无效");
        return mediaReferenceService.resolveWorkspaceMediaPath(request.workspaceId(), ref);
    }

    private void verifyImageSources(String html, JsonNode manifest) {
        manifest.fieldNames().forEachRemaining(key -> {
            if (!List.of("schemaVersion", "inlineImages", "cover").contains(key)) {
                throw new BusinessException(Code.PUBLISH_PLAN_DATA_INVALID);
            }
        });
        JsonNode entries = manifest.path("inlineImages");
        if (!entries.isMissingNode() && !entries.isArray()) throw new BusinessException(Code.PUBLISH_PLAN_DATA_INVALID);
        var elements = Jsoup.parseBodyFragment(html).select("img");
        if (elements.size() != entries.size()) throw new BusinessException(Code.PUBLISH_PLAN_DATA_INVALID);
        for (int i = 0; i < entries.size(); i++) {
            JsonNode entry = entries.get(i);
            if (!entry.isObject() || !entry.path("assetId").isIntegralNumber()
                    || !entry.path("assetId").canConvertToLong()
                    || !elements.get(i).attr("src").equals(imageSource(entry.path("assetId").longValue()))) {
                throw new BusinessException(Code.PUBLISH_PLAN_DATA_INVALID);
            }
        }
    }

    private ImmutableImageDeliveryDTO verifiedImage(PublishDeliveryRequestDTO request, JsonNode item) {
        if (!item.isObject() || item.size() != 6 || !item.path("assetId").isIntegralNumber()
                || !item.path("assetId").canConvertToLong() || item.path("assetId").longValue() <= 0
                || !item.path("checksum").isTextual()) {
            throw new BusinessException(Code.PUBLISH_PLAN_DATA_INVALID);
        }
        var context = WorkspaceRequestContext.builder().workspaceId(request.workspaceId())
                .operatorUserId(request.operatorUserId()).build();
        var result = immutableImageService.materializeForDelivery(context,
                item.path("assetId").longValue(), item.path("checksum").textValue());
        var image = result.image();
        if (!image.contentType().equals(item.path("contentType").asText())
                || image.sizeBytes() != item.path("sizeBytes").asLong(-1)
                || image.width() != item.path("width").asInt(-1)
                || image.height() != item.path("height").asInt(-1)) {
            immutableImageService.releaseDeliveryFile(result.path());
            throw new BusinessException(Code.PUBLISH_PLAN_DATA_INVALID, "发布图片原字节或规格已改变");
        }
        return result;
    }

    private String imageSource(Long assetId) {
        return PublishArticleProjectionService.IMAGE_SOURCE_PREFIX + assetId;
    }

    private String text(JsonNode node, String field) {
        return node.path(field).asText("");
    }

    private String firstText(JsonNode node, String first, String second) {
        String value = text(node, first);
        return value.isBlank() ? text(node, second) : value;
    }

    private String text(JsonNode node, String field, String fallback) {
        String value = text(node, field);
        return value.isBlank() ? (fallback == null ? "" : fallback) : value;
    }

    private String response(WechatDraftCreationResult result) {
        return objectMapper.createObjectNode().put("mediaId", result.mediaId())
                .put("imageCount", result.imageCount()).put("inlineImageCount", result.inlineImageCount()).toString();
    }

    private void delete(List<Path> paths) {
        for (Path path : paths) {
            immutableImageService.releaseDeliveryFile(path);
            mediaReferenceService.deleteTemporaryObjectFile(path);
        }
    }
}
