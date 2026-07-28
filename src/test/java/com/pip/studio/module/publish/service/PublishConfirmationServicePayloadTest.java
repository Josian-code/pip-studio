package com.pip.studio.module.publish.service;

import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.module.content.model.form.ArticleCoverGenerateForm;
import com.pip.studio.module.publish.model.vo.PublishCoverClearVO;
import com.pip.studio.module.publish.model.vo.PublishConfirmationVO;
import com.pip.studio.module.publish.model.vo.PublishSuggestionVO;
import com.pip.studio.module.publish.model.vo.PublishJobSubmitVO;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class PublishConfirmationServicePayloadTest {

    @Test
    void toPublishPageConvertsPublishPayloadToLowerCamelVo() {
        ObjectNode payload = object();
        payload.put("ok", true);
        payload.set("session", object("workspace_id", 101L));
        ObjectNode account = object();
        account.put("wechatAuthor", "作者");
        account.put("defaultTheme", "clean");
        payload.set("account", account);
        payload.set("article", article());
        payload.set("publish_requirements", requirements());
        payload.put("preview_doc", "<article>预览</article>");
        payload.put("cover_url", "http://localhost:19000/pip-studio/pipfile/101/publish/covers/2026/07/10/a.png");
        payload.set("title_candidates", array("标题 A", "标题 B"));
        payload.set("publishPackage", object("publishPackageId", 9001L));

        PublishConfirmationService service = service();
        PublishConfirmationVO response = service.toPublishPage(service.operationResult(payload));

        assertThat(response.getOk()).isTrue();
        assertThat(response.getSession().get("workspaceId").asLong()).isEqualTo(101L);
        assertThat(response.getAccount().get("wechatAuthor").asText()).isEqualTo("作者");
        assertThat(response.getAccount().get("defaultTheme").asText()).isEqualTo("clean");
        assertThat(response.getArticle().get("coverImagePath").asText()).isEqualTo("http://localhost:19000/pip-studio/pipfile/101/publish/covers/2026/07/10/a.png");
        assertThat(response.getArticle().get("coverUrl").asText()).isEqualTo("http://localhost:19000/pip-studio/pipfile/101/publish/covers/2026/07/10/a.png");
        assertThat(response.getArticle().get("sourcePayload").get("templateKey").asText()).isEqualTo("clean");
        assertThat(response.getPublishRequirements().get("accountName").asText()).isEqualTo("公众号");
        assertThat(response.getPublishRequirements().get("accountId").asLong()).isEqualTo(1L);
        assertThat(response.getPreviewDoc()).isEqualTo("<article>预览</article>");
        assertThat(response.getCoverUrl()).isEqualTo("http://localhost:19000/pip-studio/pipfile/101/publish/covers/2026/07/10/a.png");
        assertThat(response.getTitleCandidates()).containsExactly("标题 A", "标题 B");
        assertThat(response.getPublishPackage().get("publishPackageId").asLong()).isEqualTo(9001L);
    }

    @Test
    void toSuggestionConvertsTitleCandidatesToLowerCamelVo() {
        ObjectNode payload = object();
        payload.put("ok", true);
        payload.set("title_candidates", array("标题 A"));
        payload.put("summary", "摘要 A");

        PublishConfirmationService service = service();
        PublishSuggestionVO response = service.toSuggestion(service.operationResult(payload));

        assertThat(response.getOk()).isTrue();
        assertThat(response.getTitleCandidates()).containsExactly("标题 A");
        assertThat(response.getSummary()).isEqualTo("摘要 A");
    }

    @Test
    void toCoverClearAndTaskSubmitConvertProtocolKeys() {
        ObjectNode clearPayload = object();
        clearPayload.put("ok", true);
        clearPayload.put("message", "封面已删除");
        clearPayload.put("cover_url", "");

        PublishConfirmationService service = service();
        PublishCoverClearVO clear = service.toCoverClear(service.operationResult(clearPayload));

        assertThat(clear.getOk()).isTrue();
        assertThat(clear.getMessage()).isEqualTo("封面已删除");
        assertThat(clear.getCoverUrl()).isEmpty();

        ObjectNode taskPayload = object();
        taskPayload.put("ok", true);
        taskPayload.put("message", "封面生成任务已提交。");
        taskPayload.put("task_id", 7001L);

        PublishJobSubmitVO task = service.toTaskSubmit(service.operationResult(taskPayload));

        assertThat(task.getOk()).isTrue();
        assertThat(task.getTaskId()).isEqualTo(7001L);
    }

    @Test
    void coverGenerateRequestConvertsFormToTypedInternalRequest() {
        ArticleCoverGenerateForm form = new ArticleCoverGenerateForm();
        form.setTitle("发布标题");
        form.setPromptHint("科技感封面");

        PublishConfirmationService.CoverGenerateRequest request = service().coverGenerateRequest(form);

        assertThat(request.title()).isEqualTo("发布标题");
        assertThat(request.promptHint()).isEqualTo("科技感封面");
    }

    @Test
    void actionMessageReadsPublishErrorMessage() {
        ObjectNode payload = object();
        payload.put("ok", false);
        payload.put("message", "文章不存在。");

        PublishConfirmationService service = service();

        assertThat(service.actionMessage(service.operationResult(payload))).isEqualTo("文章不存在。");
    }

    @Test
    void failureTypedResultUsesCodeAndMessageNotFailurePayload() {
        PublishConfirmationService.PublishResult<PublishConfirmationVO> result = service().publishPage((Long) null, 1L);

        assertThat(result.code()).isEqualTo(Code.USER_NOT_FOUND);
        assertThat(result.message()).isEqualTo(Code.USER_NOT_FOUND.getMessage());
        assertThat(result.payload()).isNull();
    }

    @Test
    void parsesPublishTextArrayWithJacksonBoundary() {
        assertThat(PublishPayloads.parseTextArray("[\"AI\", \"增长\", \"\", 9]"))
                .containsExactly("AI", "增长", "9");
        assertThat(PublishPayloads.parseTextArray("{\"unexpected\":true}")).isEmpty();
        assertThat(PublishPayloads.parseTextArray("not-json")).isEmpty();
    }

    private PublishConfirmationService service() {
        return new PublishConfirmationService(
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
        ObjectNode article = object();
        article.put("id", 12L);
        article.put("title", "标题");
        article.put("cover_image_path", "http://localhost:19000/pip-studio/pipfile/101/publish/covers/2026/07/10/a.png");
        article.put("cover_url", "http://localhost:19000/pip-studio/pipfile/101/publish/covers/2026/07/10/a.png");
        article.set("source_payload", object("template_key", "clean"));
        return article;
    }

    private ObjectNode requirements() {
        ObjectNode requirements = object();
        requirements.put("ready", true);
        requirements.set("blockers", array());
        requirements.put("message", "当前公众号已经具备草稿箱发布条件。");
        requirements.put("account_name", "公众号");
        requirements.put("account_id", 1L);
        return requirements;
    }

    private ArrayNode array(Object... items) {
        ArrayNode array = JsonNodeFactory.instance.arrayNode();
        for (Object item : items) {
            if (item instanceof Long longValue) {
                array.add(longValue);
            } else if (item instanceof Integer intValue) {
                array.add(intValue);
            } else if (item instanceof Boolean booleanValue) {
                array.add(booleanValue);
            } else if (item instanceof ObjectNode node) {
                array.add(node);
            } else {
                array.add(String.valueOf(item));
            }
        }
        return array;
    }

    private ObjectNode object() {
        return JsonNodeFactory.instance.objectNode();
    }

    private ObjectNode object(String key, Object value) {
        ObjectNode object = object();
        setValue(object, key, value);
        return object;
    }

    private void setValue(ObjectNode object, String key, Object value) {
        if (value instanceof Long longValue) {
            object.put(key, longValue);
        } else if (value instanceof Integer intValue) {
            object.put(key, intValue);
        } else if (value instanceof Boolean booleanValue) {
            object.put(key, booleanValue);
        } else if (value instanceof ObjectNode node) {
            object.set(key, node);
        } else if (value instanceof ArrayNode node) {
            object.set(key, node);
        } else {
            object.put(key, String.valueOf(value));
        }
    }
}
