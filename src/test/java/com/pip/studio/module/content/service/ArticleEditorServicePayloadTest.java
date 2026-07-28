package com.pip.studio.module.content.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.module.account.model.dto.PlatformAccountShellDTO;
import com.pip.studio.module.content.model.form.ArticleAssistForm;
import com.pip.studio.module.content.model.form.ArticleEditorSaveForm;
import com.pip.studio.module.content.model.vo.ArticleAssistVO;
import com.pip.studio.module.content.model.vo.ArticleEditorPayloadVO;
import com.pip.studio.module.content.model.vo.ArticlePreviewVO;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ArticleEditorServicePayloadTest {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    @Test
    void toEditorPayloadConvertsNestedProtocolKeysToLowerCamelVo() {
        ObjectNode payload = OBJECT_MAPPER.createObjectNode();
        payload.put("ok", true);
        payload.set("session", object("workspace_id", 101L));
        payload.set("account", json(account("professional-clean")));
        payload.set("accounts", json(List.of(account("professional-clean"), account("minimal"))));
        payload.set("article", article());
        payload.put("preview_doc", "<article>预览</article>");
        payload.set("system_templates", array(object("preview_key", "clean")));
        payload.set("learned_templates", array(object("preview_kind", "learned")));
        payload.set("versions", array(object("version_no", 2)));
        payload.set("article_tasks", array(object("status_label", "完成")));
        payload.set("hotspot_channels", array(object("channel_id", "ai")));
        payload.set("hotspot_pagination", object("has_more", false));
        payload.set("draft_quota", object("remaining_count", 3));
        payload.put("prefill_source_type", "hotspot");
        payload.put("prefill_hotspot_id", "hotspot-1");
        payload.put("prefill_hotspot", "热点标题");

        ArticleEditorService service = service();
        ArticleEditorPayloadVO response = service.toEditorPayload(service.operationResult(payload));

        assertThat(response.getOk()).isTrue();
        assertThat(response.getSession().get("workspaceId").asLong()).isEqualTo(101L);
        assertThat(response.getAccount().get("defaultTheme").asText()).isEqualTo("professional-clean");
        assertThat(response.getAccounts().get(1).get("defaultTheme").asText()).isEqualTo("minimal");
        assertThat(response.getArticle().get("htmlContent").asText()).isEqualTo("<p>正文</p>");
        assertThat(response.getArticle().get("sourcePayload").get("templateKey").asText()).isEqualTo("clean");
        assertThat(response.getPreviewDoc()).isEqualTo("<article>预览</article>");
        assertThat(response.getSystemTemplates().get(0).get("previewKey").asText()).isEqualTo("clean");
        assertThat(response.getLearnedTemplates().get(0).get("previewKind").asText()).isEqualTo("learned");
        assertThat(response.getVersions().get(0).get("versionNo").asInt()).isEqualTo(2);
        assertThat(response.getArticleTasks().get(0).get("statusLabel").asText()).isEqualTo("完成");
        assertThat(response.getHotspotChannels().get(0).get("channelId").asText()).isEqualTo("ai");
        assertThat(response.getHotspotPagination().get("hasMore").asBoolean()).isFalse();
        assertThat(response.getDraftQuota().get("remainingCount").asInt()).isEqualTo(3);
        assertThat(response.getPrefillSourceType()).isEqualTo("hotspot");
        assertThat(response.getPrefillHotspotId()).isEqualTo("hotspot-1");
        assertThat(response.getPrefillHotspot()).isEqualTo("热点标题");
    }

    @Test
    void convertsFormsToInternalProtocol() {
        ArticleEditorSaveForm saveForm = new ArticleEditorSaveForm();
        saveForm.setTitle("标题");
        saveForm.setContentFormat("html");
        saveForm.setHtmlContent("<p>正文</p>");
        saveForm.setSourceType("hotspot");
        saveForm.setTaskId(7001L);
        saveForm.setTemplateKey("clean");

        ArticleEditorService.EditorSaveRequest draftRequest = service().draftSaveRequest(saveForm);

        assertThat(draftRequest.title()).isEqualTo("标题");
        assertThat(draftRequest.contentFormat()).isEqualTo("html");
        assertThat(draftRequest.htmlContent()).isEqualTo("<p>正文</p>");
        assertThat(draftRequest.sourceType()).isEqualTo("hotspot");
        assertThat(draftRequest.taskId()).isEqualTo(7001L);
        assertThat(draftRequest.templateKey()).isEqualTo("clean");

        ArticleAssistForm assistForm = new ArticleAssistForm();
        assistForm.setSelectedText("旧文本");
        assistForm.setContextBefore("前文");
        assistForm.setContextAfter("后文");

        ArticleEditorService.AssistRequest assistRequest = service().assistRequest(assistForm);

        assertThat(assistRequest.selectedText()).isEqualTo("旧文本");
        assertThat(assistRequest.contextBefore()).isEqualTo("前文");
        assertThat(assistRequest.contextAfter()).isEqualTo("后文");
    }

    @Test
    void convertsPreviewAssistAndErrors() {
        ObjectNode previewPayload = OBJECT_MAPPER.createObjectNode();
        previewPayload.put("ok", true);
        previewPayload.put("preview_doc", "<article>预览</article>");
        previewPayload.put("summary", "摘要");

        ArticleEditorService service = service();
        ArticlePreviewVO preview = service.toPreview(service.operationResult(previewPayload));

        assertThat(preview.getPreviewDoc()).isEqualTo("<article>预览</article>");
        assertThat(preview.getSummary()).isEqualTo("摘要");

        ObjectNode assistPayload = OBJECT_MAPPER.createObjectNode();
        assistPayload.put("ok", true);
        assistPayload.put("generated_text", "新文本");

        ArticleAssistVO assist = service.toAssist(service.operationResult(assistPayload));

        assertThat(assist.getGeneratedText()).isEqualTo("新文本");

        ObjectNode errorPayload = OBJECT_MAPPER.createObjectNode();
        errorPayload.put("ok", false);
        errorPayload.put("message", "文章不存在。");

        assertThat(service.actionMessage(service.operationResult(errorPayload))).isEqualTo("文章不存在。");
    }

    private ArticleEditorService service() {
        return new ArticleEditorService(
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null
        );
    }

    private ObjectNode article() {
        ObjectNode article = OBJECT_MAPPER.createObjectNode();
        article.put("id", 12L);
        article.put("html_content", "<p>正文</p>");
        article.set("source_payload", object("template_key", "clean"));
        return article;
    }

    private PlatformAccountShellDTO account(String defaultTheme) {
        return PlatformAccountShellDTO.builder()
                .id(20L)
                .name("公众号")
                .defaultTheme(defaultTheme)
                .build();
    }

    private ArrayNode array(JsonNode... items) {
        ArrayNode array = OBJECT_MAPPER.createArrayNode();
        for (JsonNode item : items) {
            array.add(item);
        }
        return array;
    }

    private ObjectNode object(String key, Object value) {
        ObjectNode object = OBJECT_MAPPER.createObjectNode();
        object.set(key, json(value));
        return object;
    }

    private JsonNode json(Object value) {
        return OBJECT_MAPPER.valueToTree(value);
    }
}
