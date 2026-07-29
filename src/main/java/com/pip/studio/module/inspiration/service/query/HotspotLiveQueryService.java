package com.pip.studio.module.inspiration.service.query;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.HotspotCacheStatusEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.inspiration.entity.TbHotspotItem;
import com.pip.studio.module.inspiration.model.form.HotspotDetailForm;
import com.pip.studio.module.inspiration.model.form.HotspotListForm;
import com.pip.studio.module.inspiration.model.vo.HotspotDetailVO;
import com.pip.studio.module.inspiration.model.vo.HotspotListVO;
import com.pip.studio.module.inspiration.service.cache.HotspotCacheService;
import com.pip.studio.module.inspiration.service.cache.HotspotCacheTtlPolicy;
import com.pip.studio.module.inspiration.service.cache.HotspotRedisKeyPolicy;
import com.pip.studio.module.inspiration.service.identity.HotspotItemIdentityService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * 热点用户侧实时查询服务。公共列表和详情使用 Redis 短缓存，PostgreSQL 事实始终作为权威来源。
 */
@Service
@RequiredArgsConstructor
public class HotspotLiveQueryService {

    private final HotspotCacheService cacheService;
    private final HotspotLightIndexQueryService lightIndexQueryService;
    private final HotspotItemIdentityService itemIdentityService;
    private final HotspotCacheTtlPolicy ttlPolicy;

    /**
     * 查询热点列表。公共查询优先读取 Redis 短缓存，未命中时回源 PostgreSQL。
     *
     * @param form 查询参数
     * @return 热点列表响应
     */
    public HotspotListVO listHotspots(HotspotListForm form) {
        return listHotspots(form, null);
    }

    /**
     * 查询热点列表；用户关注视图按 Workspace 关系查询。
     *
     * @param form    查询参数
     * @param context Workspace 请求上下文
     * @return 热点列表响应
     */
    public HotspotListVO listHotspots(HotspotListForm form, WorkspaceRequestContext context) {
        HotspotListForm safeForm = form == null ? new HotspotListForm() : form;
        if (isFollowedScope(safeForm)) {
            if (context == null
                    || context.getWorkspaceId() == null
                    || context.getOperatorUserId() == null) {
                throw new BusinessException(Code.ACCESS_DENIED);
            }
            return lightIndexQueryService.listHotspotsFromPostgres(safeForm, context);
        }
        String queryHash = cacheService.listQueryHash(safeForm);
        String cacheKey = HotspotRedisKeyPolicy.listCacheKey(queryHash);
        return cacheService.getJson(cacheKey, HotspotListVO.class)
                .orElseGet(() -> rebuildList(safeForm, cacheKey));
    }

    private HotspotListVO rebuildList(HotspotListForm form, String cacheKey) {
        HotspotListVO page = lightIndexQueryService.listHotspotsFromPostgres(form);
        boolean empty = page.getItems() == null || page.getItems().isEmpty();
        HotspotListVO freshPage = page.toBuilder()
                .cacheStatus(empty
                        ? HotspotCacheStatusEnum.EMPTY.getValue()
                        : HotspotCacheStatusEnum.FRESH.getValue())
                .build();
        cacheService.setJson(cacheKey, freshPage, ttlPolicy.listCacheTtl());
        return freshPage;
    }

    private boolean isFollowedScope(HotspotListForm form) {
        return form != null && "followed".equalsIgnoreCase(String.valueOf(form.getFollowScope()).trim());
    }

    /**
     * 查询热点详情。GET 查询只读 Redis 或 PostgreSQL 轻量兜底，不触发外部采集、写库事实或任务创建。
     *
     * @param itemId 热点条目 ID
     * @return 热点详情
     */
    public HotspotDetailVO detail(Long itemId) {
        HotspotDetailForm form = new HotspotDetailForm();
        form.setItemId(itemId);
        return detail(form);
    }

    /**
     * 查询热点详情。GET 查询只读 Redis 或 PostgreSQL 轻量兜底，不触发外部采集、写库事实或任务创建。
     *
     * @param form 热点详情查询参数
     * @return 热点详情
     */
    public HotspotDetailVO detail(HotspotDetailForm form) {
        HotspotDetailForm safeForm = form == null ? new HotspotDetailForm() : form;
        TbHotspotItem item = itemIdentityService.resolveRequired(
                safeForm.getItemId(),
                safeForm.getHotspotKey(),
                safeForm.getChannelKey(),
                safeForm.getUrl()
        );
        Long itemId = item.getId();
        if (itemId == null || itemId <= 0) {
            return lightIndexQueryService.detailFromPostgres(itemId);
        }
        String cacheKey = HotspotRedisKeyPolicy.itemDetailKey(itemId);
        return cacheService.getJson(cacheKey, HotspotDetailVO.class)
                .orElseGet(() -> rebuildDetail(itemId, cacheKey));
    }

    private HotspotDetailVO rebuildDetail(Long itemId, String cacheKey) {
        HotspotDetailVO detail = lightIndexQueryService.detailFromPostgres(itemId);
        cacheService.setJson(cacheKey, detail, ttlPolicy.itemDetailCacheTtl());
        return detail;
    }
}
