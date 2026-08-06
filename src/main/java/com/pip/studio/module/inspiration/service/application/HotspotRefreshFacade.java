package com.pip.studio.module.inspiration.service.application;

import com.pip.studio.module.inspiration.model.vo.HotspotRefreshVO;
import com.pip.studio.module.inspiration.service.hotspot.HotspotRefreshOrchestrationService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** 热榜刷新任务用例入口。 */
@Service
@RequiredArgsConstructor
public class HotspotRefreshFacade {

    private final HotspotRefreshOrchestrationService refreshOrchestrationService;

    public HotspotRefreshVO refresh(WorkspaceRequestContext context) {
        return refreshOrchestrationService.submitRefreshJob(context);
    }

    public HotspotRefreshVO refreshChannel(WorkspaceRequestContext context, String channelKey) {
        return refreshOrchestrationService.submitHotlistSourceRefreshJob(context, channelKey);
    }
}
