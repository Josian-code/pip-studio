package com.pip.studio.module.ai.model.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.List;

/** 不可变的托管模型调用条件；业务限制由数据库版本管理，不与部署密钥混存。 */
public record ManagedModelSpecDTO(
        @NotNull @Min(1) @Max(1) @Schema(description = "格式版本，目前为 1") Integer schemaVersion,
        @NotBlank @Pattern(regexp = "[a-z][a-z0-9_.-]{0,63}")
        @Schema(description = "部署端点引用，不是任意 URL 或密钥") String endpointRef,
        @NotBlank @Size(max = 255) @Schema(description = "实际模型或部署名称，不自动猜测默认型号") String model,
        @NotNull @Min(1) @Max(200000) @Schema(description = "单次输入字符上限，不是 token 数") Integer maxInputCharacters,
        @Min(1) @Max(131072) @Schema(description = "文本最大输出 token 数；图片必须为空") Integer maxOutputTokens,
        @NotNull @Min(1) @Max(600) @Schema(description = "单次调用超时上限，秒；协议实现仍需执行该限制") Integer timeoutSeconds,
        @NotNull @Size(max = 32) @Schema(description = "图片允许的显式 WxH，文本必须为空列表；不是供应商已验证的证据")
        List<@NotBlank @Pattern(regexp = "[1-9][0-9]{0,4}x[1-9][0-9]{0,4}") String> imageSizes,
        @NotBlank @Size(max = 2000) @Schema(description = "管理员登记的数据处理说明；未知项应明确未核实，不保证供应商绝不保留")
        String dataHandlingNotice,
        @Valid @JsonInclude(JsonInclude.Include.NON_NULL)
        @Schema(description = "可选的不可变文本额度价格；未登记时不能用于托管计费")
        TextModelPriceSpecDTO textPrice,
        @Valid @JsonInclude(JsonInclude.Include.NON_NULL)
        @Schema(description = "托管图片单张固定额度；历史无价格图片策略仍可读，但不可用于新创作")
        ImageModelPriceSpecDTO imagePrice) {
    public ManagedModelSpecDTO {
        imageSizes = imageSizes == null ? null : List.copyOf(imageSizes);
    }
}
