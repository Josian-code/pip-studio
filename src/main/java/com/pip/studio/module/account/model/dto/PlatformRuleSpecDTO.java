package com.pip.studio.module.account.model.dto;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.pip.studio.common.enums.PlatformFieldSourceEnum;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

/**
 * 平台规则公开规格；字段 Schema 只能使用受限本地 JSON Schema，不执行脚本或远程引用。
 */
@Schema(description = "平台场景规则规格，不包含账号、凭据或灵感来源白名单")
public record PlatformRuleSpecDTO(
        @Schema(description = "规则格式版本：1 固定平台，2 受控协议绑定") int schemaVersion,
        @Schema(description = "已部署连接器稳定标识") String adapterKey,
        @Schema(description = "最低连接器协议版本，包含边界") int minAdapterVersion,
        @Schema(description = "最高连接器协议版本，包含边界") int maxAdapterVersion,
        @Schema(description = "已实现的连接策略标识，不接受 URL 或密钥") String connectionStrategyKey,
        @Schema(description = "账号需要的授权 scope，缺少 scope 不允许提交") List<String> requiredScopes,
        @Schema(description = "发布字段的受限本地 JSON Schema") JsonNode fieldsSchema,
        @Schema(description = "可显示的字段名称、来源、确认属性") List<FieldDTO> fields,
        @Schema(description = "按角色配置的媒体规则") List<MediaRuleDTO> mediaRules,
        @Schema(description = "样式策略标识，具体代码实现归适配服务") String stylePolicyKey,
        @Schema(description = "样式策略版本") int stylePolicyVersion,
        @JsonInclude(JsonInclude.Include.NON_NULL)
        @Schema(description = "规则 v2 的无秘密绑定；历史 v1 必须缺省，不改变原摘要")
        PlatformProtocolBindingSpecDTO protocolBinding
) {
    /** 既有固定规则构造保持原字段与序列化，不将 null 绑定写入历史规则。 */
    public PlatformRuleSpecDTO(int schemaVersion, String adapterKey, int minAdapterVersion, int maxAdapterVersion,
            String connectionStrategyKey, List<String> requiredScopes, JsonNode fieldsSchema, List<FieldDTO> fields,
            List<MediaRuleDTO> mediaRules, String stylePolicyKey, int stylePolicyVersion) {
        this(schemaVersion, adapterKey, minAdapterVersion, maxAdapterVersion, connectionStrategyKey, requiredScopes,
                fieldsSchema, fields, mediaRules, stylePolicyKey, stylePolicyVersion, null);
    }

    /** 字段显示与来源策略，条件必填由受限 fieldsSchema 描述。 */
    public record FieldDTO(
            @Schema(description = "字段 key，必须在 fieldsSchema.properties 中存在") String key,
            @Schema(description = "中文字段名称") String label,
            @Schema(description = "来源 content/account/material/user，禁止执行表达式") PlatformFieldSourceEnum source,
            @Schema(description = "是否必须由用户确认事实声明") boolean userConfirmationRequired
    ) {}

    /** 通用媒体约束，仅描述规格，不声明任何生成器已就绪。 */
    public record MediaRuleDTO(
            @Schema(description = "媒体角色，例如 cover 或 images") String role,
            @Schema(description = "实际 MIME 白名单") List<String> mimeTypes,
            @Schema(description = "最少数量") int minCount,
            @Schema(description = "最多数量") int maxCount,
            @Schema(description = "单文件最大字节数；未核实的平台限制留空，不代表无限制") Long maxBytes,
            @Schema(description = "最小像素宽度，可省略") Integer minWidthPx,
            @Schema(description = "最大像素宽度，可省略") Integer maxWidthPx,
            @Schema(description = "最小像素高度，可省略") Integer minHeightPx,
            @Schema(description = "最大像素高度，可省略") Integer maxHeightPx
    ) {}
}
