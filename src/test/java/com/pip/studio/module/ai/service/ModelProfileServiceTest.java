package com.pip.studio.module.ai.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.ai.entity.TbWorkspaceModelProfile;
import com.pip.studio.module.ai.mapper.TbWorkspaceModelProfileMapper;
import com.pip.studio.module.ai.model.form.ModelProfileSaveForm;
import com.pip.studio.module.ai.model.form.TextModelProfileForm;
import com.pip.studio.module.ai.model.vo.ModelProfileItemVO;
import com.pip.studio.module.ai.model.vo.ModelProfileListVO;
import com.pip.studio.module.workspace.service.WorkspaceContextService;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ModelProfileServiceTest {

    @Mock
    private WorkspaceContextService workspaceContextService;
    @Mock
    private TbWorkspaceModelProfileMapper modelProfileMapper;

    @BeforeAll
    static void initMybatisPlusTableInfo() {
        if (TableInfoHelper.getTableInfo(TbWorkspaceModelProfile.class) == null) {
            TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new Configuration(), ""), TbWorkspaceModelProfile.class);
        }
    }

    @Test
    void saveProfilesReplacesWorkspaceRowsAndKeepsExistingApiKeyWhenSubmittedKeyIsMasked() {
        when(workspaceContextService.resolveCurrent("ai")).thenReturn(context());
        when(modelProfileMapper.selectList(any())).thenReturn(List.of(textRow(), imageRow()));

        TextModelProfileForm profile = new TextModelProfileForm();
        profile.setId("llm-openai");
        profile.setName("OpenAI");
        profile.setPresetKey("openai-proxy");
        profile.setProvider("openai");
        profile.setBaseUrl("https://api.openai.com/v1");
        profile.setModel("gpt-4.1-mini");
        profile.setApiKey("sk-***789");
        ModelProfileSaveForm form = new ModelProfileSaveForm();
        form.setLlmProfiles(List.of(profile));
        form.setActiveLlmProfileId("llm-openai");
        form.setStrategyLlmProfileId("llm-openai");
        form.setExecutorLlmProfileId("llm-openai");

        service().saveProfiles(77L, form);

        verify(modelProfileMapper).update(isNull(), any(LambdaUpdateWrapper.class));
        ArgumentCaptor<TbWorkspaceModelProfile> captor = ArgumentCaptor.forClass(TbWorkspaceModelProfile.class);
        verify(modelProfileMapper, org.mockito.Mockito.times(2)).insert(captor.capture());
        TbWorkspaceModelProfile saved = captor.getAllValues().stream()
                .filter(item -> "llm".equals(item.getProfileType()))
                .findFirst()
                .orElseThrow();
        assertThat(saved.getWorkspaceId()).isEqualTo(100L);
        assertThat(saved.getProfileType()).isEqualTo("llm");
        assertThat(saved.getProfileId()).isEqualTo("llm-openai");
        assertThat(saved.getMetaJson()).contains("openai-proxy");
        assertThat(saved.getApiKey()).isEqualTo("sk-secret-789");
        assertThat(saved.getActive()).isTrue();
        assertThat(saved.getStrategy()).isTrue();
        assertThat(saved.getExecutor()).isTrue();
    }

    @Test
    void listProfilesReadsWorkspaceProfileRows() {
        when(workspaceContextService.resolveCurrent("ai")).thenReturn(context());
        when(modelProfileMapper.selectList(any())).thenReturn(List.of(textRow(), imageRow()));

        ModelProfileListVO result = service().listProfiles(77L);

        assertThat(result.getLlmProfiles()).hasSize(1);
        assertThat(result.getImageProfiles()).hasSize(1);
        assertThat(result.getLlmProfiles().get(0).getApiKey()).isEqualTo("sk-***789");
        assertThat(result.getImageProfiles().get(0).getApiSecret()).isEqualTo("ima***ret");
        assertThat(result.getActiveLlmProfileId()).isEqualTo("llm-openai");
        assertThat(result.getActiveImageProfileId()).isEqualTo("image-openai");
        verify(modelProfileMapper).selectList(any(LambdaQueryWrapper.class));
    }

    @Test
    void getProfileForEditReturnsFullSecretForEditing() {
        when(workspaceContextService.resolveCurrent("ai")).thenReturn(context());
        when(modelProfileMapper.selectList(any())).thenReturn(List.of(textRow(), imageRow()));

        ModelProfileItemVO result = service().getProfileForEdit(77L, "llm", "llm-openai");

        assertThat(result.getId()).isEqualTo("llm-openai");
        assertThat(result.getApiKey()).isEqualTo("sk-secret-789");
    }

    @Test
    void getImageProfileForEditReturnsFullApiSecretForEditing() {
        when(workspaceContextService.resolveCurrent("ai")).thenReturn(context());
        when(modelProfileMapper.selectList(any())).thenReturn(List.of(textRow(), imageRow()));

        ModelProfileItemVO result = service().getProfileForEdit(77L, "image", "image-openai");

        assertThat(result.getId()).isEqualTo("image-openai");
        assertThat(result.getApiKey()).isEqualTo("sk-image");
        assertThat(result.getApiSecret()).isEqualTo("image-secret");
    }

    private ModelProfileService service() {
        return new ModelProfileService(workspaceContextService, modelProfileMapper);
    }

    private WorkspaceRequestContext context() {
        return WorkspaceRequestContext.builder()
                .workspaceId(100L)
                .operatorUserId(77L)
                .memberRole("owner")
                .requestSource("test")
                .build();
    }

    private TbWorkspaceModelProfile textRow() {
        TbWorkspaceModelProfile row = new TbWorkspaceModelProfile();
        row.setId(1L);
        row.setWorkspaceId(100L);
        row.setProfileId("llm-openai");
        row.setProfileType("llm");
        row.setProfileName("OpenAI");
        row.setProvider("openai");
        row.setBaseUrl("https://api.openai.com/v1");
        row.setModel("gpt-4.1-mini");
        row.setApiKey("sk-secret-789");
        row.setActive(true);
        row.setStrategy(true);
        row.setExecutor(true);
        row.setStatus("active");
        return row;
    }

    private TbWorkspaceModelProfile imageRow() {
        TbWorkspaceModelProfile row = new TbWorkspaceModelProfile();
        row.setId(2L);
        row.setWorkspaceId(100L);
        row.setProfileId("image-openai");
        row.setProfileType("image");
        row.setProfileName("OpenAI Images");
        row.setProvider("openai");
        row.setBaseUrl("https://api.openai.com/v1");
        row.setModel("gpt-image-1");
        row.setApiKey("sk-image");
        row.setApiSecret("image-secret");
        row.setActive(true);
        row.setStatus("active");
        return row;
    }
}
