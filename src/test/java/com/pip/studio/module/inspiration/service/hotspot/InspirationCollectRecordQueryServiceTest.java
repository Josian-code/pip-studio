package com.pip.studio.module.inspiration.service.hotspot;

import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.inspiration.entity.TbInspirationCollectRecord;
import com.pip.studio.module.inspiration.mapper.TbInspirationCollectRecordMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationItemObservationMapper;
import com.pip.studio.module.inspiration.model.dto.InspirationCollectRecordItemRow;
import com.pip.studio.module.inspiration.model.vo.InspirationCollectRecordItemVO;
import com.pip.studio.module.material.service.ObjectStorageService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class InspirationCollectRecordQueryServiceTest {

    @Mock
    private TbInspirationCollectRecordMapper collectRecordMapper;

    @Mock
    private TbInspirationItemObservationMapper observationMapper;

    @Mock
    private WorkspaceService workspaceService;

    @Mock
    private ObjectStorageService objectStorageService;

    @Test
    void listItemsReturnsOnlyMapperProvidedBatchHitsAndResolvesWorkspaceCover() {
        WorkspaceRequestContext context = context();
        TbInspirationCollectRecord record = new TbInspirationCollectRecord();
        record.setId(501L);
        record.setWorkspaceId(10L);
        InspirationCollectRecordItemRow row = row();
        when(workspaceService.isActiveMember(10L, 20L)).thenReturn(true);
        when(collectRecordMapper.selectById(501L)).thenReturn(record);
        when(observationMapper.listRecordItems(501L, 10L)).thenReturn(List.of(row));
        when(objectStorageService.previewUrl(10L, "pipfile/10/inspiration/2026-07-12/cover.png"))
                .thenReturn("https://files.example/preview");

        List<InspirationCollectRecordItemVO> result = service().listItems(context, 501L);

        assertThat(result).singleElement()
                .extracting(
                        "observationId",
                        "collectRecordId",
                        "channelItemId",
                        "channelId",
                        "sourceKind",
                        "hotlistEnabled",
                        "subscriptionEnabled",
                        "title",
                        "rankNo",
                        "coverUrl"
                )
                .containsExactly(
                        701L,
                        501L,
                        601L,
                        301L,
                        "rss",
                        true,
                        true,
                        "测试热点",
                        2,
                        "https://files.example/preview"
                );
        verify(observationMapper).listRecordItems(501L, 10L);
    }

    @Test
    void listItemsRejectsAnotherWorkspaceRecord() {
        WorkspaceRequestContext context = context();
        TbInspirationCollectRecord record = new TbInspirationCollectRecord();
        record.setId(501L);
        record.setWorkspaceId(99L);
        when(workspaceService.isActiveMember(10L, 20L)).thenReturn(true);
        when(collectRecordMapper.selectById(501L)).thenReturn(record);

        assertThatThrownBy(() -> service().listItems(context, 501L))
                .isInstanceOf(BusinessException.class);
    }

    private InspirationCollectRecordQueryService service() {
        return new InspirationCollectRecordQueryService(
                collectRecordMapper,
                observationMapper,
                workspaceService,
                objectStorageService
        );
    }

    private WorkspaceRequestContext context() {
        return WorkspaceRequestContext.builder()
                .workspaceId(10L)
                .operatorUserId(20L)
                .build();
    }

    private InspirationCollectRecordItemRow row() {
        InspirationCollectRecordItemRow row = new InspirationCollectRecordItemRow();
        row.setObservationId(701L);
        row.setCollectRecordId(501L);
        row.setChannelItemId(601L);
        row.setItemWorkspaceId(10L);
        row.setHotspotItemId(801L);
        row.setChannelId(301L);
        row.setChannelKey("test-hotlist");
        row.setChannelName("测试热榜");
        row.setSourceKind("rss");
        row.setHotlistEnabled(true);
        row.setSubscriptionEnabled(true);
        row.setTitle("测试热点");
        row.setSummary("");
        row.setAuthor("");
        row.setContentLanguage("zh-CN");
        row.setCoverStorageKey("pipfile/10/inspiration/2026-07-12/cover.png");
        row.setCapturedTime(LocalDateTime.of(2026, 7, 12, 12, 0));
        row.setRankNo(2);
        return row;
    }
}
