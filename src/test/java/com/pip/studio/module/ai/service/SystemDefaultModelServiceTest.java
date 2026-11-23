package com.pip.studio.module.ai.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.enums.*;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.config.security.*;
import com.pip.studio.module.admin.service.SystemSettingService;
import com.pip.studio.module.ai.mapper.TbManagedModelPolicyMapper;
import com.pip.studio.module.ai.model.dto.*;
import com.pip.studio.module.ai.model.form.*;
import com.pip.studio.module.external.ai.config.*;
import com.pip.studio.module.external.ai.client.ManagedModelEndpointClient;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import java.util.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class SystemDefaultModelServiceTest {
    final Map<String,String> data = new HashMap<>();
    final ObjectMapper json = new ObjectMapper();
    final SystemSettingService store = mock(SystemSettingService.class);
    final ManagedModelPolicyService policies = mock(ManagedModelPolicyService.class);
    SystemDefaultModelService service;
    SystemModelBindings bindings;

    @BeforeEach void setup() {
        var props = new CredentialEncryptionProperties();
        props.setActiveKeyId("test"); props.setKeys(Map.of("test", Base64.getEncoder().encodeToString(new byte[32])));
        var cipher = new CredentialCipher(props);
        when(store.getValueJson(anyString())).thenAnswer(i->data.getOrDefault(i.getArgument(0),""));
        doAnswer(i->data.put(i.getArgument(0),i.getArgument(1))).when(store).saveValueJson(anyString(),anyString());
        bindings=new SystemModelBindings(store,cipher,json);
        service=new SystemDefaultModelService(new CreationSystemSettings(store,cipher,json),store,policies,mock(TbManagedModelPolicyMapper.class),bindings,json);
    }
    SystemDefaultModelService.Form form(String revision,String provider,String url,String key,TextModelPriceSpecDTO price) {
        return new SystemDefaultModelService.Form(revision,false,provider,"示例","","openai",url,"test-model",key,"",price,null);
    }
    @Test void mediaDefaultsUseTypedCatalogAndDoNotReturnOrCopyKeysAcrossEndpoints() {
        var first=service.save(null,"video",form("","custom","https://example.org/v1","fake-private-test-key",null));
        assertThat(first).isEqualTo(service.get("video"));
        assertThat(service.get("audio").status()).isEqualTo("empty");
        assertThat(first.status()).isEqualTo("stored");
        assertThat(data.values()).allMatch(s->!s.contains("fake-private-test-key"));
        assertThatThrownBy(()->service.save(null,"video",form(first.revision(),"custom","https://other.example/v1","",null))).isInstanceOf(BusinessException.class);
        assertThatThrownBy(()->service.save(null,"video",form(first.revision(),"openai","https://example.org/v1","another",null))).isInstanceOf(BusinessException.class);
        var edit=service.save(null,"video",form(first.revision(),"custom","https://example.org/v1","",null));
        assertThat(bindings.read(edit.revision()).apiKey()).isEqualTo("fake-private-test-key");
        assertThatThrownBy(()->service.save(null,"video",form(first.revision(),"custom","https://example.org/v1","stale",null))).isInstanceOf(BusinessException.class);
        service.save(null,"video",new SystemDefaultModelService.Form(edit.revision(),true,null,null,null,null,null,null,null,null,null,null));
        assertThat(service.get("video").status()).isEqualTo("empty");
    }
    @Test void renamedVendorKeepsItsExistingDefaultAndMovingItDoesNotChangeModelType() {
        var first = service.save(null,"video",form("","custom","https://example.org/v1","test-key",null));
        var catalog = new CreationSystemSettings(store, mock(CredentialCipher.class), json);
        var rows = catalog.providers();
        var vendor = (com.fasterxml.jackson.databind.node.ObjectNode) java.util.stream.StreamSupport.stream(rows.spliterator(), false)
                .filter(r -> "video".equals(r.path("type").asText())).findFirst().orElseThrow();
        vendor.put("bindingKey", "custom").put("key", "studio");
        catalog.saveProviders(rows);
        var updated = service.save(null,"video",form(first.revision(),"custom","https://example.org/v1","",null));
        assertThat(bindings.read(updated.revision()).apiKey()).isEqualTo("test-key");
        vendor.put("type", "audio").put("bindingKey", "new-audio");
        catalog.saveProviders(rows);
        assertThat(catalog.providers().findValuesAsText("type")).doesNotContain("video");
        assertThat(service.get("video")).isEqualTo(updated);
        assertThatThrownBy(() -> service.save(null,"audio",form("","new-audio","https://example.org/v1","",null))).isInstanceOf(BusinessException.class);
    }
    @Test void pricedDefaultBindsSelectedProviderToManagedRuntimeAndBothTextRoles() {
        var pending=service.save(null,"llm",form("","openai","https://example.org/v1","fake-private-test-key",null));
        assertThat(pending.status()).isEqualTo("needs_price");
        var price = new TextModelPriceSpecDTO(1,BigDecimal.ONE,null,BigDecimal.TEN,BigDecimal.ONE,List.of("test-model"));
        var row=new ManagedModelPolicySnapshotDTO(42L,"policy","测试",CreationModelRoleEnum.EXECUTOR,ModelConnectionProtocolEnum.TEXT_OPENAI,null,"identity","hash",true,false,1L);
        when(policies.create(isNull(),any())).thenReturn(row);when(policies.setEnabled(isNull(),any())).thenReturn(row);
        var ready=service.save(null,"llm",form(pending.revision(),"openai","https://example.org/v1","",price));
        assertThat(ready.status()).isEqualTo("ready");
        verify(policies).create(isNull(),argThat(f->f.spec().endpointRef().equals(ready.revision())&&f.spec().textPrice().equals(price)));
        verify(policies).selectTextDefault(null,new ManagedModelDefaultForm(CreationModelRoleEnum.EXECUTOR,null,null,42L,1L),null,null);
        var client = new ManagedModelEndpointClient(new ManagedModelEndpointProperties(),bindings,null,null,null);
        assertThat(client.describe(ready.revision()).protocol()).isEqualTo(ModelConnectionProtocolEnum.TEXT_OPENAI);
        assertThat(client.describe(ready.revision()).credentialConfigured()).isTrue();
    }
}
