package com.pip.studio.module.inspiration.service.content;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.config.redis.MediaPlaybackTicketCache;
import com.pip.studio.module.external.hotspot.MediaStreamClient;
import com.pip.studio.module.inspiration.model.vo.InspirationMediaVO;
import com.pip.studio.module.inspiration.model.vo.InspirationSubscriptionItemVO;
import com.pip.studio.module.inspiration.model.vo.InspirationSubscriptionPageVO;
import com.pip.studio.module.inspiration.service.subscription.InspirationSubscriptionQueryService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import com.pip.studio.module.user.service.UserReferenceService;
import com.pip.studio.module.user.model.dto.UserRefDTO;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class InspirationMediaPlaybackServiceTest {
    private final InspirationSubscriptionQueryService query = mock(InspirationSubscriptionQueryService.class);
    private final MediaPlaybackTicketCache tickets = mock(MediaPlaybackTicketCache.class);
    private final MediaStreamClient client = mock(MediaStreamClient.class);
    private final WorkspaceService workspaces = mock(WorkspaceService.class);
    private final UserReferenceService users = mock(UserReferenceService.class);
    private final InspirationMediaPlaybackService service = new InspirationMediaPlaybackService(query, tickets, client, workspaces, users);
    private final WorkspaceRequestContext context = WorkspaceRequestContext.builder()
            .workspaceId(10L).operatorUserId(20L).build();
    private final MediaPlaybackTicketCache.Grant grant = new MediaPlaybackTicketCache.Grant(10L, 20L, 30L, "video");
    private final InspirationMediaVO video = InspirationMediaVO.builder().mediaKey("video").type("video")
            .playbackMode("direct").playbackAvailable(true).sourceUrl("https://video.twimg.com/demo.mp4").build();

    @Test
    void warmsOnlyDisplayedXVideoWithoutIssuingTickets() {
        var embed = video.toBuilder().playbackMode("embed").build();
        var item = InspirationSubscriptionItemVO.builder().mediaPreview(java.util.List.of(embed)).build();
        service.warmPreviewConnection(InspirationSubscriptionPageVO.builder().items(java.util.List.of(item)).build());
        verifyNoInteractions(client);
        var mixed = InspirationSubscriptionItemVO.builder().mediaPreview(java.util.List.of(embed, video, video)).build();
        service.warmPreviewConnection(InspirationSubscriptionPageVO.builder().items(java.util.List.of(mixed)).build());
        verify(client).warmConnection();
        verifyNoInteractions(tickets, query);
    }

    @Test
    void issuesScopedAddressOnlyAfterReadableItemCheck() {
        when(query.playback(context, 30L, "video")).thenReturn(video);
        when(tickets.issue(grant)).thenReturn("temporary-ticket");
        var result = service.playback(context, 30L, "video");
        assertThat(result.getPlaybackUrl()).isEqualTo("/inspiration/subscription/item/media/stream?ticket=temporary-ticket");
        assertThat(result.getPlaybackExpiresAt()).isNotNull();
        verifyNoInteractions(client);
    }

    @Test
    void keepsBilibiliOfficialPlayerUnchanged() {
        var embed = video.toBuilder().playbackMode("embed").sourceUrl("https://www.bilibili.com/video/BV123")
                .playbackUrl("https://player.bilibili.com/player.html?bvid=BV123").build();
        when(query.playback(context, 30L, "video")).thenReturn(embed);
        assertThat(service.playback(context, 30L, "video")).isSameAs(embed);
        verifyNoInteractions(tickets, client);
    }

    @Test
    void rechecksTicketWorkspaceAndItemBeforeEveryRange() {
        when(tickets.require("ticket")).thenReturn(grant);
        when(users.activeAccessIdentity(20L, false)).thenReturn(new UserRefDTO(20L, "viewer", "user"));
        when(query.playback(argThat(c -> c.getWorkspaceId().equals(10L) && c.getOperatorUserId().equals(20L)),
                eq(30L), eq("video"))).thenReturn(video);
        service.open("ticket", "bytes=50-", false);
        verify(workspaces).requireWorkspaceMember(10L, 20L);
        verify(client).open(video.getSourceUrl(), "bytes=50-", false);
    }

    @Test
    void revokedAccessOrExpiredTicketNeverOpensUpstream() {
        when(tickets.require("expired")).thenThrow(new BusinessException(Code.ACCESS_DENIED));
        assertThatThrownBy(() -> service.open("expired", null, false)).isInstanceOf(BusinessException.class);
        verifyNoInteractions(query, client);
        when(tickets.require("valid")).thenReturn(grant);
        when(users.activeAccessIdentity(20L, false)).thenReturn(new UserRefDTO(20L, "viewer", "user"));
        when(query.playback(any(), eq(30L), eq("video"))).thenThrow(new BusinessException(Code.ACCESS_DENIED));
        assertThatThrownBy(() -> service.open("valid", null, false)).isInstanceOf(BusinessException.class);
        verifyNoInteractions(client);
    }

    @Test
    void deactivatedUserOrWorkspaceCannotReuseTicket() {
        when(tickets.require("ticket")).thenReturn(grant);
        assertThatThrownBy(() -> service.open("ticket", null, false)).isInstanceOf(BusinessException.class);
        verifyNoInteractions(query, client);
        when(users.activeAccessIdentity(20L, false)).thenReturn(new UserRefDTO(20L, "viewer", "user"));
        when(workspaces.requireWorkspaceMember(10L, 20L)).thenThrow(new BusinessException(Code.WORKSPACE_FORBIDDEN));
        assertThatThrownBy(() -> service.open("ticket", null, false)).isInstanceOf(BusinessException.class);
        verifyNoInteractions(query, client);
    }
}
