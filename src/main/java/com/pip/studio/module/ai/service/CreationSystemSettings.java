package com.pip.studio.module.ai.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.enums.ModelConnectionProtocolEnum;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.config.security.CredentialCipher;
import com.pip.studio.module.admin.service.SystemSettingService;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;
import lombok.RequiredArgsConstructor;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** 创作系统的非秘密目录与只写检测凭据，物理存储复用系统配置。 */
@Service
@RequiredArgsConstructor
public class CreationSystemSettings {
    private static final String CATALOG = "ai.provider.catalog", KEY = "ai.detector.zhuque";
    private final SystemSettingService settings;
    private final CredentialCipher cipher;
    private final ObjectMapper mapper;

    public JsonNode providers() {
        String stored = settings.getValueJson(CATALOG);
        try {
            JsonNode catalog;
            if (!stored.isBlank()) catalog = mapper.readTree(stored);
            else try (var in = new ClassPathResource("prompts/model-providers.json").getInputStream()) { catalog = mapper.readTree(in); }
            // 当前版本保存完整目录；管理员移走某类型的最后一个厂商后，不再补回示例项。
            if (catalog.isObject() && catalog.path("version").asInt() == 2 && catalog.path("providers").isArray()) {
                return catalog.get("providers");
            }
            if (!catalog.isArray()) invalid();
            for (var row : catalog) if (!row.has("fields")) {
                var fields = ((ObjectNode) row).putArray("fields");
                List.of("name", "websiteUrl", "apiFormat", "baseUrl", "model", "apiKey").forEach(fields::add);
                if (needsSecret(row)) fields.add("apiSecret");
            }
            // 旧目录没有音视频记录。提供可编辑的自定义入口，不假设厂商已接入执行器。
            for (var type : List.of("video", "audio")) {
                if (!catalog.findValuesAsText("type").contains(type)) {
                    var custom = ((com.fasterxml.jackson.databind.node.ArrayNode) catalog).addObject();
                    custom.put("type",type).put("key","custom").put("label","自定义配置").put("custom",true)
                            .put("protocol","custom").put("apiFormat","openai").put("baseUrl","").put("model","")
                            .put("websiteUrl","").put("icon","assets/images/model-provider-logos/PIPELLM.png");
                    List.of("name","baseUrl","model","apiKey").forEach(custom.putArray("fields")::add);
                }
            }
            return catalog;
        } catch (java.io.IOException e) { throw new BusinessException(Code.SYSTEM_CONFIG_INVALID); }
    }

    public void saveProviders(JsonNode rows) {
        if (rows == null || !rows.isArray() || rows.size() > 300) invalid();
        var keys = new HashSet<String>();
        var bindings = new HashSet<String>();
        var allowed = Set.of("type","key","bindingKey","label","apiFormat","baseUrl","custom","icon","model","modelsUrl","protocol","websiteUrl","fields");
        for (var row : rows) {
            if (!row.isObject() || !Set.of("image","llm","video","audio").contains(row.path("type").asText()) || !row.path("key").asText().matches("[a-zA-Z0-9_.-]{1,100}")
                    || !keys.add(row.path("type").asText()+":"+row.path("key").asText()) || row.path("label").asText().isBlank()
                    || !Set.of("openai","anthropic").contains(row.path("apiFormat").asText()) || row.path("protocol").asText().isBlank()) invalid();
            String binding = row.path("bindingKey").asText(row.path("key").asText());
            if (!binding.matches("[a-zA-Z0-9_.-]{1,100}") || !bindings.add(row.path("type").asText() + ":" + binding)) invalid();
            row.fields().forEachRemaining(f -> { if (!allowed.contains(f.getKey()) || (f.getKey().equals("fields") ? !f.getValue().isArray() : f.getKey().equals("custom") ? !f.getValue().isBoolean() : !f.getValue().isTextual()) || f.getValue().asText().length()>2048) invalid(); });
            var fields = new HashSet<String>();
            var known = Set.of("name", "websiteUrl", "apiFormat", "baseUrl", "apiKey", "model", "apiSecret");
            for (var field : row.path("fields")) if (!known.contains(field.asText()) || !fields.add(field.asText())) invalid();
            if (!fields.contains("apiKey") || needsSecret(row) != fields.contains("apiSecret")) invalid();
            for (String field : List.of("baseUrl", "model")) {
                if (!fields.contains(field) && (row.path(field).asText().isBlank() || row.path(field).asText().contains("${"))) invalid();
            }
            for (String name : List.of("baseUrl","modelsUrl","websiteUrl")) {
                var url = row.path(name).asText(); if (url.isBlank()) continue;
                try {
                    boolean website = name.equals("websiteUrl");
                    // 目录保存的是个人配置预设，不会直接执行带占位符的 URL。
                    String sample = name.equals("baseUrl") ? url.replace("${AWS_REGION}", "region").replace("${ENDPOINT_ID}", "endpoint") : url;
                    var uri = java.net.URI.create(sample);
                    if (!"https".equals(uri.getScheme()) || uri.getHost() == null || uri.getUserInfo() != null
                            || (!website && (uri.getQuery() != null || uri.getFragment() != null))) invalid();
                } catch (IllegalArgumentException e) { invalid(); }
            }
            String icon = row.path("icon").asText();
            if (!icon.matches("assets/images/model-provider-logos/[^/\\\\:?#]+\\.(svg|png|jpg)")
                    && !icon.matches("/[a-z0-9][a-z0-9.-]*/pipfile/[0-9]+/material-asset-upload/[0-9]{4}/[0-9]{2}/[0-9]{2}/[a-zA-Z0-9_.-]+\\.(png|jpe?g|webp)")) invalid();
        }
        var catalog = mapper.createObjectNode().put("version", 2);
        catalog.set("providers", rows);
        settings.saveValueJson(CATALOG, catalog.toString());
    }

    private static boolean needsSecret(JsonNode row) {
        return Arrays.stream(ModelConnectionProtocolEnum.values()).anyMatch(protocol -> protocol.isSecretRequired()
                && protocol.isImage() == row.path("type").asText().equals("image") && protocol.getProvider().equals(row.path("protocol").asText()));
    }

    public record MediaDefault(String endpointRef, String model) {}

    private String mediaKey(String type) {
        if (!Set.of("video", "audio").contains(type)) invalid();
        return "ai.default." + type;
    }

    public MediaDefault mediaDefault(String type) {
        String json = settings.getValueJson(mediaKey(type));
        try { return json.isBlank() ? new MediaDefault("", "") : mapper.readValue(json, MediaDefault.class); }
        catch (java.io.IOException ex) { throw new BusinessException(Code.SYSTEM_CONFIG_INVALID); }
    }

    public void saveMediaDefault(String type, MediaDefault value) {
        if (value == null || value.endpointRef() == null || value.model() == null || value.model().length() > 200
                || !value.endpointRef().matches("[a-zA-Z0-9_.-]{0,100}") || value.model().isBlank() != value.endpointRef().isEmpty()) invalid();
        settings.saveValueJson(mediaKey(type), mapper.valueToTree(new MediaDefault(value.endpointRef(), value.model().strip())).toString());
    }

    public boolean detectorConfigured() { return !settings.getValueJson(KEY).isBlank(); }
    public void setDetectorKey(String secret) {
        if (secret == null || !secret.matches("[!-~]{1,4096}")) invalid();
        String id=cipher.activeKeyId();
        settings.saveValueJson(KEY, mapper.createObjectNode().put("keyId",id).put("ciphertext",cipher.encrypt(secret,id,KEY.getBytes(StandardCharsets.UTF_8))).toString());
    }
    public String detectorCredential() {
        String json=settings.getValueJson(KEY);
        if (json.isBlank()) throw new BusinessException(Code.AIGC_DETECTION_FAILED,"请先在管理台「系统配置 → 系统配置」配置朱雀 API Key");
        try { var row=mapper.readTree(json); return cipher.decrypt(row.path("ciphertext").asText(),row.path("keyId").asText(),KEY.getBytes(StandardCharsets.UTF_8)); }
        catch (java.io.IOException e) { throw new BusinessException(Code.SYSTEM_CONFIG_INVALID); }
    }
    private static void invalid() { throw new BusinessException(Code.SYSTEM_CONFIG_INVALID); }
}
