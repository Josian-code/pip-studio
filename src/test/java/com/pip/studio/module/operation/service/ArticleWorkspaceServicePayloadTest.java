package com.pip.studio.module.operation.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.module.content.model.vo.ArticleDraftsVO;
import com.pip.studio.module.content.model.vo.ArticleRecordsVO;
import com.pip.studio.module.content.model.vo.ArticleWorkspaceItemVO;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ArticleWorkspaceServicePayloadTest {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    @Test
    void draftResultConvertsWorkspacePayloadToLowerCamelVo() {
        ObjectNode payload = OBJECT_MAPPER.createObjectNode();
        payload.put("ok", true);
        payload.set("session", object("workspace_id", 101L));
        payload.set("account", object("app_id", "wx-app"));
        payload.set("drafts", array(articleRow()));
        payload.set("draft_quota", draftQuota());
        payload.put("message", "草稿已删除。");
        payload.put("deleted", true);
        payload.put("deleted_count", 2);

        ArticleWorkspaceService service = service();
        ArticleWorkspaceService.WorkspaceResult<ArticleDraftsVO> response =
                service.draftResult(service.operationResult(Code.SUCCESS, payload));

        assertThat(response.success()).isTrue();
        ArticleDraftsVO data = response.data();
        assertThat(data.getOk()).isTrue();
        assertThat(data.getSession().get("workspaceId").asLong()).isEqualTo(101L);
        assertThat(data.getAccount().get("appId").asText()).isEqualTo("wx-app");
        assertThat(data.getDraftQuota().getOpenDrafts()).isEqualTo(3L);
        assertThat(data.getDeletedCount()).isEqualTo(2);
        assertThat(data.getMessage()).isEqualTo("草稿已删除。");
        ArticleWorkspaceItemVO item = data.getDrafts().getFirst();
        assertThat(item.getStatusLabel()).isEqualTo("草稿");
        assertThat(item.getUpdatedAt()).isEqualTo("2026-06-11 16:30:00");
        assertThat(item.getLastTaskId()).isEqualTo(7001L);
        assertThat(item.getPublishedMediaId()).isEqualTo("media-1");
        assertThat(item.getCompositeScore().asInt()).isEqualTo(88);
        assertThat(item.getQualityHumanizerLabels()).containsExactly("自然", "有观点");
    }

    @Test
    void recordsResultConvertsRecordsAndStickerRecords() {
        ObjectNode sticker = articleRow();
        sticker.put("content_kind", "sticker");
        sticker.put("record_kind", "sticker");
        sticker.put("record_url", "/stickers/9/publish");

        ObjectNode payload = OBJECT_MAPPER.createObjectNode();
        payload.put("ok", true);
        payload.set("records", array(articleRow()));
        payload.set("sticker_records", array(sticker));
        payload.put("deleted_count", 1);

        ArticleWorkspaceService service = service();
        ArticleWorkspaceService.WorkspaceResult<ArticleRecordsVO> response =
                service.recordsResult(service.operationResult(Code.SUCCESS, payload));

        assertThat(response.success()).isTrue();
        ArticleRecordsVO data = response.data();
        assertThat(data.getRecords()).hasSize(1);
        assertThat(data.getStickerRecords()).hasSize(1);
        assertThat(data.getDeletedCount()).isEqualTo(1);
        assertThat(data.getStickerRecords().getFirst().getRecordKind()).isEqualTo("sticker");
        assertThat(data.getStickerRecords().getFirst().getRecordUrl()).isEqualTo("/stickers/9/publish");
    }

    @Test
    void operationResultConvertsRedirectToLowerCamelError() {
        ArticleWorkspaceService service = service();
        ArticleWorkspaceService.WorkspaceResult<ArticleDraftsVO> response =
                service.draftResult(service.operationResult(Code.NOT_OPERATE_OTHERS, OBJECT_MAPPER.createObjectNode(), "请先切换回对应公众号。"));

        assertThat(response.success()).isFalse();
        assertThat(response.data()).isNull();
        assertThat(response.code()).isEqualTo(Code.NOT_OPERATE_OTHERS);
    }

    private ArticleWorkspaceService service() {
        return new ArticleWorkspaceService(
                null,
                null,
                null,
                null,
                null,
                null
        );
    }

    private ObjectNode articleRow() {
        ObjectNode row = OBJECT_MAPPER.createObjectNode();
        row.put("id", 12L);
        row.put("title", "增长复盘");
        row.put("status", "draft");
        row.put("status_label", "草稿");
        row.put("updated_at", "2026-06-11 16:30:00");
        row.put("summary", "摘要");
        row.put("source_type", "hotspot");
        row.put("source_type_label", "热点写作");
        row.put("theme_name", "专业清爽");
        row.put("last_task_id", 7001L);
        row.put("published_media_id", "media-1");
        row.put("quality_label", "自然");
        row.put("composite_score", 88);
        row.put("quality_humanizer_summary", "表达自然");
        row.set("quality_humanizer_labels", array("自然", "有观点"));
        return row;
    }

    private ObjectNode draftQuota() {
        ObjectNode quota = OBJECT_MAPPER.createObjectNode();
        quota.putNull("limit");
        quota.put("unlimited", true);
        quota.put("open_drafts", 3);
        quota.put("pending_generations", 1);
        quota.put("used", 4);
        quota.putNull("remaining");
        return quota;
    }

    private ArrayNode array(Object... items) {
        ArrayNode array = OBJECT_MAPPER.createArrayNode();
        for (Object item : items) {
            array.add(valueNode(item));
        }
        return array;
    }

    private ObjectNode object(String key, Object value) {
        ObjectNode object = OBJECT_MAPPER.createObjectNode();
        object.set(key, valueNode(value));
        return object;
    }

    private JsonNode valueNode(Object value) {
        if (value instanceof JsonNode node) {
            return node;
        }
        return value == null ? OBJECT_MAPPER.getNodeFactory().nullNode() : OBJECT_MAPPER.valueToTree(value);
    }
}
