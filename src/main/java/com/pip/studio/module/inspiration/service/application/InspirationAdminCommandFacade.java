package com.pip.studio.module.inspiration.service.application;

import com.pip.studio.common.result.PageResponseVO;
import com.pip.studio.module.inspiration.model.dto.*;
import com.pip.studio.module.inspiration.model.form.admin.*;
import com.pip.studio.module.inspiration.model.vo.admin.*;
import com.pip.studio.module.inspiration.service.admin.InspirationAdminChannelManagementService;
import com.pip.studio.module.inspiration.service.admin.InspirationAdminPlatformManagementService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;

/** 灵感资讯后台主数据命令入口。 */
@Service
@RequiredArgsConstructor
public class InspirationAdminCommandFacade {

    private final InspirationAdminPlatformManagementService platformManagementService;
    private final InspirationAdminChannelManagementService channelManagementService;
    private final com.pip.studio.module.inspiration.service.admin.InspirationAdminSourceService sourceService;
    private final com.pip.studio.module.inspiration.service.ops.InspirationNewsConfigService configService;
    private final com.pip.studio.module.inspiration.service.admin.InspirationAdminSystemQueryService systemQueryService;

    private final com.pip.studio.module.inspiration.service.hotspot.HotspotIncrementalHeatRecalculationService heatService;

    public int queueHeatBackfill() {
        return heatService.queueHeatBackfill();
    }

    /** 保存当前灵感系统策略，返回已校验的完整运营视图。 */
    public InspirationAdminConfigProfileVO saveConfig(InspirationAdminConfigSaveForm form, Long operatorUserId) {
        return systemQueryService.toProfile(configService.saveCurrent(form, operatorUserId));
    }

    public InspirationAdminPlatformVO createPlatform(InspirationAdminPlatformCreateForm form, Long operatorUserId) {
        return platformManagementService.create(form, operatorUserId);
    }

    public InspirationAdminPlatformVO updatePlatform(
            InspirationAdminPlatformUpdateForm form,
            Long operatorUserId
    ) {
        return platformManagementService.update(form, operatorUserId);
    }

    public InspirationAdminChannelVO createChannel(InspirationAdminChannelCreateForm form, Long operatorUserId) {
        sourceService.prepareCreate(form);
        return channelManagementService.create(form, operatorUserId);
    }

    public InspirationAdminSourcePreviewVO previewSource(InspirationAdminChannelCreateForm form) {
        return sourceService.preview(form);
    }

    public com.pip.studio.module.inspiration.model.vo.InspirationOpmlPreviewVO previewOpml(
            org.springframework.web.multipart.MultipartFile file, Long operatorUserId) {
        return sourceService.previewOpml(file, operatorUserId);
    }

    public InspirationAdminBatchJobVO importOpml(InspirationAdminOpmlImportForm form, Long operatorUserId) {
        return sourceService.importOpml(form, operatorUserId);
    }

    public InspirationAdminChangePreviewVO previewChannelChange(InspirationAdminChannelUpdateForm form) {
        var draft = channelManagementService.sourceDraft(form, true);
        if (draft != null) sourceService.previewDraft(draft);
        return channelManagementService.preview(form);
    }

    public InspirationAdminSourcePreviewVO previewChannelDraft(InspirationAdminChannelUpdateForm form) {
        return sourceService.previewDraft(channelManagementService.sourceDraft(form, false));
    }

    public InspirationAdminChannelVO updateChannel(
            InspirationAdminChannelUpdateForm form,
            Long operatorUserId
    ) {
        return channelManagementService.update(form, operatorUserId);
    }
}
