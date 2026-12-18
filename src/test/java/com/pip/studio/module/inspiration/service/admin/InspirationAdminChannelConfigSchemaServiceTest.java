package com.pip.studio.module.inspiration.service.admin;

import com.fasterxml.jackson.databind.JsonNode;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.inspiration.entity.TbInspirationChannel;
import com.pip.studio.module.inspiration.mapper.TbInspirationChannelMapper;
import com.pip.studio.module.inspiration.service.hotspot.HotspotChannelConfigGuard;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Map;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class InspirationAdminChannelConfigSchemaServiceTest {

    @Mock
    private TbInspirationChannelMapper channelMapper;
    @Mock
    private HotspotChannelConfigGuard configGuard;

    private InspirationAdminChannelConfigSchemaService service;

    @BeforeEach
    void setUp() {
        service = new InspirationAdminChannelConfigSchemaService(channelMapper, configGuard);
    }

    @Test
    void schemaExposesWhitelistedValuesAndOnlyNamesUnknownFields() {
        TbInspirationChannel channel = channel();
        when(channelMapper.selectOne(any())).thenReturn(channel);

        var schema = service.schema(10L, null, null, null);

        Map<String, Object> values = schema.getFields().stream()
                .filter(field -> field.getValue() != null)
                .collect(Collectors.toMap(field -> field.getFieldKey(), field -> field.getValue()));
        assertThat(values).containsEntry("sourceTimezone", "data.list");
        assertThat(values).containsEntry("sourceName", "title");
        assertThat(schema.getAdvancedFieldKeys()).containsExactly("headers", "privateExtension");
        assertThat(schema.getFields()).noneMatch(field -> "private-value".equals(field.getValue()));
        assertThat(schema.getSourceUrlConfigured()).isTrue();
        assertThat(schema.getCredentialStatus()).isEqualTo("configured_redacted");
        assertThat(schema.getTemplateSchema().toString()).contains("accountId");
    }

    @Test
    void mergePatchPreservesUnknownFieldsAndAppliesOnlyAllowedScalarChanges() {
        when(configGuard.validateRawConfigJson(any())).thenAnswer(invocation -> invocation.getArgument(0));

        String merged = service.mergePatch(
                "{\"sourceTimezone\":\"data\",\"sourceName\":\"title\",\"privateExtension\":true}",
                "{\"sourceTimezone\":null,\"sourceName\":\"headline\"}",
                "rss",
                "executable_channel"
        );

        JsonNode root = JsonPayloads.parseJson(merged);
        assertThat(root.has("sourceTimezone")).isFalse();
        assertThat(root.path("sourceName").asText()).isEqualTo("headline");
        assertThat(root.path("privateExtension").asBoolean()).isTrue();
    }

    @Test
    void mergePatchRejectsUnknownAndObjectValues() {
        assertThatThrownBy(() -> service.mergePatch("{}", "{\"authorization\":\"secret\"}", "rss", "executable_channel"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("不允许修改采集配置字段");

        assertThatThrownBy(() -> service.mergePatch("{}", "{\"sourceTimezone\":{\"nested\":true}}", "rss", "executable_channel"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("采集配置字段必须是字符串、数字或布尔值");
    }

    @Test
    void routeTemplateSchemaContainsInstantiationFieldsWithoutLoadingAChannel() {
        var schema = service.schema(null, "rss", "rss", "route_template");

        assertThat(schema.getFields()).extracting("fieldKey")
                .contains("route", "routeTemplate", "requiresInstantiation");
        assertThat(schema.getSourceUrlConfigured()).isFalse();
        assertThat(schema.getCredentialStatus()).isEqualTo("not_required");
    }

    @Test
    void configDiffShowsParserFieldsButRedactsSecretsAndUnknownExtensions() {
        var changes = service.configChanges(
                "{\"sourceName\":\"title\",\"headers\":{\"Authorization\":\"before-secret\"},\"privateExtension\":\"old-secret\"}",
                "{\"sourceName\":\"headline\",\"headers\":{\"Authorization\":\"after-secret\"},\"privateExtension\":\"new-secret\"}",
                "rss", "executable_channel", "rss");
        assertThat(changes).hasSize(3);
        assertThat(changes.toString()).contains("headline", "title").doesNotContain("before-secret", "after-secret", "old-secret", "new-secret");
        assertThat(changes).allMatch(change -> change.getHighRisk());
    }

    private TbInspirationChannel channel() {
        TbInspirationChannel channel = new TbInspirationChannel();
        channel.setId(10L);
        channel.setDeleted(0);
        channel.setSourceKind("rss");
        channel.setCollectMode("rss");
        channel.setEntryType("executable_channel");
        channel.setConfigSchemaVersion("channel-json-v2");
        channel.setConfigJson("""
                {
                  "sourceTimezone": "data.list",
                  "sourceName": "title",
                  "privateExtension": "private-value",
                  "headers": {"X-Internal": "redacted"}
                }
                """);
        channel.setTemplateSchemaJson("{\"type\":\"object\",\"properties\":{\"accountId\":{\"type\":\"string\"}}}");
        channel.setSourceUrl("https://api.example.com/list");
        channel.setAuthMode("bearer_token");
        channel.setCredentialProfileKey("credential-profile-1");
        return channel;
    }
}
