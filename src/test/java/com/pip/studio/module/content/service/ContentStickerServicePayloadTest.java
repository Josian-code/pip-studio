package com.pip.studio.module.content.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.code.Code;
import com.pip.studio.module.content.model.form.StickerPostCopyRegenerateForm;
import com.pip.studio.module.content.model.form.StickerPostImageGenerateForm;
import com.pip.studio.module.content.model.form.StickerPostPlanForm;
import com.pip.studio.module.content.model.vo.StickerPostCopyResultVO;
import com.pip.studio.module.content.model.vo.StickerPostImageResultVO;
import com.pip.studio.module.content.model.vo.StickerPostPlanResultVO;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ContentStickerServicePayloadTest {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    @Test
    void planRequestConvertsLowerCamelFormToInternalStickerProtocol() throws Exception {
        StickerPostPlanForm form = new StickerPostPlanForm();
        form.setSourceType("hotspot");
        form.setHotspotId("hot-1");
        form.setHotspotTitle("热点标题");
        form.setHotspotSummary("热点摘要");
        form.setTags(OBJECT_MAPPER.readTree("[\"AI\",\"增长\"]"));
        form.setSourceUrl("https://example.com/source");
        form.setLinkTitle("链接标题");
        form.setLinkSummary("链接摘要");
        form.setImageTitle("贴图标题");
        form.setImagePoints("观点一\n观点二");
        form.setUploadTitle("上传标题");
        form.setUploadText("上传正文");
        form.setKeyPoints("关键点");
        form.setRatio("1280:1707");
        form.setSizeLabel("竖版");
        form.setCaptionWords(120);
        form.setImageCount(2);
        form.setImageWidth(1280);
        form.setImageHeight(1707);
        form.setAutoGenerateImages(true);
        form.setPendingPlan(false);
        form.setCommandId(9001L);
        form.setContentItemId(7001L);
        form.setPublishPackageId(8001L);
        form.setSourceContentItemId(5001L);
        form.setUploadedImages(OBJECT_MAPPER.readTree("[{\"url\":\"/material/stickers/a.png\",\"mediaAssetId\":3001}]"));

        ContentStickerService.StickerPlanRequest request = service().planRequest(form);
        PayloadObject payload = service().planPayload(request);

        assertThat(request.sourceType()).isEqualTo("hotspot");
        assertThat(request.hotspotId()).isEqualTo("hot-1");
        assertThat(payload.string("source_type")).isEqualTo("hotspot");
        assertThat(payload.string("hotspot_id")).isEqualTo("hot-1");
        assertThat(payload.string("hotspot_title")).isEqualTo("热点标题");
        assertThat(payload.string("hotspot_summary")).isEqualTo("热点摘要");
        assertThat(payload.array("tags").string(0)).isEqualTo("AI");
        assertThat(payload.array("tags").string(1)).isEqualTo("增长");
        assertThat(payload.string("source_url")).isEqualTo("https://example.com/source");
        assertThat(payload.string("link_title")).isEqualTo("链接标题");
        assertThat(payload.string("link_summary")).isEqualTo("链接摘要");
        assertThat(payload.string("image_title")).isEqualTo("贴图标题");
        assertThat(payload.string("image_points")).isEqualTo("观点一\n观点二");
        assertThat(payload.string("upload_title")).isEqualTo("上传标题");
        assertThat(payload.string("upload_text")).isEqualTo("上传正文");
        assertThat(payload.string("key_points")).isEqualTo("关键点");
        assertThat(payload.string("ratio")).isEqualTo("1280:1707");
        assertThat(payload.string("size_label")).isEqualTo("竖版");
        assertThat(payload.integer("caption_words")).isEqualTo(120);
        assertThat(payload.integer("image_count")).isEqualTo(2);
        assertThat(payload.integer("image_width")).isEqualTo(1280);
        assertThat(payload.integer("image_height")).isEqualTo(1707);
        assertThat(payload.booleanObject("auto_generate_images")).isTrue();
        assertThat(payload.booleanObject("pending_plan")).isFalse();
        assertThat(payload.longValue("commandId")).isEqualTo(9001L);
        assertThat(payload.longValue("contentItemId")).isEqualTo(7001L);
        assertThat(payload.longValue("publishPackageId")).isEqualTo(8001L);
        assertThat(payload.longValue("sourceContentItemId")).isEqualTo(5001L);
        assertThat(payload.array("uploaded_images").object(0).longValue("mediaAssetId")).isEqualTo(3001L);
    }

    @Test
    void copyRequestSnakeizesNestedPlanPayload() throws Exception {
        StickerPostCopyRegenerateForm form = new StickerPostCopyRegenerateForm();
        form.setMode("caption");
        form.setPlan(OBJECT_MAPPER.readTree("""
                {
                  "titleCandidates": ["标题 A", "标题 B"],
                  "imagePlan": {
                    "imageCopy": "一张图讲清楚",
                    "nestedItems": [{"itemTitle": "第一张"}]
                  }
                }
                """));

        ContentStickerService.StickerCopyRequest request = service().copyRequest(form);
        PayloadObject payload = service().copyPayload(request);

        assertThat(request.mode()).isEqualTo("caption");
        assertThat(request.plan().get("title_candidates").get(0).asText()).isEqualTo("标题 A");
        assertThat(request.plan().get("image_plan").get("image_copy").asText()).isEqualTo("一张图讲清楚");
        assertThat(request.plan().get("image_plan").get("nested_items").get(0).get("item_title").asText()).isEqualTo("第一张");
        assertThat(payload.string("mode")).isEqualTo("caption");
        PayloadObject plan = payload.object("plan");
        assertThat(plan.array("title_candidates").string(0)).isEqualTo("标题 A");
        assertThat(plan.array("title_candidates").string(1)).isEqualTo("标题 B");
        assertThat(plan.object("image_plan").string("image_copy")).isEqualTo("一张图讲清楚");
        assertThat(plan.object("image_plan").array("nested_items").object(0).string("item_title")).isEqualTo("第一张");
    }

    @Test
    void imageRequestConvertsLowerCamelFormToInternalStickerProtocol() {
        StickerPostImageGenerateForm form = new StickerPostImageGenerateForm();
        form.setCommandId(9001L);
        form.setContentItemId(7001L);
        form.setPrompt("生成克制的运营贴图");
        form.setRatio("1280:1707");

        ContentStickerService.StickerImageRequest request = service().imageRequest(form);
        PayloadObject payload = service().imagePayload(request);

        assertThat(request.commandId()).isEqualTo(9001L);
        assertThat(request.contentItemId()).isEqualTo(7001L);
        assertThat(request.prompt()).isEqualTo("生成克制的运营贴图");
        assertThat(request.ratio()).isEqualTo("1280:1707");
        assertThat(payload.longValue("commandId")).isEqualTo(9001L);
        assertThat(payload.longValue("contentItemId")).isEqualTo(7001L);
        assertThat(payload.string("prompt")).isEqualTo("生成克制的运营贴图");
        assertThat(payload.string("ratio")).isEqualTo("1280:1707");
    }

    @Test
    void imageInputUsesExactStringAboveBrowserSafeIntegerAndKeepsOlderNumbers() {
        ContentStickerService service = service();

        assertThat(service.frozenStickerImageInput(700L, "prompt", "1280:1707")
                .path("contentItemId").isIntegralNumber()).isTrue();
        assertThat(service.frozenStickerImageInput(9_007_199_254_740_991L, "prompt", "1280:1707")
                .path("contentItemId").isIntegralNumber()).isTrue();
        assertThat(service.frozenStickerImageInput(9_007_199_254_740_993L, "prompt", "1280:1707")
                .path("contentItemId").textValue()).isEqualTo("9007199254740993");
    }

    @Test
    void imageFormAcceptsHighContentIdAsDecimalString() throws Exception {
        StickerPostImageGenerateForm form = OBJECT_MAPPER.readValue(
                "{\"contentItemId\":\"9007199254740993\",\"prompt\":\"prompt\",\"ratio\":\"1280:1707\"}",
                StickerPostImageGenerateForm.class);

        ContentStickerService.StickerImageRequest request = service().imageRequest(form);
        assertThat(request.contentItemId()).isEqualTo(9_007_199_254_740_993L);
        assertThat(service().imagePayload(request).longValue("contentItemId"))
                .isEqualTo(9_007_199_254_740_993L);
    }

    @Test
    void toPlanResultConvertsInternalPayloadToLowerCamelVo() {
        PayloadObject payload = new PayloadObject();
        PayloadObject plan = new PayloadObject();
        plan.put("image_copy", "增长不是玄学");
        payload.put("ok", true);
        payload.put("plan", plan);
        payload.put("command_id", 9001L);
        payload.put("content_item_id", 7001L);

        ContentStickerService service = service();
        ContentStickerService.StickerPostResult<StickerPostPlanResultVO> result = service
                .toPlanResult(service.operationResult(payload));

        assertThat(result.success()).isTrue();
        assertThat(result.payload().getOk()).isTrue();
        assertThat(result.payload().getPlan().get("imageCopy").asText()).isEqualTo("增长不是玄学");
        assertThat(result.payload().getCommandId()).isEqualTo(9001L);
        assertThat(result.payload().getContentItemId()).isEqualTo(7001L);
    }

    @Test
    void toImageResultConvertsInternalPayloadToLowerCamelVo() {
        PayloadObject payload = new PayloadObject();
        payload.put("ok", true);
        payload.put("url", "/material/stickers/a.png");
        payload.put("name", "a.png");
        payload.put("command_id", 9001L);
        payload.put("content_item_id", 7001L);
        payload.put("media_asset_id", 3001L);

        ContentStickerService service = service();
        ContentStickerService.StickerPostResult<StickerPostImageResultVO> result = service
                .toImageResult(service.operationResult(payload));

        assertThat(result.payload().getOk()).isTrue();
        assertThat(result.payload().getUrl()).isEqualTo("/material/stickers/a.png");
        assertThat(result.payload().getName()).isEqualTo("a.png");
        assertThat(result.payload().getCommandId()).isEqualTo(9001L);
        assertThat(result.payload().getContentItemId()).isEqualTo(7001L);
        assertThat(result.payload().getMediaAssetId()).isEqualTo("3001");
    }

    @Test
    void toCopyResultConvertsInternalPayloadToLowerCamelVo() {
        PayloadObject payload = new PayloadObject();
        PayloadArray titleCandidates = new PayloadArray();
        titleCandidates.add("标题 A");
        titleCandidates.add("标题 B");
        payload.put("ok", true);
        payload.put("title_candidates", titleCandidates);
        payload.put("text_prompt", "文案提示");
        payload.put("caption", "正文配文");
        payload.put("used_model", true);

        ContentStickerService service = service();
        ContentStickerService.StickerPostResult<StickerPostCopyResultVO> result = service
                .toCopyResult(service.operationResult(payload));

        assertThat(result.payload().getOk()).isTrue();
        assertThat(result.payload().getTitleCandidates()).containsExactly("标题 A", "标题 B");
        assertThat(result.payload().getTextPrompt()).isEqualTo("文案提示");
        assertThat(result.payload().getCaption()).isEqualTo("正文配文");
        assertThat(result.payload().getUsedModel()).isTrue();
    }

    @Test
    void actionMessageReadsStickerErrorMessage() {
        PayloadObject payload = new PayloadObject();
        payload.put("ok", false);
        payload.put("message", "请先绑定公众号，再生成贴图。");

        ContentStickerService service = service();

        ContentStickerService.StickerPostResult<StickerPostPlanResultVO> result =
                service.toPlanResult(service.operationResult(Code.STATUS_ERROR, payload));

        assertThat(result.success()).isFalse();
        assertThat(result.code()).isEqualTo(Code.STATUS_ERROR);
        assertThat(result.message()).isEqualTo(Code.STATUS_ERROR.getMessage());
    }

    private ContentStickerService service() {
        return new ContentStickerService(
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
}
