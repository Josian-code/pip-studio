package com.pip.studio.module.ai.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.enums.CreationModelRoleEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.config.security.CredentialCipher;
import com.pip.studio.config.security.CredentialEncryptionProperties;
import com.pip.studio.module.ai.entity.TbWorkspaceModelProfile;
import com.pip.studio.module.ai.mapper.TbManagedModelPolicyMapper;
import com.pip.studio.module.ai.mapper.TbWorkspaceModelProfileMapper;
import com.pip.studio.module.ai.model.dto.ModelConfigurationReadinessDTO;
import com.pip.studio.module.external.ai.config.SystemModelBindings;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Base64;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class MemberModelServiceTest {
    private final TbWorkspaceModelProfileMapper profiles = mock(TbWorkspaceModelProfileMapper.class);
    private final CreationSystemSettings system = mock(CreationSystemSettings.class);
    private final ObjectMapper json = new ObjectMapper();
    private final WorkspaceRequestContext ctx = WorkspaceRequestContext.builder().workspaceId(7L).operatorUserId(8L).build();
    private final AtomicReference<TbWorkspaceModelProfile> saved = new AtomicReference<>();
    private MemberModelService members;
    private SystemDefaultModelService defaults;

    @BeforeEach void setup() {
        var config = new CredentialEncryptionProperties();
        config.setActiveKeyId("test");
        config.setKeys(Map.of("test",Base64.getEncoder().encodeToString(new byte[32])));
        when(profiles.selectOne(any())).thenAnswer(invocation -> saved.get());
        when(profiles.insert(any(TbWorkspaceModelProfile.class))).thenAnswer(invocation -> {
            saved.set(invocation.getArgument(0));
            return 1;
        });
        when(profiles.updateById(any(TbWorkspaceModelProfile.class))).thenReturn(1);
        defaults = mock(SystemDefaultModelService.class);
        when(defaults.get(anyString())).thenReturn(new SystemDefaultModelService.View("","","","","","","",
                "empty",null,null));
        members = new MemberModelService(profiles,mock(TbManagedModelPolicyMapper.class),defaults,system,
                new CredentialCipher(config),json);
    }

    @Test void newAccountsUsePlatformAndExplicitSourceOverridesAnExistingModel() {
        assertFalse(members.personal(ctx,CreationModelRoleEnum.EXECUTOR));
        when(profiles.selectConfigurationReadiness(7L,"llm","executor","active"))
                .thenReturn(new ModelConfigurationReadinessDTO(1L,1L,true));
        assertTrue(members.personal(ctx,CreationModelRoleEnum.STRATEGY));
        var change = new MemberModelService.Change(7L,"llm","",false,false,null,null);
        var platform = members.save(ctx,change);
        assertFalse(members.personal(ctx,CreationModelRoleEnum.EXECUTOR));
        assertFalse(members.personal(ctx,CreationModelRoleEnum.STRATEGY));
        assertThrows(BusinessException.class,() -> members.save(ctx,change));
        members.save(ctx,new MemberModelService.Change(7L,"llm",platform.revision(),true,false,null,null));
        assertTrue(members.personal(ctx,CreationModelRoleEnum.EXECUTOR));
        assertThrows(BusinessException.class, () -> members.save(ctx,
                new MemberModelService.Change(9L,"llm","",true,false,null,null)));
    }

    @Test void detectorKeyIsBoundToTheMemberAndNeverEntersTheViewOrTheJob() throws Exception {
        when(system.detectorConfigured()).thenReturn(true);
        when(system.detectorCredential()).thenReturn("platform-token");
        var view = members.save(ctx,new MemberModelService.Change(7L,"zhuque","",true,false,null,"personal-token"));
        var first = members.detector(ctx);
        assertTrue(view.configured());
        assertFalse(saved.get().getMetaJson().contains("personal-token"));
        assertFalse(json.writeValueAsString(view).contains("personal-token"));
        assertFalse(json.writeValueAsString(first).contains("personal-token"));
        assertEquals("personal-token",members.detectorKey(ctx,first));
        assertThrows(BusinessException.class, () -> members.detectorKey(ctx.toBuilder().operatorUserId(90L).build(),first));
        var off = members.save(ctx,new MemberModelService.Change(7L,"zhuque",view.revision(),false,false,null,null));
        assertEquals("platform-token",members.detectorKey(ctx,members.detector(ctx)));
        assertThrows(BusinessException.class, () -> members.detectorKey(ctx,first));
        var back = members.save(ctx,new MemberModelService.Change(7L,"zhuque",off.revision(),true,false,null,null));
        assertEquals("personal-token",members.detectorKey(ctx,members.detector(ctx)));
        assertFalse(members.save(ctx,new MemberModelService.Change(7L,"zhuque",back.revision(),false,true,null,null)).configured());
    }

    @Test void mediaKeepsTheKeyOnlyForTheSameProviderAndTarget() throws Exception {
        when(system.providers()).thenReturn(json.readTree("""
                [{"type":"video","key":"custom","label":"Custom","protocol":"custom","apiFormat":"openai",
                  "fields":["baseUrl","model","apiKey"]}]
                """));
        var resolver = new SystemDefaultModelService(system,null,null,null,null,json);
        var saved = new SystemModelBindings.Binding("video","custom","video.custom","https://provider.invalid","key","");
        var form = new SystemDefaultModelService.Form("",false,"custom","","","openai",
                "https://provider.invalid","model","",null,null,null);
        assertEquals("key",resolver.resolve("video",form,saved).binding().apiKey());
        var changed = new SystemDefaultModelService.Form("",false,"custom","","","openai",
                "https://other.invalid","model","",null,null,null);
        assertThrows(BusinessException.class, () -> resolver.resolve("video",changed,saved));
        assertThrows(BusinessException.class, () -> resolver.resolve("audio",form,saved));
    }

    @Test void proxyRequiresLocalDeploymentAndValidAddress() {
        for (var service : java.util.List.of(new LocalModelNetwork(false,"127.0.0.1"),
                new LocalModelNetwork(true,"0.0.0.0"),new LocalModelNetwork(true,""))) {
            assertFalse(service.read(ctx).available());
            assertThrows(BusinessException.class, () -> service.save(ctx,true,"127.0.0.1",7890));
        }
        for (var host : java.util.List.of("localhost", "127.1", "0.0.0.0", "234.3.2.1", "1.2.3.256", "1.2.3.4:80"))
            assertThrows(BusinessException.class, () -> LocalModelNetwork.settings(true,host,7890));
        assertThrows(BusinessException.class, () -> LocalModelNetwork.settings(true,"127.0.0.1",65536));
        assertThrows(BusinessException.class, () -> LocalModelNetwork.settings(true,"127.0.0.1",0));
        assertTrue(LocalModelNetwork.settings(true,"127.0.0.1",7890).enabled());
    }
}
