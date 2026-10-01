package com.pip.studio.module.content.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.account.model.dto.PlatformAccountShellDTO;
import com.pip.studio.module.content.model.form.ArticleGenerationForm;
import com.pip.studio.module.content.model.vo.ArticleGenerationTaskVO;
import com.pip.studio.module.execution.model.dto.CommandRefDTO;
import com.pip.studio.module.execution.service.CommandService;
import com.pip.studio.module.user.model.dto.UserRefDTO;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ContentGenerationServicePayloadTest {

    private static final JsonNodeFactory JSON = JsonNodeFactory.instance;

    @Test
    void generationFieldsConvertsLowerCamelFormToInternalGenerationProtocol() {
        ArticleGenerationForm form = new ArticleGenerationForm();
        form.setSourceType("hotspot");
        form.setCustomTitle("增长选题");
        form.setHotspotId("101");
        form.setHotspotTitle("热点标题");
        form.setHotspotSource("wechat");
        form.setHotspotUrl("https://example.com/hot");
        form.setHotspotSummary("热点摘要");
        form.setHotspotPublishedAt("2026-06-11");
        form.setHotspotTags("增长,运营");
        form.setHotspotItemId("hotspot-101");
        form.setHotspotTopicId("topic-7");
        form.setExpansionId("expansion-9");
        form.setExpansionItemId("expansion-item-3");
        form.setContentForm("深度图文");
        form.setCoreViewpoint("核心观点");
        form.setOutline("[\"先讲事件\"]");
        form.setReferenceLinks("[\"https://example.com/ref\"]");
        form.setRiskTips("[\"风险提示\"]");
        form.setTargetAccountId("account-1");
        form.setTargetPlatformKey("wechat");
        form.setSourceUrl("https://example.com/source");
        form.setSourceExcerptManual("人工摘录");
        form.setKeywords("增长,私域");
        form.setThemeName("professional-clean");
        form.setTemplateScope("system");
        form.setTemplateKind("system_theme");
        form.setTemplateKey("professional-clean");
        form.setTemplateLabel("专业清爽");
        form.setContentFormat("html");
        form.setWordCountRange("2000-3000");
        form.setRunQualityCheck("1");
        form.setFollowEnabled("0");
        form.setRiskMode("auto");
        form.setFollowText("关注提示");
        form.setRiskText("风险提示");
        form.setCommandId(9001L);

        Map<String, String> fields = service().generationFields(form);

        assertThat(fields).containsEntry("source_type", "hotspot");
        assertThat(fields).containsEntry("custom_title", "增长选题");
        assertThat(fields).containsEntry("hotspot_id", "101");
        assertThat(fields).containsEntry("hotspot_title", "热点标题");
        assertThat(fields).containsEntry("hotspot_source", "wechat");
        assertThat(fields).containsEntry("hotspot_url", "https://example.com/hot");
        assertThat(fields).containsEntry("hotspot_summary", "热点摘要");
        assertThat(fields).containsEntry("hotspot_published_at", "2026-06-11");
        assertThat(fields).containsEntry("hotspot_tags", "增长,运营");
        assertThat(fields).containsEntry("hotspot_item_id", "hotspot-101");
        assertThat(fields).containsEntry("hotspot_topic_id", "topic-7");
        assertThat(fields).containsEntry("expansion_id", "expansion-9");
        assertThat(fields).containsEntry("expansion_item_id", "expansion-item-3");
        assertThat(fields).containsEntry("content_form", "深度图文");
        assertThat(fields).containsEntry("core_viewpoint", "核心观点");
        assertThat(fields).containsEntry("outline", "[\"先讲事件\"]");
        assertThat(fields).containsEntry("reference_links", "[\"https://example.com/ref\"]");
        assertThat(fields).containsEntry("risk_tips", "[\"风险提示\"]");
        assertThat(fields).containsEntry("target_account_id", "account-1");
        assertThat(fields).containsEntry("target_platform_key", "wechat");
        assertThat(fields).containsEntry("source_url", "https://example.com/source");
        assertThat(fields).containsEntry("source_excerpt_manual", "人工摘录");
        assertThat(fields).containsEntry("theme_name", "professional-clean");
        assertThat(fields).containsEntry("template_scope", "system");
        assertThat(fields).containsEntry("template_kind", "system_theme");
        assertThat(fields).containsEntry("template_key", "professional-clean");
        assertThat(fields).containsEntry("template_label", "专业清爽");
        assertThat(fields).containsEntry("content_format", "html");
        assertThat(fields).containsEntry("word_count_range", "2000-3000");
        assertThat(fields).containsEntry("run_quality_check", "1");
        assertThat(fields).containsEntry("follow_enabled", "0");
        assertThat(fields).containsEntry("risk_mode", "auto");
        assertThat(fields).containsEntry("follow_text", "关注提示");
        assertThat(fields).containsEntry("risk_text", "风险提示");
        assertThat(fields).containsEntry("commandId", "9001");
    }

    @Test
    void toTaskConvertsGenerationResultToLowerCamelVo() {
        ObjectNode payload = objectNode();
        payload.put("ok", true);
        payload.put("taskId", 1201L);
        payload.put("commandId", 9001L);

        ContentGenerationService service = service();
        ArticleGenerationTaskVO response = service.toTask(service.operationResult(Code.SUCCESS, payload));

        assertThat(response.getOk()).isTrue();
        assertThat(response.getTaskId()).isEqualTo(1201L);
        assertThat(response.getCommandId()).isEqualTo(9001L);
    }

    @Test
    void actionMessageReadsGenerationErrorMessage() {
        ContentGenerationService service = service();
        ContentGenerationService.GenerationOperationResult result = service.operationResult(Code.ACCOUNT_NOT_BOUND, objectNode(), "请先绑定平台账号，再发起写作。");

        assertThat(service.operationMessage(result)).isEqualTo("请先绑定平台账号，再发起写作。");
        assertThat(service.toTask(result).getOk()).isFalse();
        assertThat(service.toTask(result).getMessage()).isBlank();
    }

    @Test
    void parsesContentTextArrayWithJacksonBoundary() {
        assertThat(ContentPayloads.parseTextArray("[\"AI\", \"内容\", \"\", 8]"))
                .containsExactly("AI", "内容", "8");
        assertThat(ContentPayloads.parseTextArray("{\"unexpected\":true}")).isEmpty();
        assertThat(ContentPayloads.parseTextArray("not-json")).isEmpty();
    }

    @Test
    void buildGenerationPayloadStoresUploadExcerptWithoutLocalFilePath() throws Exception {
        MockMultipartFile file = new MockMultipartFile(
                "file",
                "source.md",
                "text/markdown",
                "上传正文第一段\n\n上传正文第二段".getBytes(StandardCharsets.UTF_8)
        );

        PayloadObject payload = invokeBuildGenerationPayload(new LinkedHashMap<>(), file);

        assertThat(payload.get("file_name").asText()).isEqualTo("source.md");
        assertThat(payload.get("source_excerpt").asText()).contains("上传正文第一段", "上传正文第二段");
        assertThat(payload.has("file_path")).isFalse();
    }

    @Test
    void buildGenerationPayloadRejectsNonTextUploadAsMissingExcerpt() throws Exception {
        MockMultipartFile file = new MockMultipartFile(
                "file",
                "source.png",
                "image/png",
                "binary".getBytes(StandardCharsets.UTF_8)
        );

        PayloadObject payload = invokeBuildGenerationPayload(new LinkedHashMap<>(), file);

        assertThat(payload.get("file_name").asText()).isEqualTo("source.png");
        assertThat(payload.get("source_excerpt").asText()).isEmpty();
        assertThat(payload.has("file_path")).isFalse();
    }

    @Test
    void buildGenerationPayloadKeepsHotspotExpansionCreationContext() throws Exception {
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("hotspot_item_id", "hotspot-101");
        fields.put("hotspot_topic_id", "topic-7");
        fields.put("expansion_id", "expansion-9");
        fields.put("expansion_item_id", "expansion-item-3");
        fields.put("hotspot_title", "AI 搜索产品为什么突然升温");
        fields.put("content_form", "深度图文");
        fields.put("core_viewpoint", "搜索入口正在从关键词转向任务结果。");
        fields.put("outline", "[\"先讲事件\", \"再讲产业变化\"]");
        fields.put("reference_links", "[\"https://example.com/a\", \"https://example.com/b\"]");
        fields.put("risk_tips", "[\"避免把产品发布写成确定性投资建议\"]");
        fields.put("target_account_id", "account-1");
        fields.put("target_platform_key", "wechat");

        PayloadObject payload = invokeBuildGenerationPayload(fields, null);

        assertThat(payload.get("hotspot_item_id").asText()).isEqualTo("hotspot-101");
        assertThat(payload.get("hotspot_topic_id").asText()).isEqualTo("topic-7");
        assertThat(payload.get("expansion_id").asText()).isEqualTo("expansion-9");
        assertThat(payload.get("expansion_item_id").asText()).isEqualTo("expansion-item-3");
        assertThat(payload.get("content_form").asText()).isEqualTo("深度图文");
        assertThat(payload.get("core_viewpoint").asText()).isEqualTo("搜索入口正在从关键词转向任务结果。");
        assertThat(payload.array("outline")).extracting(JsonNode::asText).containsExactly("先讲事件", "再讲产业变化");
        assertThat(payload.array("reference_links")).extracting(JsonNode::asText).containsExactly("https://example.com/a", "https://example.com/b");
        assertThat(payload.array("risk_tips")).extracting(JsonNode::asText).containsExactly("避免把产品发布写成确定性投资建议");
        assertThat(payload.get("target_account_id").asText()).isEqualTo("account-1");
        assertThat(payload.get("target_platform_key").asText()).isEqualTo("wechat");
    }

    @Test
    void sourceBriefIncludesHotspotExpansionCreationContext() throws Exception {
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("hotspot_item_id", "hotspot-101");
        fields.put("expansion_id", "expansion-9");
        fields.put("expansion_item_id", "expansion-item-3");
        fields.put("hotspot_title", "AI 搜索产品为什么突然升温");
        fields.put("content_form", "深度图文");
        fields.put("core_viewpoint", "搜索入口正在从关键词转向任务结果。");
        fields.put("outline", "[\"先讲事件\", \"再讲产业变化\"]");
        fields.put("reference_links", "[\"https://example.com/a\", \"https://example.com/b\"]");
        fields.put("risk_tips", "[\"避免把产品发布写成确定性投资建议\"]");

        PayloadObject payload = invokeBuildGenerationPayload(fields, null);
        String brief = invokeSourceBrief("hotspot_expansion", payload);

        assertThat(brief)
                .contains("热点拓展ID：expansion-9")
                .contains("选题包ID：expansion-item-3")
                .contains("内容形式：深度图文")
                .contains("核心观点：搜索入口正在从关键词转向任务结果。")
                .contains("创作大纲")
                .contains("- 先讲事件")
                .contains("- 再讲产业变化")
                .contains("引用链接")
                .contains("- https://example.com/a")
                .contains("风险提示")
                .contains("- 避免把产品发布写成确定性投资建议");
    }

    @Test
    void legacyArticleCommandMustMatchOperatorTypeAndBoundAccount() {
        for (var original : new CommandRefDTO[] {
                oldCommand(8L, "content.generate_article", 200L),
                oldCommand(9L, "content.generate_sticker_post", 200L),
                oldCommand(9L, "content.generate_article", 201L)
        }) {
            CommandService commands = mock(CommandService.class);
            when(commands.requireCommandRef(100L, 900L)).thenReturn(original);

            assertThatThrownBy(() -> invokeOriginalArticleCommand(commands))
                    .isInstanceOf(BusinessException.class)
                    .extracting("codeInt").isEqualTo(Code.COMMAND_NOT_FOUND.getCode());
            verify(commands).requireCommandRef(100L, 900L);
        }
    }

    @Test
    void matchingLegacyArticleCommandKeepsOriginalIdentity() throws Exception {
        CommandService commands = mock(CommandService.class);
        CommandRefDTO original = oldCommand(9L, "content.generate_article", 200L);
        when(commands.requireCommandRef(100L, 900L)).thenReturn(original);

        assertThat(invokeOriginalArticleCommand(commands)).isSameAs(original);
        verify(commands).requireCommandRef(100L, 900L);
    }

    @Test
    void webArticleCommandRejectsChangedIntentBeforeEnqueue() {
        PayloadObject payload = new PayloadObject();
        payload.put("custom_title", "原主题");
        payload.put("content_format", "html");
        var command = webCommand("""
                {"sourceType":"title","contentFormat":"html","customTitle":"原主题","hasFile":false}
                """);
        verifyArticleRequest(command, "title", payload);

        payload.put("custom_title", "另一个主题");
        assertThatThrownBy(() -> verifyArticleRequest(command, "title", payload))
                .isInstanceOf(BusinessException.class)
                .extracting("codeInt").isEqualTo(Code.COMMAND_STATUS_INVALID.getCode());
    }

    @Test
    void serverArticleCommandHashRejectsChangedAttachmentExcerpt() {
        PayloadObject payload = new PayloadObject();
        payload.put("file_name", "material.txt");
        payload.put("source_excerpt", "原始资料");
        payload.put("content_format", "html");
        String requestJson = ReflectionTestUtils.invokeMethod(service(), "articleGenerationCommandRequestJson",
                PlatformAccountShellDTO.builder().id(200L).build(), "file", payload);
        var command = webCommand(requestJson);
        verifyArticleRequest(command, "file", payload);

        assertThatThrownBy(() -> verifyArticleRequest(command, "title", payload))
                .isInstanceOf(BusinessException.class)
                .extracting("codeInt").isEqualTo(Code.COMMAND_STATUS_INVALID.getCode());
        payload.put("source_excerpt", "替换资料");
        assertThatThrownBy(() -> verifyArticleRequest(command, "file", payload))
                .isInstanceOf(BusinessException.class)
                .extracting("codeInt").isEqualTo(Code.COMMAND_STATUS_INVALID.getCode());
    }

    @Test
    void serverArticleCommandHashRejectsChangedFileBytesWithSameVisibleExcerpt() {
        var first = (PayloadObject) ReflectionTestUtils.invokeMethod(service(), "buildGenerationPayload",
                Map.of("content_format", "html"), new MockMultipartFile(
                        "file", "material.pdf", "application/pdf", new byte[] {1, 2, 3}));
        var changed = (PayloadObject) ReflectionTestUtils.invokeMethod(service(), "buildGenerationPayload",
                Map.of("content_format", "html"), new MockMultipartFile(
                        "file", "material.pdf", "application/pdf", new byte[] {1, 2, 4}));
        assertThat(first.get("source_excerpt")).isEqualTo(changed.get("source_excerpt"));
        assertThat(first.get("file_sha256")).isNotEqualTo(changed.get("file_sha256"));
        String requestJson = ReflectionTestUtils.invokeMethod(service(), "articleGenerationCommandRequestJson",
                PlatformAccountShellDTO.builder().id(200L).build(), "file", first);
        verifyArticleRequest(webCommand(requestJson), "file", first);
        assertThatThrownBy(() -> verifyArticleRequest(webCommand(requestJson), "file", changed))
                .isInstanceOf(BusinessException.class)
                .extracting("codeInt").isEqualTo(Code.COMMAND_STATUS_INVALID.getCode());
    }

    @Test
    void webArticleCommandRejectsChangedReferenceAndKeywordLists() {
        PayloadObject payload = new PayloadObject();
        payload.put("content_format", "html");
        payload.put("reference_links", new PayloadArray().add("https://example.com/a"));
        payload.put("keywords", new PayloadArray().add("教育"));
        var command = webCommand("""
                {"sourceType":"title","contentFormat":"html",
                 "referenceLinks":"[\\"https://example.com/a\\"]","keywords":"教育"}
                """);
        verifyArticleRequest(command, "title", payload);
        payload.put("reference_links", new PayloadArray().add("https://example.com/b"));
        assertThatThrownBy(() -> verifyArticleRequest(command, "title", payload))
                .isInstanceOf(BusinessException.class)
                .extracting("codeInt").isEqualTo(Code.COMMAND_STATUS_INVALID.getCode());
        payload.put("reference_links", new PayloadArray().add("https://example.com/a"));
        payload.put("keywords", new PayloadArray().add("金融"));
        assertThatThrownBy(() -> verifyArticleRequest(command, "title", payload))
                .isInstanceOf(BusinessException.class)
                .extracting("codeInt").isEqualTo(Code.COMMAND_STATUS_INVALID.getCode());
    }

    @Test
    void incompleteWebCommandAndChangedAttachmentPresenceFailClosed() {
        PayloadObject payload = new PayloadObject();
        payload.put("content_format", "html");
        assertThatThrownBy(() -> verifyArticleRequest(webCommand("{}"), "file", payload))
                .isInstanceOf(BusinessException.class)
                .extracting("codeInt").isEqualTo(Code.COMMAND_STATUS_INVALID.getCode());
        assertThatThrownBy(() -> verifyArticleRequest(webCommand("""
                {"sourceType":"file","contentFormat":"html","hasFile":true}
                """), "file", payload))
                .isInstanceOf(BusinessException.class)
                .extracting("codeInt").isEqualTo(Code.COMMAND_STATUS_INVALID.getCode());
    }

    @Test
    void oldWebCommandCannotRestartWithUnverifiableAttachmentBytes() {
        PayloadObject payload = new PayloadObject();
        payload.put("file_name", "material.txt");
        payload.put("source_excerpt", "可见摘录");
        payload.put("content_format", "html");
        assertThatThrownBy(() -> verifyArticleRequest(webCommand("""
                {"sourceType":"file","contentFormat":"html","hasFile":true}
                """), "file", payload))
                .isInstanceOf(BusinessException.class)
                .extracting("codeInt").isEqualTo(Code.COMMAND_STATUS_INVALID.getCode());
        assertThatThrownBy(() -> verifyArticleRequest(webCommand("""
                {"sourceType":"title","contentFormat":"html","hasFile":false}
                """), "title", payload))
                .isInstanceOf(BusinessException.class)
                .extracting("codeInt").isEqualTo(Code.COMMAND_STATUS_INVALID.getCode());
    }

    @Test
    void assistantCommandWithoutFrozenGenerationInputCannotEnqueue() {
        PayloadObject payload = new PayloadObject();
        payload.put("content_format", "html");
        var command = new CommandRefDTO(900L, 100L, 9L, 200L, "content.generate_article", "assistant", "",
                "approved", false, "normal", null,
                "{\"assistantTurnId\":41,\"assistantIntent\":\"creation\",\"arguments\":{\"title\":\"原主题\"}}",
                null, "{}", null, null, null, null, "trace", null, null, "{}");

        assertThatThrownBy(() -> verifyArticleRequest(command, "title", payload))
                .isInstanceOf(BusinessException.class)
                .extracting("codeInt").isEqualTo(Code.COMMAND_STATUS_INVALID.getCode());
    }

    private void verifyArticleRequest(CommandRefDTO command, String sourceType, PayloadObject payload) {
        ReflectionTestUtils.invokeMethod(service(), "requireMatchingArticleCommandRequest", command, sourceType, payload);
    }

    private CommandRefDTO webCommand(String requestJson) {
        return new CommandRefDTO(900L, 100L, 9L, 200L, "content.generate_article", "web", "",
                "approved", false, "normal", null, requestJson, null, "{}", null, null, null, null,
                "trace", null, null, "{}");
    }

    private CommandRefDTO oldCommand(Long operatorId, String type, Long accountId) {
        return new CommandRefDTO(900L, 100L, operatorId, accountId, type, "web", "",
                "approved", false, "normal", null, "{}", null, "{}", null, null, null, null,
                "trace", null, null, "{}");
    }

    private CommandRefDTO invokeOriginalArticleCommand(CommandService commands) throws Exception {
        var service = service();
        ReflectionTestUtils.setField(service, "commandApplicationService", commands);
        Method method = ContentGenerationService.class.getDeclaredMethod("commandFromFields",
                UserRefDTO.class, PlatformAccountShellDTO.class, Long.class, Map.class);
        method.setAccessible(true);
        try {
            return (CommandRefDTO) method.invoke(service, new UserRefDTO(9L, "owner", ""),
                    PlatformAccountShellDTO.builder().id(200L).build(), 100L, Map.of("commandId", "900"));
        } catch (InvocationTargetException error) {
            if (error.getCause() instanceof RuntimeException failure) throw failure;
            throw error;
        }
    }

    private ContentGenerationService service() {
        return new ContentGenerationService(
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                new ArticleRewriteCasebookService(),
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

    private PayloadObject invokeBuildGenerationPayload(Map<String, String> fields, MockMultipartFile file) throws Exception {
        Method method = ContentGenerationService.class.getDeclaredMethod("buildGenerationPayload", Map.class, org.springframework.web.multipart.MultipartFile.class);
        method.setAccessible(true);
        return (PayloadObject) method.invoke(service(), fields, file);
    }

    private String invokeSourceBrief(String sourceType, PayloadObject payload) throws Exception {
        Method method = ContentGenerationService.class.getDeclaredMethod("sourceBrief", String.class, PayloadObject.class);
        method.setAccessible(true);
        return (String) method.invoke(service(), sourceType, payload);
    }

    private ObjectNode objectNode() {
        return JSON.objectNode();
    }
}
