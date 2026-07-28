package com.pip.studio.module.publish.service;

import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.module.publish.model.form.WechatStickerPostDraftForm;
import com.pip.studio.module.publish.model.form.WechatStickerPostDraftImageForm;
import com.pip.studio.module.publish.model.vo.WechatPublishActionVO;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class WechatPublishSubmissionServicePayloadTest {

    @Test
    void stickerDraftPayloadConvertsFormToInternalProtocol() {
        WechatStickerPostDraftImageForm image = new WechatStickerPostDraftImageForm();
        image.setUrl("/material/stickers/a.png");
        image.setName("a.png");
        WechatStickerPostDraftForm form = new WechatStickerPostDraftForm();
        form.setCommandId(701L);
        form.setContentItemId(801L);
        form.setTitle("贴图标题");
        form.setContent("正文");
        form.setCaption("文案");
        form.setSourceType("hotspot");
        form.setHotspotId("h-1");
        form.setHotspotTitle("热点标题");
        form.setImages(List.of(image));

        WechatPublishSubmissionService.StickerDraftRequest request = service().stickerDraftRequest(form);
        ObjectNode payload = service().stickerDraftPayload(request);

        assertThat(request.commandId()).isEqualTo(701L);
        assertThat(request.contentItemId()).isEqualTo(801L);
        assertThat(request.title()).isEqualTo("贴图标题");
        assertThat(request.images()).hasSize(1);
        assertThat(request.images().getFirst().url()).isEqualTo("/material/stickers/a.png");
        assertThat(payload.path("commandId").asLong()).isEqualTo(701L);
        assertThat(payload.path("contentItemId").asLong()).isEqualTo(801L);
        assertThat(payload.path("title").asText()).isEqualTo("贴图标题");
        assertThat(payload.path("content").asText()).isEqualTo("正文");
        assertThat(payload.path("caption").asText()).isEqualTo("文案");
        assertThat(payload.path("sourceType").asText()).isEqualTo("hotspot");
        assertThat(payload.path("hotspotId").asText()).isEqualTo("h-1");
        assertThat(payload.path("hotspotTitle").asText()).isEqualTo("热点标题");
        assertThat(payload.path("images").path(0).path("url").asText()).isEqualTo("/material/stickers/a.png");
        assertThat(payload.path("images").path(0).path("name").asText()).isEqualTo("a.png");
    }

    @Test
    void toWechatPublishActionVoConvertsMixedProtocolPayload() {
        ObjectNode payload = JsonNodeFactory.instance.objectNode();
        payload.put("ok", true);
        payload.put("message", "发布任务已提交。");
        payload.put("task_id", 9001L);
        payload.put("publish_package_id", 3001L);
        payload.put("commandId", 701L);
        payload.put("commandStatus", "approved");
        payload.put("requiresConfirmation", false);
        payload.put("riskLevel", "high");
        payload.put("nextAction", "none");
        payload.set("publish_requirements", requirements());
        payload.put("media_id", "wechat-media-id");
        payload.put("image_count", 2);
        payload.put("content_item_id", 801L);

        WechatPublishActionVO response = service().toWechatPublishActionVO(payload);

        assertThat(response.getOk()).isTrue();
        assertThat(response.getMessage()).isEqualTo("发布任务已提交。");
        assertThat(response.getTaskId()).isEqualTo(9001L);
        assertThat(response.getPublishPackageId()).isEqualTo(3001L);
        assertThat(response.getCommandId()).isEqualTo(701L);
        assertThat(response.getCommandStatus()).isEqualTo("approved");
        assertThat(response.getRequiresConfirmation()).isFalse();
        assertThat(response.getRiskLevel()).isEqualTo("high");
        assertThat(response.getNextAction()).isEqualTo("none");
        assertThat(response.getPublishRequirements().getReady()).isTrue();
        assertThat(response.getPublishRequirements().getBlockers()).containsExactly("缺 AppID");
        assertThat(response.getPublishRequirements().getAccountName()).isEqualTo("公众号");
        assertThat(response.getPublishRequirements().getAccountId()).isEqualTo(1L);
        assertThat(response.getMediaId()).isEqualTo("wechat-media-id");
        assertThat(response.getImageCount()).isEqualTo(2);
        assertThat(response.getContentItemId()).isEqualTo(801L);
    }

    @Test
    void failureTypedResultUsesCodeAndMessageNotFailurePayload() {
        WechatPublishSubmissionService.WechatPublishResult result = service()
                .submitArticleDraftAction((Long) null, 1L, "标题", "摘要", null, null);

        assertThat(result.code()).isEqualTo(Code.USER_NOT_FOUND);
        assertThat(result.message()).isEqualTo(Code.USER_NOT_FOUND.getMessage());
        assertThat(result.payload().getOk()).isNull();
        assertThat(result.payload().getMessage()).isBlank();
    }

    private WechatPublishSubmissionService service() {
        return new WechatPublishSubmissionService(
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

    private ObjectNode requirements() {
        ObjectNode requirements = JsonNodeFactory.instance.objectNode();
        ArrayNode blockers = JsonNodeFactory.instance.arrayNode();
        blockers.add("缺 AppID");
        requirements.put("ready", true);
        requirements.set("blockers", blockers);
        requirements.put("message", "发布条件正常");
        requirements.put("account_name", "公众号");
        requirements.put("account_id", 1L);
        return requirements;
    }
}
