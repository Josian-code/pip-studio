package com.pip.studio.module.account.service;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.PlatformConnectionFieldTypeEnum;
import com.pip.studio.common.enums.PlatformConnectionMethodTypeEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.account.model.dto.PlatformConnectionConfigSpecDTO;
import jakarta.validation.Validation;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** 参数定义的真实输入边界；不连接数据库或供应商。 */
class PlatformConnectionConfigServiceTest {
    private final ValidatorFactory factory = Validation.buildDefaultValidatorFactory();
    private final PlatformConnectionConfigService service = new PlatformConnectionConfigService(factory.getValidator());

    @AfterEach
    void closeValidator() { factory.close(); }

    @Test
    void strictPersistedDefinitionRejectsUnknownDuplicateAndCoercedValues() {
        var valid = JsonPayloads.toJsonString(new PlatformConnectionConfigSpecDTO(1, List.of(method(
                field("accessToken", PlatformConnectionFieldTypeEnum.PASSWORD, true, List.of())))));
        assertThat(PlatformConnectionConfigSpecDTO.parse(valid).methods()).hasSize(1);
        for (String malformed : List.of(
                valid.replace("\"schemaVersion\":1", "\"schemaVersion\":1.8"),
                valid.replace("\"schemaVersion\":1", "\"schemaVersion\":\"1\""),
                valid.replace("\"schemaVersion\":1", "\"schemaVersion\":null"),
                valid.replace("\"schemaVersion\":1", "\"schemaVersion\":1,\"schemaVersion\":1"),
                valid.replace("\"required\":false", "\"required\":\"false\""),
                valid.replace("\"label\":\"参数\"", "\"label\":4"),
                valid.replace("\"schemaVersion\":1", "\"unknownField\":\"value\",\"schemaVersion\":1"),
                valid + " {}",
                "null")) {
            assertThatThrownBy(() -> PlatformConnectionConfigSpecDTO.parse(malformed))
                    .as("拒绝参数定义: %s", malformed)
                    .isInstanceOf(BusinessException.class).extracting("codeInt")
                    .isEqualTo(Code.ACCOUNT_DATA_CONFLICT.getCode());
        }
    }

    @Test
    void duplicateMethodsAndFieldsCannotProduceAmbiguousForms() {
        var field = field("accountName", PlatformConnectionFieldTypeEnum.TEXT, false, List.of());
        var method = method(field);
        rejects(new PlatformConnectionConfigSpecDTO(1, List.of(method, method)));
        rejects(new PlatformConnectionConfigSpecDTO(1, List.of(method(field, field))));
    }

    @Test
    void tokenLikeParametersNeverBecomeOrdinaryMetadataOrSelectValues() {
        for (String key : List.of("accessToken", "refresh_token", "clientSecret", "api_key", "cookie", "authorization")) {
            rejects(new PlatformConnectionConfigSpecDTO(1, List.of(method(
                    field(key, PlatformConnectionFieldTypeEnum.TEXT, false, List.of())))));
        }
        rejects(new PlatformConnectionConfigSpecDTO(1, List.of(method(
                field("session", PlatformConnectionFieldTypeEnum.PASSWORD, false, List.of())))));
        rejects(new PlatformConnectionConfigSpecDTO(1, List.of(method(
                field("session", PlatformConnectionFieldTypeEnum.TEXT, true, List.of())))));
        rejects(new PlatformConnectionConfigSpecDTO(1, List.of(method(
                field("externalAccountId", PlatformConnectionFieldTypeEnum.PASSWORD, true, List.of())))));
    }

    @Test
    void selectionAndFieldBoundsAreValidatedBeforeSaving() {
        rejects(new PlatformConnectionConfigSpecDTO(1, List.of(method(
                field("region", PlatformConnectionFieldTypeEnum.SELECT, false, List.of())))));
        var option = new PlatformConnectionConfigSpecDTO.OptionDTO("a", "A");
        rejects(new PlatformConnectionConfigSpecDTO(1, List.of(method(
                field("region", PlatformConnectionFieldTypeEnum.SELECT, false, List.of(option, option))))));
        var options = IntStream.range(0, 51).mapToObj(index ->
                new PlatformConnectionConfigSpecDTO.OptionDTO("v" + index, "选项")).toList();
        rejects(new PlatformConnectionConfigSpecDTO(1, List.of(method(
                field("region", PlatformConnectionFieldTypeEnum.SELECT, false, options)))));
        rejects(new PlatformConnectionConfigSpecDTO(1, List.of(method(new PlatformConnectionConfigSpecDTO.FieldDTO(
                "externalAccountId", "身份", PlatformConnectionFieldTypeEnum.TEXT, false, false, 256, List.of())))));
        assertThat(service.validate(new PlatformConnectionConfigSpecDTO(1, List.of(method(
                field("region", PlatformConnectionFieldTypeEnum.SELECT, false, List.of(option)))))).methods()).hasSize(1);
    }

    @Test
    void onlyHistoricWechatGetsAnImplementedManualCredentialDefault() {
        var wechat = service.resolve("wechat_mp", PlatformConnectionConfigSpecDTO.parse("{}"));
        assertThat(wechat.methods().getFirst().strategyKey()).isEqualTo("wechat_app_secret");
        assertThat(wechat.methods().getFirst().fields()).extracting(PlatformConnectionConfigSpecDTO.FieldDTO::key)
                .containsExactly("externalAccountId", "secret");
        assertThat(service.resolve("douyin", PlatformConnectionConfigSpecDTO.empty()).methods()).isEmpty();
    }

    @Test
    void guidanceRoundTripsWithoutChangingCredentialCompatibility() {
        var original = method(field("secret", PlatformConnectionFieldTypeEnum.PASSWORD, true, List.of()));
        var field = original.fields().getFirst();
        var guide = new PlatformConnectionConfigSpecDTO.GuideDTO(List.of("打开账号设置", "复制访问密钥"), "https://example.com/help");
        var guidedField = new PlatformConnectionConfigSpecDTO.FieldDTO(field.key(), field.label(), field.inputType(),
                field.required(), field.secret(), field.maxLength(), field.options(), null, "粘贴密钥", "账号设置中的访问密钥");
        var guided = new PlatformConnectionConfigSpecDTO.MethodDTO(original.key(), original.type(), original.displayName(),
                original.description(), original.strategyKey(), List.of(guidedField), null, null, null, guide);
        var config = new PlatformConnectionConfigSpecDTO(1, List.of(guided));
        assertThat(service.validate(PlatformConnectionConfigSpecDTO.parse(JsonPayloads.toJsonString(config)))).isEqualTo(config);
        assertThat(service.methodHash(guided)).isEqualTo(service.methodHash(original));
        var projected = com.pip.studio.module.account.model.dto.AccountConnectionParametersDTO.MethodDTO.from(guided, false);
        assertThat(projected.guide()).isEqualTo(guide);
        assertThat(projected.fields().getFirst().helpText()).isEqualTo(guidedField.helpText());
        assertThat(projected.connectionSupported()).isFalse();
        assertThat(JsonPayloads.toJsonString(original)).doesNotContain("guide", "placeholder", "helpText");
    }

    @Test
    void invalidGuidanceCannotIntroduceExecutableLinksOrUnboundedInstructions() {
        for (String url : List.of("javascript:alert(1)", "data:text/html,test", "https://user:pass@example.com/", "/relative", "https://")) {
            var guide = new PlatformConnectionConfigSpecDTO.GuideDTO(List.of("打开帮助"), url);
            rejects(new PlatformConnectionConfigSpecDTO(1, List.of(new PlatformConnectionConfigSpecDTO.MethodDTO(
                    "token", PlatformConnectionMethodTypeEnum.TOKEN, "填写密钥", null, null, List.of(), null, null, null, guide))));
        }
        for (var steps : List.of(List.of(" "), List.of("x".repeat(301)), java.util.Collections.nCopies(9, "步骤"))) {
            rejects(new PlatformConnectionConfigSpecDTO(1, List.of(new PlatformConnectionConfigSpecDTO.MethodDTO(
                    "token", PlatformConnectionMethodTypeEnum.TOKEN, "填写密钥", null, null, List.of(), null, null, null,
                    new PlatformConnectionConfigSpecDTO.GuideDTO(steps, null)))));
        }
    }

    @Test
    void legacyGuidanceDefaultsDoNotReclassifyFieldsOrExposeSystemApplicationFields() {
        var privateField = new PlatformConnectionConfigSpecDTO.FieldDTO("clientSecret", "系统 Secret",
                PlatformConnectionFieldTypeEnum.PASSWORD, true, true, 255, List.of(), "systemApplication");
        var original = new PlatformConnectionConfigSpecDTO.MethodDTO("oauth", PlatformConnectionMethodTypeEnum.OAUTH,
                "授权", null, null, List.of(privateField), "oauth2", "redirect", List.of("serverApi"));
        var resolved = service.resolve("douyin", new PlatformConnectionConfigSpecDTO(2, List.of(original))).methods().getFirst();
        assertThat(resolved.guide().steps()).isNotEmpty();
        assertThat(service.methodHash(resolved)).isEqualTo(service.methodHash(original));
        assertThat(resolved.fields()).isEqualTo(original.fields());
        assertThat(com.pip.studio.module.account.model.dto.AccountConnectionParametersDTO.MethodDTO.from(resolved, false).fields()).isEmpty();
        var custom = new PlatformConnectionConfigSpecDTO.MethodDTO(original.key(), original.type(), "授权", null, null,
                original.fields(), original.authProtocol(), original.interaction(), original.executionModes(),
                new PlatformConnectionConfigSpecDTO.GuideDTO(List.of(), null));
        assertThat(service.resolve("douyin", new PlatformConnectionConfigSpecDTO(2, List.of(custom))).methods().getFirst().guide().steps()).isEmpty();
    }

    private void rejects(PlatformConnectionConfigSpecDTO config) {
        assertThatThrownBy(() -> service.validate(config)).isInstanceOf(BusinessException.class)
                .extracting("codeInt").isEqualTo(Code.PARAM_VERIFY_FAILED.getCode());
    }

    private PlatformConnectionConfigSpecDTO.MethodDTO method(PlatformConnectionConfigSpecDTO.FieldDTO... fields) {
        return new PlatformConnectionConfigSpecDTO.MethodDTO("configured", PlatformConnectionMethodTypeEnum.OAUTH,
                "参数记录", "仅配置，待接入", null, List.of(fields));
    }

    private PlatformConnectionConfigSpecDTO.FieldDTO field(String key, PlatformConnectionFieldTypeEnum type,
            boolean secret, List<PlatformConnectionConfigSpecDTO.OptionDTO> options) {
        return new PlatformConnectionConfigSpecDTO.FieldDTO(key, "参数", type, false, secret, 255, options);
    }
}
