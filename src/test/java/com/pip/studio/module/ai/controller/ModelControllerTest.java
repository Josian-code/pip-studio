package com.pip.studio.module.ai.controller;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.result.BaseResult;
import com.pip.studio.module.ai.model.form.ModelConnectionTestForm;
import com.pip.studio.module.ai.model.vo.ModelConnectionTestVO;
import com.pip.studio.module.ai.model.vo.ModelProfileItemVO;
import com.pip.studio.module.ai.service.ModelCatalogFetchService;
import com.pip.studio.module.ai.service.ModelConnectionTestService;
import com.pip.studio.module.ai.service.ModelProfileService;
import com.pip.studio.module.user.service.CurrentUserContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ModelControllerTest {

    @Mock
    private CurrentUserContext currentUserContext;

    @Mock
    private ModelCatalogFetchService modelCatalogFetchService;

    @Mock
    private ModelConnectionTestService modelConnectionTestService;

    @Mock
    private ModelProfileService modelProfileService;

    @Test
    void testModelConnectionReturnsFailureCodeAndProviderMessage() {
        String providerMessage = "HTTP 401 Unauthorized: {\"error\":{\"code\":\"invalid_api_key\",\"message\":\"Incorrect API key provided\"}}";
        when(currentUserContext.currentUserId()).thenReturn(77L);
        when(modelConnectionTestService.testTextModelConnection(any(), any()))
                .thenReturn(ModelConnectionTestVO.builder()
                        .ok(false)
                        .message("测试失败：" + providerMessage)
                        .providerResponse(providerMessage)
                        .status("failed")
                        .build());

        BaseResult<ModelConnectionTestVO> response = controller().testModelConnection(new ModelConnectionTestForm());

        assertThat(response.getCode()).isEqualTo(Code.TEXT_MODEL_REQUEST_FAILED.getCode());
        assertThat(response.getMessage()).isEqualTo(providerMessage);
        assertThat(response.getData().getOk()).isFalse();
        assertThat(response.getData().getMessage()).isEqualTo("测试失败：" + providerMessage);
        assertThat(response.getData().getProviderResponse()).contains("invalid_api_key", "Incorrect API key provided");
    }

    @Test
    void getModelProfileDetailReturnsFullSecretForEdit() {
        when(currentUserContext.currentUserId()).thenReturn(77L);
        when(modelProfileService.getProfileForEdit(77L, "llm", "llm-openai"))
                .thenReturn(ModelProfileItemVO.builder()
                        .id("llm-openai")
                        .apiKey("sk-secret-789")
                        .build());

        BaseResult<ModelProfileItemVO> response = controller().getModelProfileDetail("llm", "llm-openai", null);

        assertThat(response.getCode()).isEqualTo(Code.SUCCESS.getCode());
        assertThat(response.getData().getId()).isEqualTo("llm-openai");
        assertThat(response.getData().getApiKey()).isEqualTo("sk-secret-789");
    }

    private ModelController controller() {
        return new ModelController(currentUserContext, modelCatalogFetchService, modelConnectionTestService, modelProfileService);
    }
}
