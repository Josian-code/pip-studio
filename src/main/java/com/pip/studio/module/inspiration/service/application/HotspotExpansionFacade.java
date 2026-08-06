package com.pip.studio.module.inspiration.service.application;

import com.pip.studio.module.inspiration.model.form.HotspotExpansionGenerateForm;
import com.pip.studio.module.inspiration.model.form.HotspotExpansionListForm;
import com.pip.studio.module.inspiration.model.form.HotspotExpansionSelectForm;
import com.pip.studio.module.inspiration.model.vo.HotspotExpansionCreatePayloadVO;
import com.pip.studio.module.inspiration.model.vo.HotspotExpansionVO;
import com.pip.studio.module.inspiration.service.hotspot.HotspotExpansionService;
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
