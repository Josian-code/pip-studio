package com.pip.studio.module.external.ai.model.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import com.fasterxml.jackson.annotation.JsonIgnore;

/** 托管单图请求仅绑定冻结输入和部署身份；不接受 URL、请求头或外部下载地址。 */
public record ManagedImageCallRequestDTO(
        @NotNull @Pattern(regexp = "[a-z][a-z0-9_.-]{0,63}") String endpointRef,
        @NotNull @Pattern(regexp = "[a-f0-9]{64}") String endpointIdentityHash,
        @NotNull @Pattern(regexp = "gpt-image-1") String model,
        @NotBlank @Size(max = 200000) String prompt,
        @NotNull @Pattern(regexp = "1024x1024|1536x1024|1024x1536") String size,
        @Min(1) @Max(200000) int maxInputCharacters,
        @Min(1) @Max(600) int timeoutSeconds,
        @JsonIgnore byte[] referenceImage,
        @Pattern(regexp = "image/png|image/jpeg") String referenceContentType) {
    /** 与冻结图片报价的语义同步：每次只请求一张 high 质量 PNG，必须返回 b64_json。 */
    public static final String CONTRACT = "managed-openai-image-png-high-v1";
    /** 单张受控参考图使用 edits 协议，不能作为原 generations 请求重试。 */
    public static final String REFERENCE_CONTRACT = "managed-openai-image-reference-png-high-v1";

    public ManagedImageCallRequestDTO(String endpointRef, String endpointIdentityHash, String model,
            String prompt, String size, int maxInputCharacters, int timeoutSeconds) {
        this(endpointRef, endpointIdentityHash, model, prompt, size, maxInputCharacters, timeoutSeconds, null, null);
    }

    @Override
    public String toString() {
        return "ManagedImageCallRequestDTO[contract=" + CONTRACT + "]";
    }
}
