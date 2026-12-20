package com.pip.studio.module.publish.service.adapter;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.enums.CreationContentTypeEnum;
import com.pip.studio.common.enums.PlatformDeliveryActionEnum;
import com.pip.studio.common.enums.PlatformDeliveryModeEnum;
import com.pip.studio.module.account.model.dto.PlatformSceneRefDTO;
import com.pip.studio.module.account.model.dto.PlatformStyleTemplateDTO;
import com.pip.studio.module.content.model.dto.ContentDocumentDTO;
import com.pip.studio.module.material.model.dto.ImmutableImageRefDTO;
import com.pip.studio.module.publish.service.PublishArticleProjectionService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.Set;

/** 微信文章的冻结字段与媒体投影；贴图是不同成品，不借用正文插图结构。 */
@Component
@RequiredArgsConstructor
public final class WechatArticlePackageProjector implements PublishPackageProjector {
    private static final String WECHAT_PLATFORM = "wechat_mp";
    private static final String RICH_ARTICLE = "richArticle";
    private final PublishArticleProjectionService articleProjectionService;
    private final ObjectMapper objectMapper;

    @Override
    public String adapterKey() {
        return WechatDraftAdapterDefinition.ADAPTER_KEY;
    }

    @Override
    public Set<String> editableFields() {
        return Set.of("author", "digest");
    }

    @Override
    public boolean supportsArticleHtmlPreview() {
        return true;
    }

    @Override
    public boolean supports(PlatformSceneRefDTO scene) {
        return scene != null && WECHAT_PLATFORM.equals(scene.platformKey())
                && CreationContentTypeEnum.ARTICLE.getValue().equals(scene.contentType())
                && RICH_ARTICLE.equals(scene.presentationSubtype())
                && PlatformDeliveryModeEnum.SERVER_API.getValue().equals(scene.deliveryMode())
                && PlatformDeliveryActionEnum.SAVE_DRAFT.getValue().equals(scene.deliveryAction());
    }

    @Override
    public Projection project(ContentDocumentDTO document, JsonNode requestedFields,
            Map<Long, ImmutableImageRefDTO> verified) {
        return project(document, requestedFields, verified, null);
    }

    @Override
    public Projection project(ContentDocumentDTO document, JsonNode requestedFields,
            Map<Long, ImmutableImageRefDTO> verified, PlatformStyleTemplateDTO styleTemplate) {
        var article = articleProjectionService.project(document, requestedFields, styleTemplate);
        return new Projection(article.fields(),
                ArticleMediaManifest.build(objectMapper, document, article.inlineImageIds(), verified));
    }
}
