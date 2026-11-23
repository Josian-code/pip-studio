package com.pip.studio.module.content.service;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.CreationModelRoleEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.ai.model.dto.ManagedTextStepInputDTO;
import com.pip.studio.module.ai.model.dto.WorkspaceTextStepInputDTO;
import com.pip.studio.module.ai.service.WorkspaceTextModelInvocationService;
import com.pip.studio.common.enums.ModelSelectionReasonEnum;
import com.pip.studio.module.content.model.dto.ContentEditSelectionSnapshotDTO;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;

/** 新工作稿选区的单步文本输入编译；报价不创建任务，也不执行模型。 */
@Service
@RequiredArgsConstructor
public class ContentEditTextInputService {
    /** 托管文本步骤冻结格式。 */
    private static final int STEP_SCHEMA_VERSION = 1;
    /** 选区局部改写的模型采样温度。 */
    private static final double TEMPERATURE = 0.3D;
    /** 来源正文和用户指令都按数据处理；只返回替换选区的纯文本。 */
    private java.util.function.Function<CreationPromptLibrary.Template, String> promptText = CreationPromptLibrary.Template::original;
    @org.springframework.beans.factory.annotation.Autowired
    void configurePrompts(CreationPromptLibrary library) { promptText = library::resolve; }

    private final WorkspaceTextModelInvocationService workspaceModels;

    /**
     * 依据已锁定的精确工作稿和要求冻结策略、提示词及报价，不调用模型。
     * @param context 原空间与操作者
     * @param snapshot 已经过双 CAS 和版本化精确选区核对的快照
     * @param instruction 用户本次局部修改要求
     * @return 可与原稿同事务保存的受控文本步骤
     */
    public Compiled compile(WorkspaceRequestContext context, ContentEditSelectionSnapshotDTO snapshot,
            String instruction) {
        return compile(context, snapshot, instruction, "replace");
    }

    /** 新选区编辑使用用户执行模型，只有明确的插入操作才允许零宽光标。 */
    public Compiled compile(WorkspaceRequestContext context, ContentEditSelectionSnapshotDTO snapshot,
            String instruction, String operation) {
        if (!"replace".equals(operation) && !"insertAfter".equals(operation)) throw new BusinessException(Code.CONTENT_REVISION_INVALID);
        var model = workspaceModels.defaultModel(context, CreationModelRoleEnum.EXECUTOR);
        if (model == null || model.reason() != ModelSelectionReasonEnum.CONFIGURED) throw new BusinessException(Code.MODEL_SELECTION_INVALID);
        var base = snapshot.base();
        String prompt = JsonPayloads.toJsonString(new EditData(base.document().title(),
                base.document().summary(), snapshot.selection().selectedText(), instruction, operation,
                "insertAfter".equals(operation) ? insertionContext(snapshot) : null));
        String system = promptText.apply("insertAfter".equals(operation) ? CreationPromptLibrary.Template.INSERT : CreationPromptLibrary.Template.REPLACE);
        var step = new WorkspaceTextStepInputDTO(STEP_SCHEMA_VERSION, model, system, prompt, TEMPERATURE, 4096, 240);
        workspaceModels.verify(context, step);
        return new Compiled(null, workspaceModels.inputHash(step), null, step);
    }

    /** 读取持久化输入时只验证冻结摘要，不追随当前默认配置。 */
    public String workspaceHash(WorkspaceTextStepInputDTO input) { return workspaceModels.inputHash(input); }

    /** 不包含部署密钥的原样输入与最高额度。 */
    public record Compiled(ManagedTextStepInputDTO step, String inputHash, BigDecimal maximumQuotaUnits,
            WorkspaceTextStepInputDTO workspaceStep) {
        public Compiled(ManagedTextStepInputDTO step, String inputHash, BigDecimal maximumQuotaUnits) {
            this(step, inputHash, maximumQuotaUnits, null);
        }
    }

    /** 只从已锁定文档提取光标两侧的局部文字，空段续写也保留前后段落语境。 */
    private InsertionContext insertionContext(ContentEditSelectionSnapshotDTO snapshot) {
        var selection = snapshot.selection();
        var range = selection.range();
        var path = range == null ? selection.path().subList(0, selection.path().size() - 1) : range.blockPath();
        int childIndex = range == null ? selection.path().getLast() : range.endChildIndex();
        int offset = range == null ? selection.endOffset() : range.endOffset();
        var block = snapshot.base().document().richText();
        com.fasterxml.jackson.databind.JsonNode siblings = null;
        int blockIndex = -1;
        for (int index : path) {
            siblings = block.path("content");
            blockIndex = index;
            block = siblings.path(index);
        }
        var before = new StringBuilder();
        var after = new StringBuilder();
        if (siblings != null) for (int index = Math.max(0, blockIndex - 2); index < blockIndex; index++)
            before.append(String.join("", siblings.path(index).findValuesAsText("text"))).append('\n');
        int index = 0;
        for (var child : block.path("content")) {
            String text = "hardBreak".equals(child.path("type").asText()) ? "\n" : child.path("text").asText("");
            if (index < childIndex) before.append(text);
            else if (index > childIndex) after.append(text);
            else { before.append(text, 0, offset); after.append(text.substring(offset)); }
            index++;
        }
        if (siblings != null) for (index = blockIndex + 1; index < Math.min(siblings.size(), blockIndex + 3); index++)
            after.append('\n').append(String.join("", siblings.path(index).findValuesAsText("text")));
        int start = Math.max(0, before.length() - 2000);
        if (start > 0 && Character.isLowSurrogate(before.charAt(start))) start++;
        int end = Math.min(2000, after.length());
        if (end > 0 && end < after.length() && Character.isHighSurrogate(after.charAt(end - 1))) end--;
        return new InsertionContext(before.substring(start), after.substring(0, end));
    }

    private record InsertionContext(String beforeCursor, String afterCursor) { }

    private record EditData(String title, String summary, String selectedText, String instruction, String operation,
            @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
            InsertionContext insertionContext) {
    }
}
