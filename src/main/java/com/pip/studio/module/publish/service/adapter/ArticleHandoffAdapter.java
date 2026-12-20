package com.pip.studio.module.publish.service.adapter;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.CreationContentTypeEnum;
import com.pip.studio.common.enums.PlatformDeliveryActionEnum;
import com.pip.studio.common.enums.PlatformDeliveryModeEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.account.model.dto.PlatformSceneRefDTO;
import com.pip.studio.module.account.model.dto.PlatformStyleTemplateDTO;
import com.pip.studio.module.content.model.dto.ContentDocumentDTO;
import com.pip.studio.module.material.model.dto.ImmutableImageRefDTO;
import com.pip.studio.module.publish.model.dto.PublishAdapterDescriptorDTO;
import com.pip.studio.module.publish.model.dto.PublishDeliveryRequestDTO;
import com.pip.studio.module.publish.model.dto.PublishDeliveryResultDTO;
import com.pip.studio.module.publish.service.PublishArticleProjectionService;
import com.pip.studio.module.publish.service.PublishMediaManifestValidationService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.Set;

/** 网页文章只交接服务端投影、封面和有序插图，不读取浏览器登录状态。 */
@Component
@RequiredArgsConstructor
public final class ArticleHandoffAdapter implements PublishAdapterDefinition, PublishPackageProjector, PublishDeliveryExecutor {
    public static final String KEY = "article_handoff_adapter";
    public static final String STRATEGY = "article_manual";
    private static final Set<String> PLATFORMS = Set.of(
            "bilibili", "baijia", "toutiao", "weibo", "zhihu", "penguin",
            "sohu", "dayu", "netease", "xueqiu", "douban", "csdn",
            "jianshu", "linkedin", "juejin", "cnblogs", "oschina", "cto51",
            "segmentfault", "sspai", "yuque", "aliyun", "tencent_cloud", "woshipm",
            "imooc", "eastmoney", "medium", "substack", "wordpress", "devto",
            "hashnode", "blogger", "tumblr", "reddit");
    private static final Set<String> MIMES = Set.of("image/jpeg", "image/png");
    private static final PlatformDeliveryActionEnum ACTION = PlatformDeliveryActionEnum.HANDOFF;
    private static final PublishAdapterDescriptorDTO DESCRIPTOR = new PublishAdapterDescriptorDTO(KEY, 1,
            List.of(new PublishAdapterDescriptorDTO.CombinationDTO(PLATFORMS, CreationContentTypeEnum.ARTICLE,
                    "richArticle", PlatformDeliveryModeEnum.CLIENT_HANDOFF, ACTION, Set.of(STRATEGY),
                    Map.of("title", "string", "content", "string"), Map.of("cover", MIMES, "inlineImages", MIMES),
                    Map.of("professional-clean", Set.of(1)), true, true)), false, false, false);

    private final ObjectMapper mapper;
    private final PublishArticleProjectionService articles;

    public static boolean isLocal(String platform, String adapter) {
        return KEY.equals(adapter) && platform != null && PLATFORMS.contains(platform);
    }

    public static boolean matches(String platform, String adapter, String scene) {
        return isLocal(platform, adapter) && (platform + ".article.handoff").equals(scene);
    }

    @Override public PublishAdapterDescriptorDTO descriptor() { return DESCRIPTOR; }
    @Override public String adapterKey() { return KEY; }
    @Override public int adapterVersion() { return DESCRIPTOR.version(); }
    @Override public Set<String> editableFields() { return Set.of("title"); }
    @Override public boolean supportsArticleHtmlPreview() { return true; }
    @Override public boolean supports(PlatformSceneRefDTO scene) { return supportsScene(scene); }

    @Override
    public boolean supportsScene(PlatformSceneRefDTO scene) {
        return scene != null && matches(scene.platformKey(), KEY, scene.sceneKey())
                && CreationContentTypeEnum.ARTICLE.getValue().equals(scene.contentType())
                && "richArticle".equals(scene.presentationSubtype()) && ACTION.getValue().equals(scene.deliveryAction())
                && ACTION.getDeliveryMode().getValue().equals(scene.deliveryMode())
                && ACTION.getSuccessMeaning().equals(scene.successMeaning());
    }

    @Override
    public boolean supports(PublishDeliveryRequestDTO request) {
        return request != null && matches(request.platformKey(), request.adapterKey(), request.sceneKey())
                && CreationContentTypeEnum.ARTICLE.getValue().equals(request.contentType())
                && "richArticle".equals(request.presentationSubtype()) && ACTION.getValue().equals(request.actionType())
                && request.executionSnapshot() == null && request.executionContractHash() == null;
    }

    @Override
    public Projection project(ContentDocumentDTO document, JsonNode fields, Map<Long, ImmutableImageRefDTO> verified) {
        return project(document, fields, verified, null);
    }

    @Override
    public Projection project(ContentDocumentDTO document, JsonNode fields,
            Map<Long, ImmutableImageRefDTO> verified, PlatformStyleTemplateDTO template) {
        if (document == null || document.contentType() != CreationContentTypeEnum.ARTICLE
                || !"richArticle".equals(document.presentationSubtype()) || document.media() == null
                || document.schemaVersion() == null || document.title() == null || document.summary() == null
                || fields == null || !fields.isObject() || verified == null
                || !fields.isEmpty() && (fields.size() != 1 || !fields.path("title").isTextual())) {
            throw new BusinessException(Code.PUBLISH_PLAN_INVALID, "只能调整交接标题，正文和图片取自定稿");
        }
        var article = articles.project(document, mapper.createObjectNode(), template);
        var manifest = ArticleMediaManifest.build(mapper, document, article.inlineImageIds(), verified);
        manifest.put("schemaVersion", PublishMediaManifestValidationService.ASSET_MANIFEST_VERSION);
        var result = mapper.createObjectNode().put("title", fields.path("title").asText(document.title()))
                .put("content", article.fields().path("content").textValue());
        return new Projection(result, manifest);
    }

    @Override
    public PublishDeliveryResultDTO execute(PublishDeliveryRequestDTO request, Runnable beforeCall, Runnable beforeEffect) {
        if (!supports(request)) throw new BusinessException(Code.PUBLISH_PLAN_INVALID);
        return new PublishDeliveryResultDTO(true, false, "handoffReady",
                "文章已就绪，请在平台编辑器核对账号、正文和图片后提交", null, null);
    }
}
