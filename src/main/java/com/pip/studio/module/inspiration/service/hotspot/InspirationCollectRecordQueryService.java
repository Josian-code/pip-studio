package com.pip.studio.module.inspiration.service.hotspot;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.inspiration.entity.TbInspirationCollectRecord;
import com.pip.studio.module.inspiration.mapper.TbInspirationCollectRecordMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationItemObservationMapper;
import com.pip.studio.module.inspiration.model.dto.InspirationCollectRecordItemRow;
import com.pip.studio.module.inspiration.model.vo.InspirationCollectRecordItemVO;
import com.pip.studio.module.material.service.ObjectStorageService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 灵感采集记录查询服务。
 */
@Service
@RequiredArgsConstructor
public class InspirationCollectRecordQueryService {

    private final TbInspirationCollectRecordMapper collectRecordMapper;
    private final TbInspirationItemObservationMapper observationMapper;
    private final WorkspaceService workspaceService;
    private final ObjectStorageService objectStorageService;

    /**
     * 查询一次采集记录真实命中的条目。
     *
     * @param context Workspace 请求上下文
     * @param collectRecordId 采集记录 ID
     * @return 本批真实命中条目，不包含掉榜补点
     */
    public List<InspirationCollectRecordItemVO> listItems(
            WorkspaceRequestContext context,
            Long collectRecordId
    ) {
        WorkspaceRequestContext safeContext = requireContext(context);
        if (collectRecordId == null) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        TbInspirationCollectRecord record = collectRecordMapper.selectById(collectRecordId);
        if (record == null) {
            throw new BusinessException(Code.RESOURCE_NOT_FOUND);
        }
        if (record.getWorkspaceId() != null
                && !record.getWorkspaceId().equals(safeContext.getWorkspaceId())) {
            throw new BusinessException(Code.ACCESS_DENIED);
        }
        return observationMapper.listRecordItems(collectRecordId, safeContext.getWorkspaceId()).stream()
                .map(row -> toVO(safeContext, row))
                .toList();
    }

    private InspirationCollectRecordItemVO toVO(
            WorkspaceRequestContext context,
            InspirationCollectRecordItemRow row
    ) {
        return InspirationCollectRecordItemVO.builder()
                .observationId(row.getObservationId())
                .collectRecordId(row.getCollectRecordId())
                .channelItemId(row.getChannelItemId())
                .hotspotItemId(row.getHotspotItemId())
                .channelId(row.getChannelId())
                .channelKey(clean(row.getChannelKey()))
                .channelName(clean(row.getChannelName()))
                .sourceKind(clean(row.getSourceKind()))
                .hotlistEnabled(Boolean.TRUE.equals(row.getHotlistEnabled()))
                .subscriptionEnabled(Boolean.TRUE.equals(row.getSubscriptionEnabled()))
                .platformKey(clean(row.getPlatformKey()))
                .platformName(clean(row.getPlatformName()))
                .title(clean(row.getTitle()))
                .summary(clean(row.getSummary()))
                .author(clean(row.getAuthor()))
                .contentLanguage(clean(row.getContentLanguage()))
                .sourceUrl(clean(row.getSourceUrl()))
                .canonicalUrl(clean(row.getCanonicalUrl()))
                .coverUrl(coverUrl(context, row))
                .coverStorageKey(clean(row.getCoverStorageKey()))
                .publishedTime(row.getPublishedTime())
                .feedTime(row.getFeedTime())
                .capturedTime(row.getCapturedTime())
                .rankNo(row.getRankNo())
                .rawHeatText(clean(row.getRawHeatText()))
                .rawHeatValue(row.getRawHeatValue())
                .heatScore(row.getHeatScore())
                .build();
    }

    private String coverUrl(
            WorkspaceRequestContext context,
            InspirationCollectRecordItemRow row
    ) {
        String storageKey = clean(row.getCoverStorageKey());
        if (storageKey.isBlank()) {
            return clean(row.getCoverSourceUrl());
        }
        if (row.getItemWorkspaceId() != null) {
            if (!row.getItemWorkspaceId().equals(context.getWorkspaceId())) {
                throw new BusinessException(Code.ACCESS_DENIED);
            }
            return objectStorageService.previewUrl(context.getWorkspaceId(), storageKey);
        }
        return objectStorageService.resolvePublicUrl(storageKey);
    }

    private WorkspaceRequestContext requireContext(WorkspaceRequestContext context) {
        if (context == null
                || context.getWorkspaceId() == null
                || context.getOperatorUserId() == null
                || !workspaceService.isActiveMember(context.getWorkspaceId(), context.getOperatorUserId())) {
            throw new BusinessException(Code.ACCESS_DENIED);
        }
        return context;
    }

    private String clean(String value) {
        return value == null ? "" : value.trim();
    }
}
