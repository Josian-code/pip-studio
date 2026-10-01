package com.pip.studio.module.content.model.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.pip.studio.common.enums.CreationContentTypeEnum;
import com.pip.studio.common.enums.CreationEntryEnum;
import com.pip.studio.common.enums.CreationMethodEnum;
import com.pip.studio.common.enums.CreationModeEnum;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.util.List;

/** 两种入口共用的可编辑输入；缺少方式、形式或资料仍可保存草稿。 */
public record CreativeBriefInputDTO(
        @NotNull @Schema(description = "creation/inspiration；仅是产品入口，不是执行来源身份") CreationEntryEnum entry,
        @NotNull @Schema(description = "social/general") CreationModeEnum creationMode,
        @Schema(description = "四方式；尚未选择可空，灵感入口固定 inspiration") CreationMethodEnum creationMethod,
        @Schema(description = "四目标形式，尚未选择可空；不由来源类型推断") CreationContentTypeEnum contentType,
        @Pattern(regexp = "[a-zA-Z][a-zA-Z0-9_.-]{0,63}")
        @Schema(description = "表现子型，可空；实际支持由生产与平台能力核实") String presentationSubtype,
        @Positive @Schema(description = "社交模式显式账号，可空表示尚未选择；通用模式必须为空") Long accountId,
        @Pattern(regexp = "[a-z][a-z0-9_.-]{1,127}")
        @Schema(description = "社交模式可选实际场景；通用模式必须为空") String sceneKey,
        @Size(max = 8000) @Schema(description = "本次创作意图，允许未填完保存") String intent,
        @Valid @Schema(description = "本次条件，不自动写入长期画像") CreativeRequirementsDTO requirements,
        @Size(max = 20) @Schema(description = "有序来源引用，最多 20 条；不因添加辅助资料改变方式")
        List<@NotNull @Valid CreativeSourceInputDTO> sources,
        @Valid @JsonInclude(JsonInclude.Include.NON_NULL)
        @Schema(description = "服务端采用的复刻方法；历史草稿可空，不是 AI 分析证明") CreativeReplicaMethodDTO replicaMethod,
        @Size(max = 50) @Schema(description = "针对来源事实冲突的用户明确决策；不等于事实真实性证明")
        List<@NotNull @Valid CreativeFactDecisionDTO> factDecisions) {
    /**
     * 兼容没有事实冲突决策字段的历史内部调用；新代码应显式传入 factDecisions。
     */
    public CreativeBriefInputDTO(CreationEntryEnum entry, CreationModeEnum creationMode,
            CreationMethodEnum creationMethod, CreationContentTypeEnum contentType,
            String presentationSubtype, Long accountId, String sceneKey, String intent,
            CreativeRequirementsDTO requirements, List<CreativeSourceInputDTO> sources,
            CreativeReplicaMethodDTO replicaMethod) {
        this(entry, creationMode, creationMethod, contentType, presentationSubtype, accountId, sceneKey, intent,
                requirements, sources, replicaMethod, List.of());
    }

    public CreativeBriefInputDTO {
        factDecisions = factDecisions == null ? List.of() : List.copyOf(factDecisions);
    }
}
