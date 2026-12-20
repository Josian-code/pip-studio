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
import com.pip.studio.module.account.service.PlatformStyleTemplateSchemaService;
import com.pip.studio.module.account.service.TelegramChannelCredentialService;
import com.pip.studio.module.content.model.dto.ContentDocumentDTO;
import com.pip.studio.module.content.service.ContentDocumentService;
import com.pip.studio.module.external.account.client.TelegramBotConnectionClient;
import com.pip.studio.module.external.publish.telegram.client.TelegramBotClient;
import com.pip.studio.module.material.model.dto.ImmutableImageRefDTO;
import com.pip.studio.module.publish.model.dto.PublishAdapterDescriptorDTO;
import com.pip.studio.module.publish.model.dto.PublishDeliveryRequestDTO;
import com.pip.studio.module.publish.model.dto.PublishDeliveryResultDTO;
import com.pip.studio.module.publish.service.PublishMediaManifestValidationService;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.StringJoiner;
import java.util.regex.Pattern;

/** 无媒体的段落文章转为一条明确可预览的纯文本消息，无法保真时拒绝该目标。 */
@Component
public final class TelegramArticleAdapter implements PublishAdapterDefinition, PublishPackageProjector, PublishDeliveryExecutor {
    public static final String KEY = "telegram_article_adapter";
    private static final Pattern EMBED = Pattern.compile("!\\[|<(?:img|picture|video|audio|iframe|object|embed|svg)\\b",
            Pattern.CASE_INSENSITIVE);
    private static final String SCENE = "telegram.article.submit";
    private static final String PLATFORM = TelegramBotConnectionClient.PLATFORM;
    private static final PlatformDeliveryActionEnum ACTION = PlatformDeliveryActionEnum.SUBMIT;
    private static final PublishAdapterDescriptorDTO DESCRIPTOR = new PublishAdapterDescriptorDTO(KEY, 1,
            List.of(new PublishAdapterDescriptorDTO.CombinationDTO(Set.of(PLATFORM), CreationContentTypeEnum.ARTICLE,
                    "richArticle", PlatformDeliveryModeEnum.SERVER_API, ACTION, Set.of(TelegramBotConnectionClient.STRATEGY),
                    Map.of("title", "string", "content", "string"), Map.of(),
                    Map.of("plain-text", Set.of(1)), true, true)), false, false, false);

    private final ObjectMapper mapper;
    private final PlatformStyleTemplateSchemaService schemas;
    private final TelegramSubmission submission;

    public TelegramArticleAdapter(ObjectMapper mapper, PlatformStyleTemplateSchemaService schemas, TelegramBotClient bot,
            TelegramChannelCredentialService credentials) {
        this.mapper = mapper;
        this.schemas = schemas;
        this.submission = new TelegramSubmission(mapper, bot, credentials);
    }

    @Override public PublishAdapterDescriptorDTO descriptor() { return DESCRIPTOR; }
    @Override public String adapterKey() { return KEY; }
    @Override public int adapterVersion() { return DESCRIPTOR.version(); }
    @Override public Set<String> editableFields() { return Set.of("title", "content"); }
    @Override public boolean supports(PlatformSceneRefDTO scene) { return supportsScene(scene); }

    @Override
    public boolean supportsScene(PlatformSceneRefDTO scene) {
        return scene != null && PLATFORM.equals(scene.platformKey()) && SCENE.equals(scene.sceneKey())
                && CreationContentTypeEnum.ARTICLE.getValue().equals(scene.contentType())
                && "richArticle".equals(scene.presentationSubtype()) && ACTION.getValue().equals(scene.deliveryAction())
                && ACTION.getDeliveryMode().getValue().equals(scene.deliveryMode())
                && ACTION.getSuccessMeaning().equals(scene.successMeaning());
    }

    @Override
    public boolean supports(PublishDeliveryRequestDTO request) {
        return request != null && KEY.equals(request.adapterKey()) && PLATFORM.equals(request.platformKey())
                && SCENE.equals(request.sceneKey()) && CreationContentTypeEnum.ARTICLE.getValue().equals(request.contentType())
                && "richArticle".equals(request.presentationSubtype()) && ACTION.getValue().equals(request.actionType())
                && request.executionSnapshot() == null && request.executionContractHash() == null;
    }

    @Override
    public Projection project(ContentDocumentDTO document, JsonNode requestedFields, Map<Long, ImmutableImageRefDTO> verified) {
        return project(document, requestedFields, verified, null);
    }

    @Override
    public Projection project(ContentDocumentDTO document, JsonNode requestedFields,
            Map<Long, ImmutableImageRefDTO> verified, PlatformStyleTemplateDTO template) {
        if (document == null || document.contentType() != CreationContentTypeEnum.ARTICLE
                || !"richArticle".equals(document.presentationSubtype()) || document.title() == null
                || document.media() == null || !document.media().isEmpty() || verified == null || !verified.isEmpty()
                || requestedFields == null || !requestedFields.isObject()) throw unsupported();
        if (template != null && (!schemas.allowedBlocks(template.schemaJson(), "article").contains("paragraph")
                || !schemas.blockStyles(template.schemaJson(), "article").isEmpty())) throw unsupported();
        requestedFields.fields().forEachRemaining(field -> {
            if (!editableFields().contains(field.getKey()) || !field.getValue().isTextual()) throw unsupported();
        });
        String original = plainText(document);
        var fields = mapper.createObjectNode().put("title", requestedFields.path("title").asText(document.title()))
                .put("content", requestedFields.path("content").asText(original));
        return new Projection(fields, mapper.createObjectNode()
                .put("schemaVersion", PublishMediaManifestValidationService.ASSET_MANIFEST_VERSION));
    }

    private static String plainText(ContentDocumentDTO document) {
        if (Integer.valueOf(1).equals(document.schemaVersion()) && document.markdown() != null) {
            if (EMBED.matcher(document.markdown()).find()) throw unsupported();
            return document.markdown();
        }
        var tree = document.richText();
        if (document.schemaVersion() == null || (document.schemaVersion() != ContentDocumentService.RICH_SCHEMA_VERSION
                && document.schemaVersion() != ContentDocumentService.MEDIA_SCHEMA_VERSION)
                || tree == null || !"doc".equals(tree.path("type").asText()) || !tree.path("content").isArray()) throw unsupported();
        var body = new StringJoiner("\n\n");
        for (var block : tree.path("content")) {
            if (!"paragraph".equals(block.path("type").asText()) || block.hasNonNull("attrs") && !block.path("attrs").isEmpty()
                    || block.has("content") && !block.path("content").isArray()) throw unsupported();
            var paragraph = new StringBuilder();
            for (var node : block.path("content")) {
                if (node.has("marks") && !node.path("marks").isEmpty()) throw unsupported();
                if ("hardBreak".equals(node.path("type").asText())) paragraph.append('\n');
                else if ("text".equals(node.path("type").asText()) && node.path("text").isTextual()) {
                    paragraph.append(node.path("text").textValue());
                } else throw unsupported();
            }
            body.add(paragraph.toString());
        }
        return body.toString();
    }

    private static BusinessException unsupported() {
        return new BusinessException(Code.PUBLISH_PLAN_INVALID, "Telegram 文字消息仅接收无图片、无复杂排版的段落文章");
    }

    private static String message(JsonNode fields) {
        return fields.path("title").asText() + "\n\n" + fields.path("content").asText();
    }

    @Override
    public boolean acceptsFields(JsonNode fields) {
        if (!fields.isObject() || fields.size() != 2 || !fields.path("title").isTextual()
                || fields.path("title").asText().isBlank() || !fields.path("content").isTextual()
                || fields.path("content").asText().isBlank()) return false;
        String value = message(fields);
        return value.codePointCount(0, value.length()) <= TelegramBotClient.MAX_TEXT;
    }

    @Override
    public PublishDeliveryResultDTO execute(PublishDeliveryRequestDTO request, Runnable beforeCall,
            Runnable beforeEffect) throws Exception {
        if (!supports(request)) throw unsupported();
        var payload = mapper.readTree(request.payloadJson());
        var manifest = mapper.readTree(request.mediaManifestJson());
        if (payload == null || manifest == null || manifest.size() != 1 || !manifest.path("schemaVersion").isIntegralNumber()
                || !manifest.path("schemaVersion").canConvertToInt()
                || manifest.path("schemaVersion").intValue() != PublishMediaManifestValidationService.ASSET_MANIFEST_VERSION
                || !request.contentType().equals(payload.path("contentType").textValue())
                || !request.presentationSubtype().equals(payload.path("presentationSubtype").textValue())
                || !acceptsFields(payload.path("fields"))) throw new BusinessException(Code.PUBLISH_PLAN_DATA_INVALID);
        return submission.submit(request, List.of(), message(payload.path("fields")), beforeCall, beforeEffect);
    }
}
