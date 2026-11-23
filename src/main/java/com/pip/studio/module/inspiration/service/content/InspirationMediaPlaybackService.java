package com.pip.studio.module.inspiration.service.content;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.config.redis.MediaPlaybackTicketCache;
import com.pip.studio.config.redis.MediaPlaybackTicketCache.Grant;
import com.pip.studio.module.external.hotspot.MediaStreamClient;
import com.pip.studio.module.external.hotspot.model.dto.MediaStreamDTO;
import com.pip.studio.module.inspiration.model.vo.InspirationMediaVO;
import com.pip.studio.module.inspiration.model.vo.InspirationSubscriptionPageVO;
import com.pip.studio.module.inspiration.service.subscription.InspirationSubscriptionQueryService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import com.pip.studio.module.user.service.UserReferenceService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.web.util.UriComponentsBuilder;

import java.time.LocalDateTime;
import java.time.ZoneOffset;

/** 订阅媒体播放授权与按需中转，不下载视频、不写对象存储。 */
@Service
@RequiredArgsConstructor
public class InspirationMediaPlaybackService {
    private final InspirationSubscriptionQueryService queryService;
    private final MediaPlaybackTicketCache tickets;
    private final MediaStreamClient streamClient;
    private final WorkspaceService workspaceService;
    private final UserReferenceService userReferenceService;

    /** 只为用户当前可读列表中实际展示的 X 视频预热共享连接。 */
    public void warmPreviewConnection(InspirationSubscriptionPageVO page) {
        if (page.getItems().stream().flatMap(item -> item.getMediaPreview().stream()).anyMatch(this::streamable)) {
            streamClient.warmConnection();
        }
    }

    /**
     * 校验条目读取权限后，给 X 视频签发仅限该媒体的短期地址，其余媒体保持原播放能力。
     * @param context 当前工作空间和用户
     * @param itemId 条目 ID
     * @param mediaKey 稳定媒体标识
     * @return 运行时播放能力；只在 Redis 写入临时授权定位信息
     */
    public InspirationMediaVO playback(WorkspaceRequestContext context, Long itemId, String mediaKey) {
        InspirationMediaVO media = queryService.playback(context, itemId, mediaKey);
        if (!streamable(media)) return media;
        String ticket = tickets.issue(new Grant(context.getWorkspaceId(), context.getOperatorUserId(), itemId, mediaKey));
        return media.toBuilder()
                .playbackUrl(UriComponentsBuilder.fromPath("/inspiration/subscription/item/media/stream")
                        .queryParam("ticket", ticket).build().toUriString())
                .playbackExpiresAt(LocalDateTime.now(ZoneOffset.UTC).plus(MediaPlaybackTicketCache.TTL))
                .build();
    }

    /**
     * 从凭证恢复定位，重新检查当前成员及条目可读权限，再打开媒体流；不接受任意 URL。
     * @param ticket 单媒体短期凭证
     * @param range 浏览器字节范围
     * @param head 是否仅取响应头
     * @return 需由调用方关闭的媒体流
     */
    public MediaStreamDTO open(String ticket, String range, boolean head) {
        Grant grant = tickets.require(ticket);
        if (userReferenceService.activeAccessIdentity(grant.operatorUserId(), false) == null) {
            throw new BusinessException(Code.ACCESS_DENIED);
        }
        workspaceService.requireWorkspaceMember(grant.workspaceId(), grant.operatorUserId());
        WorkspaceRequestContext context = WorkspaceRequestContext.builder()
                .workspaceId(grant.workspaceId()).operatorUserId(grant.operatorUserId()).build();
        InspirationMediaVO media = queryService.playback(context, grant.itemId(), grant.mediaKey());
        if (!streamable(media)) throw new BusinessException(Code.ACCESS_DENIED);
        return streamClient.open(media.getSourceUrl(), range, head);
    }

    private boolean streamable(InspirationMediaVO media) {
        return "video".equals(media.getType()) && "direct".equals(media.getPlaybackMode())
                && Boolean.TRUE.equals(media.getPlaybackAvailable()) && MediaStreamClient.supports(media.getSourceUrl());
    }
}
