package com.pip.studio.module.external.ai.model.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 托管文本单次协议输入；目标地址和秘密只能从部署引用读取，不接受任意请求头或额外正文参数。
 *
 * @param endpointRef 固定部署引用
 * @param endpointIdentityHash 冻结的部署身份
 * @param model 原策略型号
 * @param systemPrompt 原系统提示词，不写日志
 * @param userPrompt 原用户提示词，不写日志
 * @param temperature 可选温度；为空时不传，不自行补默认值
 * @param maxInputCharacters 原策略总输入字符上限
 * @param maxOutputTokens 原策略输出 token 上限
 * @param timeoutSeconds 包括正文读取的单次请求截止时间，秒
 */
public record ManagedTextCallRequestDTO(
        @NotNull @Pattern(regexp = "[a-z][a-z0-9_.-]{0,63}") String endpointRef,
        @NotNull @Pattern(regexp = "[a-f0-9]{64}") String endpointIdentityHash,
        @NotNull @Pattern(regexp = "[A-Za-z0-9][A-Za-z0-9._:/-]{0,254}") String model,
        @NotNull @Size(max = 200000) String systemPrompt,
        @NotBlank @Size(max = 200000) String userPrompt,
        @DecimalMin("0") @DecimalMax("2") Double temperature,
        @Min(1) @Max(200000) int maxInputCharacters,
        @Min(1) @Max(131072) int maxOutputTokens,
        @Min(1) @Max(600) int timeoutSeconds) {
    /** 参与 AI 步骤摘要的协议语义：标准非流式、Bearer、max_tokens、无工具、无额外参数。 */
    public static final String CONTRACT = "managed-openai-text-v1";

    @Override
    public String toString() {
        return "ManagedTextCallRequestDTO[contract=" + CONTRACT + "]";
    }
}
