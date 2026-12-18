package com.pip.studio.module.inspiration.service;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.config.redis.RedisConstant;
import com.pip.studio.module.inspiration.entity.TbHotspotItem;
import com.pip.studio.module.inspiration.model.form.HotspotDetailForm;
import com.pip.studio.module.inspiration.model.form.HotspotListForm;
import com.pip.studio.module.inspiration.model.vo.HotspotDetailVO;
import com.pip.studio.module.inspiration.model.vo.HotspotItemVO;
import com.pip.studio.module.inspiration.model.vo.HotspotListVO;
import com.pip.studio.module.inspiration.service.ops.HotspotCacheService;
import com.pip.studio.module.inspiration.service.ops.HotspotCacheTtlPolicy;
import com.pip.studio.module.inspiration.service.hotspot.HotspotItemIdentityService;
import com.pip.studio.module.inspiration.service.hotspot.HotspotLightIndexQueryService;
import com.pip.studio.module.inspiration.service.hotspot.HotspotLiveQueryService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.Test;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.Mock;

import java.time.Duration;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class HotspotLiveQueryServiceTest {

    private final HotspotCacheService cacheService = org.mockito.Mockito.mock(HotspotCacheService.class,
            org.mockito.Mockito.withSettings().useConstructor(null, null, null));

    @Mock
    private HotspotLightIndexQueryService lightIndexQueryService;

    @Mock
    private HotspotItemIdentityService itemIdentityService;

    @org.junit.jupiter.api.BeforeEach
    void useRealReadThroughCache() {
        org.mockito.Mockito.lenient().doCallRealMethod().when(cacheService).getOrBuild(
                org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any());
    }

    @Test
    void listHotspotsReturnsSharedCacheWithoutTouchingPostgres() {
        HotspotListForm form = new HotspotListForm();
        form.setPlatformKey("hacker-news");
        HotspotListVO page = list("fresh");
        when(cacheService.listQueryHash(form)).thenReturn("query-hash");
        when(cacheService.getJson(
                RedisConstant.HOTSPOT_LIST_CACHE + "query-hash",
                HotspotListVO.class
        )).thenReturn(Optional.of(page));

        HotspotListVO result = service().listHotspots(form);

        assertThat(result).isSameAs(page);
        verify(lightIndexQueryService, never()).listHotspotsFromPostgres(any());
    }

    @Test
    void listHotspotsCachesPostgresFactPageOnMiss() {
        HotspotListForm form = new HotspotListForm();
        HotspotListVO page = list("fallback");
        when(cacheService.listQueryHash(form)).thenReturn("query-hash");
        when(cacheService.getJson(
                RedisConstant.HOTSPOT_LIST_CACHE + "query-hash",
                HotspotListVO.class
        )).thenReturn(Optional.empty());
        when(lightIndexQueryService.listHotspotsFromPostgres(form)).thenReturn(page);

        HotspotListVO result = service().listHotspots(form);

        assertThat(result.getCacheStatus()).isEqualTo("fresh");
        verify(cacheService).setJson(
                RedisConstant.HOTSPOT_LIST_CACHE + "query-hash",
                result,
                Duration.ofMinutes(5)
        );
    }

    @Test
    void followedHotspotsBypassSharedCacheAndUseWorkspaceContext() {
        HotspotListForm form = new HotspotListForm();
        form.setFollowScope("followed");
        WorkspaceRequestContext context = WorkspaceRequestContext.builder()
                .workspaceId(100L)
                .operatorUserId(200L)
                .build();
        HotspotListVO fallback = list("fallback");
        when(lightIndexQueryService.listHotspotsFromPostgres(form, context)).thenReturn(fallback);

        HotspotListVO result = service().listHotspots(form, context);

        assertThat(result).isSameAs(fallback);
        verify(lightIndexQueryService).listHotspotsFromPostgres(form, context);
        verifyNoInteractions(cacheService);
    }

    @Test
    void detailReturnsFreshCacheWithoutTouchingPostgres() {
        HotspotDetailVO cached = detail(101L, "cached title");
        when(itemIdentityService.resolveRequired(101L, "", "", "")).thenReturn(item(101L, "hotspot:key"));
        when(cacheService.getJson(RedisConstant.HOTSPOT_ITEM_CACHE + "id:101", HotspotDetailVO.class))
                .thenReturn(Optional.of(cached));

        HotspotDetailVO result = service().detail(101L);

        assertThat(result.getItem().getId()).isEqualTo(101L);
        assertThat(result.getItem().getTitle()).isEqualTo("cached title");
        verify(lightIndexQueryService, never()).detailFromPostgres(any());
        verify(cacheService, never()).setJson(any(), any(), any());
    }

    @Test
    void detailRebuildsShortCacheFromLightIndexWhenCacheMiss() {
        HotspotDetailVO fallback = detail(101L, "fallback title");
        when(itemIdentityService.resolveRequired(101L, "", "", "")).thenReturn(item(101L, "hotspot:key"));
        when(cacheService.getJson(RedisConstant.HOTSPOT_ITEM_CACHE + "id:101", HotspotDetailVO.class))
                .thenReturn(Optional.empty());
        when(lightIndexQueryService.detailFromPostgres(101L)).thenReturn(fallback);

        HotspotDetailVO result = service().detail(101L);

        assertThat(result.getItem().getId()).isEqualTo(101L);
        assertThat(result.getItem().getTitle()).isEqualTo("fallback title");
        verify(cacheService).setJson(RedisConstant.HOTSPOT_ITEM_CACHE + "id:101", fallback, Duration.ofMinutes(10));
    }

    @Test
    void detailResolvesHotspotKeyAndReusesItemCache() {
        HotspotDetailVO fallback = detail(101L, "fallback title");
        HotspotDetailForm form = new HotspotDetailForm();
        form.setHotspotKey("hotspot:key");
        when(itemIdentityService.resolveRequired(null, "hotspot:key", "", "")).thenReturn(item(101L, "hotspot:key"));
        when(cacheService.getJson(RedisConstant.HOTSPOT_ITEM_CACHE + "id:101", HotspotDetailVO.class))
                .thenReturn(Optional.empty());
        when(lightIndexQueryService.detailFromPostgres(101L)).thenReturn(fallback);

        HotspotDetailVO result = service().detail(form);

        assertThat(result.getItem().getId()).isEqualTo(101L);
        verify(cacheService).setJson(RedisConstant.HOTSPOT_ITEM_CACHE + "id:101", fallback, Duration.ofMinutes(10));
    }

    @Test
    void detailSkipsCacheWhenIdentityCannotResolve() {
        when(itemIdentityService.resolveRequired(null, "", "", ""))
                .thenThrow(new BusinessException(Code.HOTSPOT_NOT_FOUND));

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> service().detail((Long) null))
                .isInstanceOf(BusinessException.class)
                .extracting("codeInt")
                .isEqualTo(Code.HOTSPOT_NOT_FOUND.getCode());

        verify(lightIndexQueryService, never()).detailFromPostgres(any());
        verify(cacheService, never()).getJson(any(), any());
    }

    private HotspotLiveQueryService service() {
        return new HotspotLiveQueryService(cacheService, lightIndexQueryService, itemIdentityService, new HotspotCacheTtlPolicy());
    }

    private TbHotspotItem item(Long itemId, String hotspotKey) {
        TbHotspotItem item = new TbHotspotItem();
        item.setId(itemId);
        item.setItemFingerprint(hotspotKey);
        return item;
    }

    private HotspotListVO list(String cacheStatus) {
        return HotspotListVO.builder()
                .ok(true)
                .items(List.of(HotspotItemVO.builder()
                        .id(1L)
                        .title("热点")
                        .hotspotKey("hotspot:key")
                        .url("https://example.com/hot")
                        .clickUrl("https://example.com/hot")
                        .build()))
                .cacheStatus(cacheStatus)
                .partial(false)
                .refreshRecommended(false)
                .build();
    }

    private HotspotDetailVO detail(Long itemId, String title) {
        return HotspotDetailVO.of(
                HotspotItemVO.builder()
                        .id(itemId)
                        .title(title)
                        .channelKey("hacker-news")
                        .hotspotKey("hotspot:key")
                        .build(),
                List.of(),
                List.of()
        );
    }
}
