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

    public InspirationAdminPlatformVO createPlatform(InspirationAdminPlatformCreateForm form, Long operatorUserId) {
        return platformManagementService.create(form, operatorUserId);
    }

    public InspirationAdminChangePreviewVO previewPlatformChange(InspirationAdminPlatformUpdateForm form) {
        return platformManagementService.preview(form);
    }

    public InspirationAdminPlatformVO updatePlatform(
            InspirationAdminPlatformUpdateForm form,
            Long operatorUserId
    ) {
        return platformManagementService.update(form, operatorUserId);
    }

    public InspirationAdminChannelVO createChannel(InspirationAdminChannelCreateForm form, Long operatorUserId) {
        return channelManagementService.create(form, operatorUserId);
    }

    public InspirationAdminChangePreviewVO previewChannelChange(InspirationAdminChannelUpdateForm form) {
        return channelManagementService.preview(form);
    }

    public InspirationAdminChannelVO updateChannel(
            InspirationAdminChannelUpdateForm form,
            Long operatorUserId
    ) {
        return channelManagementService.update(form, operatorUserId);
    }
}
