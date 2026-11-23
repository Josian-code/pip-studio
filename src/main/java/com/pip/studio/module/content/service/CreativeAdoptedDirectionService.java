package com.pip.studio.module.content.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.content.entity.TbCreativeBriefAdoption;
import com.pip.studio.module.content.mapper.TbCreativeBriefAdoptionMapper;
import com.pip.studio.module.content.model.dto.CreativeAdoptedDirectionDTO;
import com.pip.studio.module.content.model.dto.CreativeSourceInputDTO;
import com.pip.studio.module.inspiration.model.dto.HotspotAdoptionSelectionDTO;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Objects;

/** 仅从 content 永久采用记录读取该 Brief 明确引用的方向，不搜索相似或最新候选。 */
@Service
@RequiredArgsConstructor
public class CreativeAdoptedDirectionService {
    /** 单条已选方向的 JSON 上限，防止异常存量进入来源任务和 Prompt。 */
    static final int MAX_SELECTION_CHARS = 64_000;

    private final TbCreativeBriefAdoptionMapper adoptionMapper;
    private final ObjectMapper objectMapper;

    /**
     * 为来源快照读取已提交的原采用事实；无引用时不推断候选。
     *
     * @param context 明确 Workspace 和操作者，调用方已校验内容及来源权限
     * @param briefId 当前来源任务所属 Brief
     * @param source 规范化的来源引用
     * @return 唯一已选方向或空；错误引用拒绝，不能降级为裸方向
     */
    public CreativeAdoptedDirectionDTO read(WorkspaceRequestContext context, Long briefId, CreativeSourceInputDTO source) {
        if (source.adoptionRequestId() == null) return null;
        var row = adoptionMapper.selectOne(Wrappers.<TbCreativeBriefAdoption>lambdaQuery()
                .eq(TbCreativeBriefAdoption::getWorkspaceId, context.getWorkspaceId())
                .eq(TbCreativeBriefAdoption::getBriefId, briefId)
                .eq(TbCreativeBriefAdoption::getRequestId, source.adoptionRequestId()));
        if (row == null || row.getSelectedJson() == null || row.getSelectedJson().length() > MAX_SELECTION_CHARS
                || !Objects.equals(row.getHotspotItemId(), source.hotspotItemId())) {
            throw new BusinessException(Code.CREATIVE_SOURCE_ADOPTION_CONFLICT);
        }
        var json = JsonPayloads.parseJson(row.getSelectedJson());
        if (json == null || !json.isObject() || !json.path("source").isObject()) {
            throw new BusinessException(Code.CREATIVE_SOURCE_ADOPTION_CONFLICT);
        }
        try {
            var selected = objectMapper.treeToValue(json.get("source"), HotspotAdoptionSelectionDTO.class);
            String adoptedAngle = json.path("finalAngle").asText("");
            if (selected == null || !Objects.equals(selected.hotspotItemId(), source.hotspotItemId())
                    || !Objects.equals(selected.channelItemId(), source.channelItemId())
                    || !Objects.equals(selected.sessionId(), row.getSessionId())
                    || !Objects.equals(selected.candidateId(), row.getCandidateId())
                    || (selected.sessionId() == null) != (selected.candidateId() == null)
                    // 直接选用灵感没有发散会话，创作角度是选填；AI 方向仍必须保留最终采用内容。
                    || selected.sessionId() != null && adoptedAngle.isBlank()) {
                throw new BusinessException(Code.CREATIVE_SOURCE_ADOPTION_CONFLICT);
            }
            return new CreativeAdoptedDirectionDTO(row.getRequestId(), selected.sessionId(), selected.candidateId(),
                    selected.angleTitle(), selected.coreViewpoint(), selected.audienceHint(), selected.approach(),
                    selected.outline(), selected.referenceLinks(), selected.riskNotes(), adoptedAngle);
        } catch (JsonProcessingException | NullPointerException exception) {
            throw new BusinessException(Code.CREATIVE_SOURCE_ADOPTION_CONFLICT);
        }
    }
}
