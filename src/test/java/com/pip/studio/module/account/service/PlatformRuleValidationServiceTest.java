package com.pip.studio.module.account.service;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.account.model.dto.PlatformRuleSpecDTO;
import com.pip.studio.module.account.model.dto.PlatformProtocolBindingSpecDTO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PlatformRuleValidationServiceTest {
    private final PlatformRuleValidationService service = new PlatformRuleValidationService();

    @Test
    void roundTripIgnoresJsonbObjectOrderButPreservesArrays() {
        var compiled = service.compile(PlatformRuleTestFixtures.rule());
        ObjectNode source = (ObjectNode) JsonPayloads.parseJson(compiled.ruleJson());
        ObjectNode reversed = JsonPayloads.objectNode();
        var keys = new ArrayList<String>();
        source.fieldNames().forEachRemaining(keys::add);
        Collections.reverse(keys);
        keys.forEach(key -> reversed.set(key, source.get(key)));

        assertThat(service.read(reversed.toString()).ruleHash()).isEqualTo(compiled.ruleHash());
        ((ObjectNode) reversed.get("fields").get(0)).put("label", "新的标题名称");
        assertThat(service.read(reversed.toString()).ruleHash()).isNotEqualTo(compiled.ruleHash());
        assertThat(compiled.spec().fields().getFirst().label()).isEqualTo("标题");
    }

    @Test
    void delegatesConditionalRequiredAndUnknownFieldsToJsonSchema() {
        var rule = PlatformRuleTestFixtures.rule();
        assertThat(service.acceptsFields(rule, JsonPayloads.parseJson("""
                {"title":"test", "hasCover":false}
                """))).isTrue();
        assertThat(service.acceptsFields(rule, JsonPayloads.parseJson("""
                {"title":"test", "hasCover":true}
                """))).isFalse();
        assertThat(service.acceptsFields(rule, JsonPayloads.parseJson("""
                {"title":"test", "hasCover":true, "cover":"asset:123"}
                """))).isTrue();
        assertThat(service.acceptsFields(rule, JsonPayloads.parseJson("""
                {"title":"test", "hasCover":false, "secret":"not-allowed"}
                """))).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"$ref", "$dynamicRef", "$id", "$defs", "pattern", "patternProperties", "script", "x-spel"})
    void rejectsExecutableOrUnboundedSchemaBeforeCompiler(String keyword) {
        var rule = PlatformRuleTestFixtures.rule();
        ((ObjectNode) rule.fieldsSchema()).put(keyword, "https://invalid.example/never-fetch");
        assertInvalid(rule);
    }

    @Test
    void rejectsCustomDialectAndNestedRemoteReference() {
        var rule = PlatformRuleTestFixtures.rule();
        ((ObjectNode) rule.fieldsSchema()).put("$schema", "https://invalid.example/meta");
        assertInvalid(rule);
        var nested = PlatformRuleTestFixtures.rule();
        ((ObjectNode) nested.fieldsSchema().path("properties").path("title"))
                .put("$ref", "file:///etc/passwd");
        assertInvalid(nested);
    }

    @Test
    void acceptsAndValidatesControlledDictionaryAnnotations() {
        var rule = PlatformRuleTestFixtures.rule();
        ((ObjectNode) rule.fieldsSchema().path("properties").path("title"))
                .put("dictionaryKey", "wechat.category");
        assertThat(service.compile(rule).spec().fieldsSchema()
                .path("properties").path("title").path("dictionaryKey").asText())
                .isEqualTo("wechat.category");

        ((ObjectNode) rule.fieldsSchema().path("properties").path("title"))
                .put("dictionaryKey", "https://invalid.example/dictionary");
        assertInvalid(rule);
    }

    @Test
    void rejectsMalformedKeywordValuesAndUndeclaredDependencies() {
        var rule = PlatformRuleTestFixtures.rule();
        ((ObjectNode) rule.fieldsSchema()).put("required", "title");
        assertInvalid(rule);
        rule = PlatformRuleTestFixtures.rule();
        ((ObjectNode) rule.fieldsSchema()).putArray("required").add("missingField");
        assertInvalid(rule);
        rule = PlatformRuleTestFixtures.rule();
        ((ObjectNode) rule.fieldsSchema()).putObject("dependentRequired").putArray("title").add("missingField");
        assertInvalid(rule);
        rule = PlatformRuleTestFixtures.rule();
        ((ObjectNode) rule.fieldsSchema().path("properties").path("title")).put("minLength", 128);
        assertInvalid(rule);
    }

    @Test
    void rejectsExcessiveDepthAndDoesNotRetainMutableSource() {
        var rule = PlatformRuleTestFixtures.rule();
        var compiled = service.compile(rule);
        ((ObjectNode) rule.fieldsSchema().path("properties").path("title")).put("maxLength", 1);
        assertThat(compiled.spec().fieldsSchema().path("properties").path("title").path("maxLength").asInt()).isEqualTo(64);
        ObjectNode cursor = (ObjectNode) rule.fieldsSchema();
        for (int i = 0; i < 14; i++) {
            cursor = cursor.putObject("not");
        }
        assertInvalid(rule);
    }

    @Test
    void rejectsUnknownTopLevelDataAndBadVersionsOrMedia() {
        var rule = PlatformRuleTestFixtures.rule();
        ObjectNode serialized = (ObjectNode) JsonPayloads.toJsonNode(rule);
        serialized.put("inspirationTypes", "article-only");
        assertThatThrownBy(() -> service.read(serialized.toString())).isInstanceOf(BusinessException.class);
        assertInvalid(new PlatformRuleSpecDTO(2, rule.adapterKey(), 1, 2, rule.connectionStrategyKey(),
                rule.requiredScopes(), rule.fieldsSchema(), rule.fields(), rule.mediaRules(), rule.stylePolicyKey(), 1));
        assertInvalid(new PlatformRuleSpecDTO(1, rule.adapterKey(), 2, 1, rule.connectionStrategyKey(),
                rule.requiredScopes(), rule.fieldsSchema(), rule.fields(), rule.mediaRules(), rule.stylePolicyKey(), 1));
        assertInvalid(new PlatformRuleSpecDTO(1, rule.adapterKey(), 1, 2, rule.connectionStrategyKey(),
                rule.requiredScopes(), rule.fieldsSchema(), rule.fields(),
                List.of(new PlatformRuleSpecDTO.MediaRuleDTO("images", List.of("image/*"), 2, 1, 0L, 100, 10, null, null)),
                rule.stylePolicyKey(), 1));
    }

    private void assertInvalid(PlatformRuleSpecDTO spec) {
        assertThatThrownBy(() -> service.compile(spec)).isInstanceOf(BusinessException.class)
                .extracting("codeInt").isEqualTo(Code.PLATFORM_RULE_INVALID.getCode());
    }

    @Test
    void controlledBindingRequiresV2AndParticipatesInCanonicalHash() {
        var fixed = PlatformRuleTestFixtures.rule();
        var binding = new PlatformProtocolBindingSpecDTO(1, "fixture_protocol", 1, "fixture_endpoint");
        var configured = withBinding(fixed, 2, binding);
        var result = service.compile(configured);
        assertThat(result.spec().protocolBinding()).isEqualTo(binding);
        assertThat(service.read(result.ruleJson()).ruleHash()).isEqualTo(result.ruleHash());
        assertThat(service.compile(withBinding(fixed, 2,
                new PlatformProtocolBindingSpecDTO(1, "fixture_protocol", 2, "fixture_endpoint"))).ruleHash())
                .isNotEqualTo(result.ruleHash());
        assertInvalid(withBinding(fixed, 1, binding));
        assertInvalid(withBinding(fixed, 2, null));
        assertInvalid(withBinding(fixed, 2, new PlatformProtocolBindingSpecDTO(1, "https://bad.example", 1, "endpoint")));
        assertInvalid(withBinding(fixed, 2, new PlatformProtocolBindingSpecDTO(2, "protocol", 1, "endpoint")));
        assertThat(service.compile(fixed).ruleJson()).doesNotContain("protocolBinding");
        var oldWithNull = (ObjectNode) JsonPayloads.toJsonNode(fixed);
        oldWithNull.putNull("protocolBinding");
        assertThatThrownBy(() -> service.read(oldWithNull.toString())).isInstanceOf(BusinessException.class);
    }

    private PlatformRuleSpecDTO withBinding(PlatformRuleSpecDTO spec, int version, PlatformProtocolBindingSpecDTO binding) {
        return new PlatformRuleSpecDTO(version, spec.adapterKey(), spec.minAdapterVersion(), spec.maxAdapterVersion(),
                spec.connectionStrategyKey(), spec.requiredScopes(), spec.fieldsSchema(), spec.fields(), spec.mediaRules(),
                spec.stylePolicyKey(), spec.stylePolicyVersion(), binding);
    }
}
