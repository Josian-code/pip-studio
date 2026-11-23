package com.pip.studio.module.inspiration.service.application;

import com.pip.studio.module.inspiration.model.form.InspirationImageMediaListForm;
import com.pip.studio.module.inspiration.model.form.InspirationSubscriptionListForm;
import com.pip.studio.module.inspiration.model.vo.InspirationCollectRecordItemVO;
import com.pip.studio.module.inspiration.model.vo.InspirationContentStatusVO;
import com.pip.studio.module.inspiration.model.vo.InspirationActivationProgressVO;
import com.pip.studio.module.inspiration.model.vo.InspirationFollowVO;
import com.pip.studio.module.inspiration.model.vo.InspirationImageMediaPageVO;
import com.pip.studio.module.inspiration.model.vo.InspirationMediaVO;
import com.pip.studio.module.inspiration.model.vo.InspirationSubscriptionDetailVO;
import com.pip.studio.module.inspiration.model.vo.InspirationSubscriptionPageVO;
import com.pip.studio.module.inspiration.service.content.OriginalContentFetchService;
import com.pip.studio.module.inspiration.service.content.InspirationMediaPlaybackService;
import com.pip.studio.module.external.hotspot.model.dto.MediaStreamDTO;
import com.pip.studio.module.inspiration.service.subscription.InspirationActivationPlanService;
import com.pip.studio.module.inspiration.service.subscription.InspirationFollowService;
import com.pip.studio.module.inspiration.service.hotspot.InspirationCollectRecordQueryService;
import com.pip.studio.module.inspiration.service.subscription.InspirationSubscriptionQueryService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

/** 订阅、关注和内容阅读的只读用例入口。 */
@Service
@RequiredArgsConstructor
public class SubscriptionQueryFacade {

    private final InspirationFollowService followService;
    private final InspirationActivationPlanService activationPlanService;
    private final InspirationSubscriptionQueryService subscriptionQueryService;
    private final InspirationCollectRecordQueryService collectRecordQueryService;
    private final OriginalContentFetchService originalContentFetchService;
    private final InspirationMediaPlaybackService mediaPlaybackService;

    public List<InspirationFollowVO> listFollows(
            WorkspaceRequestContext context,
            String followScene,
            String inspirationType
    ) {
        return followService.list(context, followScene, inspirationType);
    }

    public InspirationActivationProgressVO activationProgress(
            WorkspaceRequestContext context,
            String activationPlanId
    ) {
        return activationPlanService.progress(context, activationPlanId);
    }

    public InspirationSubscriptionPageVO listSubscriptions(
            WorkspaceRequestContext context,
            InspirationSubscriptionListForm form
    ) {
        var page = subscriptionQueryService.list(context, form);
        mediaPlaybackService.warmPreviewConnection(page);
        return page;
    }

    public InspirationSubscriptionPageVO listSubscriptionChannel(
            WorkspaceRequestContext context,
            InspirationSubscriptionListForm form
    ) {
        var page = subscriptionQueryService.listChannel(context, form);
        mediaPlaybackService.warmPreviewConnection(page);
        return page;
    }

    public InspirationImageMediaPageVO listImageMedia(
            WorkspaceRequestContext context,
            InspirationImageMediaListForm form
    ) {
        return subscriptionQueryService.listImageMedia(context, form);
    }

    public InspirationSubscriptionDetailVO subscriptionDetail(WorkspaceRequestContext context, Long itemId) {
        return subscriptionQueryService.detail(context, itemId);
    }

    public InspirationMediaVO mediaPlayback(WorkspaceRequestContext context, Long itemId, String mediaKey) {
        return mediaPlaybackService.playback(context, itemId, mediaKey);
    }

    /** 按短期凭证重新鉴权并打开媒体流，调用方必须关闭；不保存视频文件。 */
    public MediaStreamDTO openMediaStream(String ticket, String range, boolean head) {
        return mediaPlaybackService.open(ticket, range, head);
    }

    public InspirationContentStatusVO contentStatus(WorkspaceRequestContext context, Long itemId) {
        return originalContentFetchService.status(context, itemId);
    }

    public List<InspirationCollectRecordItemVO> listCollectRecordItems(
            WorkspaceRequestContext context,
            Long collectRecordId
    ) {
        return collectRecordQueryService.listItems(context, collectRecordId);
    }
}
