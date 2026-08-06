package com.pip.studio.module.inspiration.service.application;

import com.pip.studio.common.result.PageResponseVO;
import com.pip.studio.module.inspiration.model.dto.*;
import com.pip.studio.module.inspiration.model.form.admin.*;
import com.pip.studio.module.inspiration.model.vo.admin.*;
import com.pip.studio.module.inspiration.service.admin.InspirationAdminBatchGovernanceService;
import com.pip.studio.module.inspiration.service.admin.InspirationAdminChannelTaskService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;

/** 灵感资讯后台异步任务入口。 */
@Service
@RequiredArgsConstructor
public class InspirationAdminJobFacade {

    private final InspirationAdminChannelTaskService channelTaskService;
    private final InspirationAdminBatchGovernanceService batchGovernanceService;

    public InspirationAdminChannelCollectJobVO submitChannelTask(
            InspirationAdminChannelCollectJobForm form,
            Long operatorUserId
    ) {
        return channelTaskService.submit(form, operatorUserId);
    }

    public InspirationAdminBatchPreviewVO previewBatch(
            InspirationAdminBatchPreviewForm form,
            Long operatorUserId
    ) {
        return batchGovernanceService.preview(form, operatorUserId);
    }

    public InspirationAdminBatchJobVO submitBatch(
            InspirationAdminBatchJobForm form,
            Long operatorUserId
    ) {
        return batchGovernanceService.submit(form, operatorUserId);
    }
}
