package com.pip.studio.module.inspiration.service.application;

import com.pip.studio.module.inspiration.model.form.HotspotExpansionGenerateForm;
import com.pip.studio.module.inspiration.model.form.HotspotExpansionListForm;
import com.pip.studio.module.inspiration.model.form.HotspotExpansionSelectForm;
import com.pip.studio.module.inspiration.model.vo.HotspotExpansionCreatePayloadVO;
import com.pip.studio.module.inspiration.model.vo.HotspotExpansionVO;
import com.pip.studio.module.inspiration.model.dto.HotspotAdoptionSelectionDTO;
import com.pip.studio.module.inspiration.service.hotspot.HotspotExpansionService;
import com.pip.studio.module.inspiration.service.content.OriginalContentFetchService;
import com.pip.studio.module.inspiration.service.subscription.SubscriptionExpansionService;
import com.pip.studio.module.execution.service.CommandService;
import com.pip.studio.module.user.model.dto.UserRefDTO;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

/** 热点拓展用例入口。 */
@Service
@RequiredArgsConstructor
public class HotspotExpansionFacade {

    private final HotspotExpansionService expansionService;
    private final OriginalContentFetchService originalContent;
    private final SubscriptionExpansionService managedExpansions;
    private final CommandService commands;

    /** 供 content 采用服务读取本人短期候选，不把 Redis 对象或 Mapper 暴露到模块外。 */
    public HotspotAdoptionSelectionDTO adoptionCandidate(WorkspaceRequestContext context,
            String sessionId, Long candidateId) {
        if (commands.findCreationRequest(context, sessionId) != null) {
            return managedExpansions.adoptionHotspotCandidate(context, sessionId, candidateId);
        }
        return expansionService.adoptionCandidate(context, sessionId, candidateId);
    }

    /** 供 content 直采已存在热点来源，不生成空发散任务。 */
    public HotspotAdoptionSelectionDTO adoptionSource(WorkspaceRequestContext context, Long hotspotItemId) {
        return expansionService.adoptionSource(context, hotspotItemId);
    }

    /** 直采当前成员可读的订阅条目，不发散、不抓取原文或读取其他人的订阅。 */
    public HotspotAdoptionSelectionDTO adoptionSubscribedSource(WorkspaceRequestContext context, Long channelItemId) {
        var source = originalContent.creationReference(context, null, channelItemId);
        return new HotspotAdoptionSelectionDTO(null, source.channelItemId(), source.title(),
                null, null, source.title(), source.title(), List.of(), List.of(), List.of(), null, null);
    }

    public List<HotspotExpansionVO> list(
            WorkspaceRequestContext context,
            UserRefDTO user,
            HotspotExpansionListForm form
    ) {
        return expansionService.listExpansions(context, user, form);
    }

    public HotspotExpansionVO session(
            WorkspaceRequestContext context,
            UserRefDTO user,
            String sessionId
    ) {
        return expansionService.sessionExpansion(context, user, sessionId);
    }

    public HotspotExpansionVO generate(
            WorkspaceRequestContext context,
            UserRefDTO user,
            HotspotExpansionGenerateForm form
    ) {
        return expansionService.submitGeneration(context, user, form);
    }

    public HotspotExpansionCreatePayloadVO select(
            WorkspaceRequestContext context,
            UserRefDTO user,
            HotspotExpansionSelectForm form
    ) {
        return expansionService.selectExpansionItem(context, user, form);
    }
}
