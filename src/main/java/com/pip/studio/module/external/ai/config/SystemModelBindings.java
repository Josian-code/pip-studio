package com.pip.studio.module.external.ai.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.config.security.CredentialCipher;
import com.pip.studio.module.admin.service.SystemSettingService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

/** 每个版本独立绑定厂商、协议、地址及凭据；历史任务按原引用执行。 */
@Component @RequiredArgsConstructor
public class SystemModelBindings {
    private final SystemSettingService settings;
    private final CredentialCipher cipher;
    private final ObjectMapper json;

    public record Binding(String type, String providerKey, String protocol, String baseUrl, String apiKey, String apiSecret) {
        @Override public String toString() { return "SystemModelBinding[redacted]"; }
    }
    public record Metadata(String protocol, String baseUrl, boolean keyConfigured, boolean secretConfigured) {}
    public String save(Binding binding) {
        String ref = "system." + UUID.randomUUID();
        String keyId = cipher.activeKeyId();
        String encrypted = cipher.encrypt(json.valueToTree(binding).toString(), keyId, ref.getBytes(StandardCharsets.UTF_8));
        settings.saveValueJson("ai.binding." + ref, json.createObjectNode().put("keyId", keyId).put("ciphertext", encrypted)
                .put("protocol",binding.protocol()).put("baseUrl",binding.baseUrl()).put("secretConfigured",!binding.apiSecret().isBlank()).toString());
        return ref;
    }
    public static boolean owns(String ref) { return ref != null && ref.matches("system\\.[a-f0-9-]{36}"); }
    public Metadata describe(String ref) {
        var envelope=envelope(ref);
        return new Metadata(envelope.path("protocol").asText(), envelope.path("baseUrl").asText(),
                cipher.hasKey(envelope.path("keyId").asText()), envelope.path("secretConfigured").asBoolean());
    }
    private com.fasterxml.jackson.databind.JsonNode envelope(String ref) {
        if (!owns(ref)) throw new BusinessException(Code.SYSTEM_CONFIG_INVALID);
        try {
            var row=json.readTree(settings.getValueJson("ai.binding."+ref));
            if(row==null || !row.hasNonNull("ciphertext")) throw new BusinessException(Code.SYSTEM_CONFIG_INVALID);
            return row;
        } catch(java.io.IOException ex) { throw new BusinessException(Code.SYSTEM_CONFIG_INVALID); }
    }
    public Binding read(String ref) {
        var envelope=envelope(ref);
        try {
            var clear = cipher.decrypt(envelope.path("ciphertext").asText(), envelope.path("keyId").asText(), ref.getBytes(StandardCharsets.UTF_8));
            return json.readValue(clear, Binding.class);
        } catch (java.io.IOException ex) { throw new BusinessException(Code.SYSTEM_CONFIG_INVALID); }
    }
}
