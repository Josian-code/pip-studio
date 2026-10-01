package com.pip.studio.module.content.model.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.pip.studio.common.enums.CreationSourceKindEnum;
import com.pip.studio.common.enums.CreativeSourceRoleEnum;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import jakarta.validation.Valid;

/** 仅接受用户输入引用，不接受客户端填写全文读取成功、授权或服务器证据标志。 */
public record CreativeSourceInputDTO(
        @NotNull @Schema(description = "inspiration/link/material/text") CreationSourceKindEnum kind,
        @Positive @Schema(description = "灵感的归一热点 ID，可空；与渠道条目关系由服务端核实") Long hotspotItemId,
        @Positive @Schema(description = "灵感渠道条目 ID，kind=inspiration 必填") Long channelItemId,
        @Positive @Schema(description = "空间素材 ID，kind=material 必填") Long materialAssetId,
        @Size(max = 2048) @Schema(description = "原文 http/https 链接，仅 kind=link 允许") String url,
        @Size(max = 20000) @Schema(description = "用户提供的文字资料，仅 kind=text 允许") String text,
        @Size(max = 256) @Schema(description = "用户自定义标签，不是服务器核实的原文标题") String label,
        @Size(max = 4000) @Schema(description = "用户本次选中的方向文字，不代表服务端发散候选采用证明") String direction,
        @JsonInclude(JsonInclude.Include.NON_NULL) @Size(max = 1024)
        @Schema(description = "现有文件上传接口返回的空间对象 Key；kind=material 时与素材 ID 二选一，不接受 URL")
        String materialStorageKey,
        @JsonInclude(JsonInclude.Include.NON_NULL)
        @Pattern(regexp = "[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12}")
        @Schema(description = "服务端采用灵感的原请求键；仅 inspiration 使用，后续来源读取核对 Brief 归属")
        String adoptionRequestId,
        @Valid @JsonInclude(JsonInclude.Include.NON_NULL)
        @Schema(description = "仅由旧稿采用服务建立的精确历史来源，普通保存不得创建或修改")
        LegacyContentSourceDTO legacyContent,
        @JsonInclude(JsonInclude.Include.NON_NULL)
        @Schema(description = "文字或上传资料用途：requiredFact/referenceCase/brandAttachment/visualReference；为空保留历史语义，不代表事实核验")
        CreativeSourceRoleEnum role) {
    /** 历史来源没有资料用途，不向原 JSON 添加默认字段或改变摘要。 */
    public CreativeSourceInputDTO(CreationSourceKindEnum kind, Long hotspotItemId, Long channelItemId,
            Long materialAssetId, String url, String text, String label, String direction,
            String materialStorageKey, String adoptionRequestId, LegacyContentSourceDTO legacyContent) {
        this(kind, hotspotItemId, channelItemId, materialAssetId, url, text, label, direction,
                materialStorageKey, adoptionRequestId, legacyContent, null);
    }

    /** 保持旧来源构造方式及 JSON/Hash 语义；新增字段为 null 时不写入旧 JSON。 */
    public CreativeSourceInputDTO(CreationSourceKindEnum kind, Long hotspotItemId, Long channelItemId,
            Long materialAssetId, String url, String text, String label, String direction,
            String materialStorageKey, String adoptionRequestId) {
        this(kind, hotspotItemId, channelItemId, materialAssetId, url, text, label, direction,
                materialStorageKey, adoptionRequestId, null, null);
    }
}
