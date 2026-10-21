package com.pip.studio.module.account.service;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.PlatformConnectionFieldTypeEnum;
import com.pip.studio.common.enums.PlatformConnectionMethodTypeEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.account.model.dto.PlatformConnectionConfigSpecDTO;
import jakarta.validation.Validator;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** 平台表单定义的结构校验与历史默认，不调用外部平台或改变能力开关。 */
@Service
@RequiredArgsConstructor
public class PlatformConnectionConfigService {
    /** 必须按秘密处理的字段键片段，防止将 Token 保存为普通元数据。 */
    private static final Set<String> SECRET_KEY_FRAGMENTS = Set.of(
            "secret", "token", "password", "passwd", "apikey", "authorization", "cookie");
    private final Validator validator;

    /** 校验有界定义与跨字段约束；返回原定义，不填入任何凭据或动态授权结论。 */
    public PlatformConnectionConfigSpecDTO validate(PlatformConnectionConfigSpecDTO config) {
        if (config == null || !validator.validate(config).isEmpty()) throw invalid();
        var methodKeys = new HashSet<String>();
        for (var method : config.methods()) {
            if (method == null || !methodKeys.add(method.key())) throw invalid();
            if (method.guide() != null && method.guide().helpUrl() != null && !method.guide().helpUrl().isBlank()) {
                try {
                    var url = java.net.URI.create(method.guide().helpUrl());
                    if (!("https".equalsIgnoreCase(url.getScheme()) || "http".equalsIgnoreCase(url.getScheme()))
                            || url.getHost() == null || url.getRawUserInfo() != null) throw invalid();
                } catch (IllegalArgumentException exception) { throw invalid(); }
            }
            if (config.schemaVersion() == 1
                    ? method.authProtocol() != null || method.interaction() != null || method.executionModes() != null
                    : method.authProtocol() == null || method.interaction() == null || method.executionModes() == null
                        || method.executionModes().isEmpty()
                        || method.executionModes().stream().distinct().count() != method.executionModes().size()) throw invalid();
            var fieldKeys = new HashSet<String>();
            for (var field : method.fields()) {
                if (field == null || !fieldKeys.add(field.key())
                        || config.schemaVersion() == 1 && field.valueOwner() != null
                        || config.schemaVersion() == 2 && field.valueOwner() == null
                        || field.secret() != (field.inputType() == PlatformConnectionFieldTypeEnum.PASSWORD)
                        || !field.secret() && sensitiveKey(field.key())) throw invalid();
                if ("externalAccountId".equals(field.key()) && (field.secret() || field.maxLength() > 255)) throw invalid();
                var options = field.options() == null ? List.<PlatformConnectionConfigSpecDTO.OptionDTO>of() : field.options();
                if (field.inputType() == PlatformConnectionFieldTypeEnum.SELECT ? options.isEmpty() : !options.isEmpty()) throw invalid();
                var optionKeys = new HashSet<String>();
                if (options.stream().anyMatch(option -> option == null || !optionKeys.add(option.value()))) throw invalid();
            }
        }
        return config;
    }

    /** 方法摘要排除显示文字和排序，仅实质定义变化使采用的参数版本失效。 */
    public String methodHash(PlatformConnectionConfigSpecDTO.MethodDTO method) {
        var root = com.pip.studio.common.util.JsonPayloads.objectNode();
        root.put("key", method.key()).put("type", method.type().getValue()).put("strategyKey", method.strategyKey());
        root.put("authProtocol", method.authProtocol()).put("interaction", method.interaction());
        root.set("executionModes", com.pip.studio.common.util.JsonPayloads.toJsonNode(
                method.executionModes() == null ? null : method.executionModes().stream().sorted().toList()));
        var fields = root.putArray("fields");
        method.fields().stream().sorted(java.util.Comparator.comparing(PlatformConnectionConfigSpecDTO.FieldDTO::key)).forEach(field -> {
            var value = fields.addObject();
            value.put("key", field.key()).put("inputType", field.inputType().getValue())
                    .put("required", field.required()).put("secret", field.secret()).put("maxLength", field.maxLength())
                    .put("valueOwner", field.valueOwner() == null ? "account" : field.valueOwner());
            value.set("options", com.pip.studio.common.util.JsonPayloads.toJsonNode(field.options() == null ? List.of()
                    : field.options().stream().map(PlatformConnectionConfigSpecDTO.OptionDTO::value).sorted().toList()));
        });
        return cn.hutool.crypto.digest.DigestUtil.sha256Hex(root.toString());
    }

    public String definitionHash(PlatformConnectionConfigSpecDTO config) {
        return cn.hutool.crypto.digest.DigestUtil.sha256Hex(com.pip.studio.common.util.JsonPayloads.toJsonString(
                config.methods().stream().sorted(java.util.Comparator.comparing(PlatformConnectionConfigSpecDTO.MethodDTO::key))
                        .map(this::methodHash).toList()));
    }

    /** 历史微信公众号沿用真实 AppID/Secret 协议；其他未配置平台仅建档。 */
    public PlatformConnectionConfigSpecDTO resolve(String platformKey, PlatformConnectionConfigSpecDTO config) {
        validate(config);
        if (!config.methods().isEmpty()) return new PlatformConnectionConfigSpecDTO(config.schemaVersion(),
                config.methods().stream().map(this::withDefaultGuide).toList());
        if (!"wechat_mp".equals(platformKey)) return config;
        return new PlatformConnectionConfigSpecDTO(1, List.of(new PlatformConnectionConfigSpecDTO.MethodDTO(
                "wechat_app_secret", PlatformConnectionMethodTypeEnum.APP_CREDENTIALS, "填写 AppID / AppSecret",
                "使用你管理的公众号开发者凭据连接。",
                "wechat_app_secret", List.of(
                new PlatformConnectionConfigSpecDTO.FieldDTO("externalAccountId", "AppID",
                        PlatformConnectionFieldTypeEnum.TEXT, true, false, 255, List.of(), null, "填写公众号 AppID", "在公众号对应的开发者控制台查看 AppID。"),
                new PlatformConnectionConfigSpecDTO.FieldDTO("secret", "AppSecret",
                        PlatformConnectionFieldTypeEnum.PASSWORD, true, true, 4096, List.of(), null, "填写公众号 AppSecret", "由公众号管理员在开发者控制台获取；请勿填写消息校验 Token。")),
                null, null, null, new PlatformConnectionConfigSpecDTO.GuideDTO(List.of(
                    "登录微信开发者平台，选择你要连接的公众号。",
                    "准备该公众号的 AppID 和 AppSecret，按下方提示填写。",
                    "保存后点击检查连接；如提示 IP 白名单问题，请联系管理员确认服务器出口 IP。"),
                    "https://developers.weixin.qq.com/platform"))));
    }

    /** 历史定义补充用户步骤，不改参数、协议、归属或技术摘要；显式指引始终优先。 */
    private PlatformConnectionConfigSpecDTO.MethodDTO withDefaultGuide(PlatformConnectionConfigSpecDTO.MethodDTO method) {
        if (method.guide() != null) return method;
        var steps = switch (method.type()) {
            case APP_CREDENTIALS -> List.of("打开该平台的开发者控制台，找到此账号对应的应用信息。", "填写应用 ID，并在下一步安全填写 Secret。");
            case TOKEN -> List.of("在平台的账号或开发者设置中获取访问密钥。", "点击下一步，安全填写 Token 或 API Key。");
            case OAUTH -> List.of("接入完成后，前往平台登录并确认授权。", "返回后自动读取账号信息，无需手动复制 Token。");
            case QR_CODE -> List.of("接入完成后，使用平台 App 扫码并确认登录。", "登录成功后自动读取账号信息。");
            case LOCAL_SESSION -> List.of("接入完成后，在打开的平台登录窗口中登录自己的账号。", "登录状态由连接程序保存，无需手动复制 Cookie。");
            case NONE -> List.of("先完善账号画像和创作偏好，需要发送作品时再连接平台。");
        };
        var guide = new PlatformConnectionConfigSpecDTO.GuideDTO(steps, null);
        if ("wechat_app_secret".equals(method.strategyKey())) guide = new PlatformConnectionConfigSpecDTO.GuideDTO(
                List.of("登录微信开发者平台，选择要连接的公众号。", "准备公众号的 AppID 和 AppSecret，按下方提示填写。",
                        "保存后检查连接；如提示 IP 白名单问题，请联系管理员确认服务器出口 IP。"), "https://developers.weixin.qq.com/platform");
        return new PlatformConnectionConfigSpecDTO.MethodDTO(method.key(), method.type(), method.displayName(),
                method.description(), method.strategyKey(), method.fields(), method.authProtocol(), method.interaction(),
                method.executionModes(), guide);
    }

    private boolean sensitiveKey(String key) {
        var normalized = key.toLowerCase(Locale.ROOT).replace("_", "");
        return SECRET_KEY_FRAGMENTS.stream().anyMatch(normalized::contains);
    }

    private BusinessException invalid() {
        return new BusinessException(Code.PARAM_VERIFY_FAILED, "平台连接参数定义无效，请检查字段类型、数量与秘密属性");
    }
}
