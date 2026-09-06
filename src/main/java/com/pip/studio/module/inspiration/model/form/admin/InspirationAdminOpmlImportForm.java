package com.pip.studio.module.inspiration.model.form.admin;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;
import java.util.Map;

@Data
public class InspirationAdminOpmlImportForm {
    @NotBlank
    @Size(max = 64)
    private String previewToken;
    @NotEmpty
    @Size(max = 5000)
    private List<@NotBlank @Size(max = 64) String> selectedKeys;
    @NotNull
    @Valid
    private InspirationAdminChannelCreateForm defaults;

    @NotNull
    @Size(max = 5000)
    @io.swagger.v3.oas.annotations.media.Schema(description = "已选预览项的平台覆盖；未覆盖项使用 defaults.platformId")
    private Map<@NotBlank @Size(max = 64) String, @NotNull @Positive Long> platformOverrides = Map.of();
}
