package com.pip.studio.module.ai.service;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.ai.model.form.ModelCatalogFetchForm;
import com.pip.studio.module.external.ai.client.ModelCatalogClient;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

class ModelCatalogFetchServiceTest {

    private final ModelCatalogFetchService service = new ModelCatalogFetchService(mock(ModelCatalogClient.class));

    @Test
    void modelEndpointCandidatesPreferOpenAiCompatibleModelsEndpoint() {
        ModelCatalogFetchForm form = new ModelCatalogFetchForm();

        assertThat(service.modelEndpointCandidates(form, "https://api.siliconflow.cn"))
                .containsExactly("https://api.siliconflow.cn/v1/models");
    }

    @Test
    void modelEndpointCandidatesTrimTrailingSlashLikeCcSwitch() {
        ModelCatalogFetchForm form = new ModelCatalogFetchForm();

        assertThat(service.modelEndpointCandidates(form, "https://api.example.com/"))
                .containsExactly("https://api.example.com/v1/models");
    }

    @Test
    void modelEndpointCandidatesUseModelsWhenBaseUrlEndsWithV1() {
        ModelCatalogFetchForm form = new ModelCatalogFetchForm();

        assertThat(service.modelEndpointCandidates(form, "https://api.example.com/v1"))
                .containsExactly("https://api.example.com/v1/models");
    }

    @Test
    void modelEndpointCandidatesUseModelsWhenBaseUrlEndsWithVersionSegment() {
        ModelCatalogFetchForm form = new ModelCatalogFetchForm();

        assertThat(service.modelEndpointCandidates(form, "https://open.bigmodel.cn/api/coding/paas/v4"))
                .containsExactly(
                        "https://open.bigmodel.cn/api/coding/paas/v4/models",
                        "https://open.bigmodel.cn/api/coding/paas/v4/v1/models"
                );
    }

    @Test
    void modelEndpointCandidatesDeriveEndpointFromFullUrl() {
        ModelCatalogFetchForm form = new ModelCatalogFetchForm();
        form.setFullUrl(true);

        assertThat(service.modelEndpointCandidates(form, "https://api.example.test/v1/chat/completions"))
                .containsExactly("https://api.example.test/v1/models");
    }

    @Test
    void modelEndpointCandidatesKeepV1FallbackForNonV1VersionSegment() {
        ModelCatalogFetchForm form = new ModelCatalogFetchForm();

        assertThat(service.modelEndpointCandidates(form, "https://api.z.ai/api/coding/paas/v4"))
                .containsExactly(
                        "https://api.z.ai/api/coding/paas/v4/models",
                        "https://api.z.ai/api/coding/paas/v4/v1/models"
                );
    }

    @Test
    void modelEndpointCandidatesUseV1ModelsWhenPathIsNotVersionSegment() {
        ModelCatalogFetchForm form = new ModelCatalogFetchForm();

        assertThat(service.modelEndpointCandidates(form, "https://openrouter.ai/api"))
                .containsExactly("https://openrouter.ai/api/v1/models");
    }

    @Test
    void modelEndpointCandidatesStripAnthropicCompatibilitySuffix() {
        ModelCatalogFetchForm form = new ModelCatalogFetchForm();

        assertThat(service.modelEndpointCandidates(form, "https://api.deepseek.com/anthropic"))
                .containsExactly(
                        "https://api.deepseek.com/anthropic/v1/models",
                        "https://api.deepseek.com/v1/models",
                        "https://api.deepseek.com/models"
                );
    }

    @Test
    void modelEndpointCandidatesKeepLongestCompatibilitySuffix() {
        ModelCatalogFetchForm form = new ModelCatalogFetchForm();

        assertThat(service.modelEndpointCandidates(form, "https://api.z.ai/api/anthropic"))
                .containsExactly(
                        "https://api.z.ai/api/anthropic/v1/models",
                        "https://api.z.ai/v1/models",
                        "https://api.z.ai/models"
                );
    }

    @Test
    void modelEndpointCandidatesUseModelsUrlOverrideAsExactEndpoint() {
        ModelCatalogFetchForm form = new ModelCatalogFetchForm();
        form.setModelsUrl("https://api.deepseek.com/models/");

        assertThat(service.modelEndpointCandidates(form, "https://api.deepseek.com/anthropic"))
                .containsExactly("https://api.deepseek.com/models/");
    }

    @Test
    void modelEndpointCandidatesIgnoreBlankModelsUrlOverride() {
        ModelCatalogFetchForm form = new ModelCatalogFetchForm();
        form.setModelsUrl("   ");

        assertThat(service.modelEndpointCandidates(form, "https://api.siliconflow.cn"))
                .containsExactly("https://api.siliconflow.cn/v1/models");
    }

    @Test
    void modelEndpointCandidatesStripAppsAnthropicCompatibilitySuffix() {
        ModelCatalogFetchForm form = new ModelCatalogFetchForm();

        assertThat(service.modelEndpointCandidates(form, "https://dashscope.aliyuncs.com/apps/anthropic"))
                .containsExactly(
                        "https://dashscope.aliyuncs.com/apps/anthropic/v1/models",
                        "https://dashscope.aliyuncs.com/v1/models",
                        "https://dashscope.aliyuncs.com/models"
                );
    }

    @Test
    void modelEndpointCandidatesStripStepPlanCompatibilitySuffix() {
        ModelCatalogFetchForm form = new ModelCatalogFetchForm();

        assertThat(service.modelEndpointCandidates(form, "https://api.stepfun.com/step_plan"))
                .containsExactly(
                        "https://api.stepfun.com/step_plan/v1/models",
                        "https://api.stepfun.com/v1/models",
                        "https://api.stepfun.com/models"
                );
    }

    @Test
    void modelEndpointCandidatesStripApiCodingCompatibilitySuffix() {
        ModelCatalogFetchForm form = new ModelCatalogFetchForm();

        assertThat(service.modelEndpointCandidates(form, "https://ark.cn-beijing.volces.com/api/coding"))
                .containsExactly(
                        "https://ark.cn-beijing.volces.com/api/coding/v1/models",
                        "https://ark.cn-beijing.volces.com/v1/models",
                        "https://ark.cn-beijing.volces.com/models"
                );
    }

    @Test
    void modelEndpointCandidatesStripClaudeCompatibilitySuffix() {
        ModelCatalogFetchForm form = new ModelCatalogFetchForm();

        assertThat(service.modelEndpointCandidates(form, "https://www.right.codes/claude"))
                .containsExactly(
                        "https://www.right.codes/claude/v1/models",
                        "https://www.right.codes/v1/models",
                        "https://www.right.codes/models"
                );
    }

    @Test
    void modelEndpointCandidatesDoNotStripProjectOnlyCompatibleSuffixes() {
        ModelCatalogFetchForm form = new ModelCatalogFetchForm();

        assertThat(service.modelEndpointCandidates(form, "https://dashscope.aliyuncs.com/compatible-mode"))
                .containsExactly("https://dashscope.aliyuncs.com/compatible-mode/v1/models");
    }

    @Test
    void fetchModelsRejectsInvalidBaseUrlBeforeRequestingProvider() {
        ModelCatalogFetchForm form = new ModelCatalogFetchForm();
        form.setBaseUrl("AiSpace");
        form.setApiKey("test-key");

        assertThatThrownBy(() -> service.fetchModels(form))
                .isInstanceOf(BusinessException.class)
                .extracting("codeInt")
                .isEqualTo(Code.MODEL_CATALOG_URL_INVALID.getCode());
    }

    @Test
    void modelEndpointCandidatesRejectInvalidModelsUrlOverride() {
        ModelCatalogFetchForm form = new ModelCatalogFetchForm();
        form.setModelsUrl("models");

        assertThatThrownBy(() -> service.modelEndpointCandidates(form, "https://api.deepseek.com/anthropic"))
                .isInstanceOf(BusinessException.class)
                .extracting("codeInt")
                .isEqualTo(Code.MODEL_CATALOG_URL_INVALID.getCode());
    }
}
