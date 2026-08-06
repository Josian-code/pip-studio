package com.pip.studio.module.operation.service;

import com.pip.studio.module.operation.model.vo.DashboardIdeasPageVO;
import com.pip.studio.module.inspiration.model.form.HotspotListForm;
import com.pip.studio.module.inspiration.model.vo.HotspotChannelVO;
import com.pip.studio.module.inspiration.model.vo.HotspotInventoryVO;
import com.pip.studio.module.inspiration.model.vo.HotspotItemVO;
import com.pip.studio.module.inspiration.model.vo.HotspotListVO;
import com.pip.studio.module.inspiration.model.vo.HotspotPaginationVO;
import com.pip.studio.module.inspiration.service.hotspot.HotspotLiveQueryService;
import com.pip.studio.module.user.model.dto.UserRefDTO;
import com.pip.studio.module.user.service.UserService;
import com.pip.studio.module.workspace.service.WorkspaceService;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class DashboardServicePayloadTest {

    @Test
    void ideasMapsTypedHotspotListToDashboardVo() {
        HotspotLiveQueryService hotspotLiveQueryService = mock(HotspotLiveQueryService.class);
        UserService userService = mock(UserService.class);
        WorkspaceService workspaceService = mock(WorkspaceService.class);
        UserRefDTO user = new UserRefDTO(9L, "tester", "user", true);
        HotspotItemVO item = HotspotItemVO.builder()
                .id(7L)
                .title("热点")
                .translatedTitle("Hotspot")
                .displayTitle("Hotspot")
                .source("TechCrunch")
                .tags(List.of("AI"))
                .build();
        HotspotListVO payload = HotspotListVO.builder()
                .ok(true)
                .items(List.of(item))
                .channels(List.of(HotspotChannelVO.builder()
                        .key("all")
                        .label("全部渠道")
                        .count(1L)
                        .enabled(true)
                        .build()))
                .hotspotInventory(HotspotInventoryVO.builder()
                        .currentCount(1L)
                        .filling(false)
                        .source("all")
                        .targetCount(10)
                        .build())
                .pagination(HotspotPaginationVO.builder()
                        .limit(10)
                        .offset(0)
                        .total(1)
                        .nextOffset(1)
                        .hasMore(false)
                        .build())
                .build();
        when(userService.requireUserRef(9L)).thenReturn(user);
        when(workspaceService.ensureDefaultWorkspaceId(9L, "tester")).thenReturn(19L);
        when(hotspotLiveQueryService.listHotspots(any(HotspotListForm.class))).thenReturn(payload);

        DashboardIdeasPageVO result = service(userService, hotspotLiveQueryService, workspaceService).ideas(9L, 10, 0, "all");

        assertThat(result.getOk()).isTrue();
        assertThat(result.getItems()).hasSize(1);
        assertThat(result.getHotspots()).hasSize(1);
        assertThat(result.getIdeas()).hasSize(1);
        assertThat(result.getItems().get(0).get("displayTitle").asText()).isEqualTo("Hotspot");
        assertThat(result.getChannels().get(0).get("key").asText()).isEqualTo("all");
        assertThat(result.getHotspotInventory().get("targetCount").asInt()).isEqualTo(10);
        assertThat(result.getPagination().get("nextOffset").asInt()).isEqualTo(1);
    }

    @Test
    void parsesOperationTextArrayWithJacksonBoundary() {
        assertThat(OperationPayloads.parseTextArray("[\"AI\", \"运营\", \"\", 5]"))
                .containsExactly("AI", "运营", "5");
        assertThat(OperationPayloads.parseTextArray("{\"unexpected\":true}")).isEmpty();
        assertThat(OperationPayloads.parseTextArray("not-json")).isEmpty();
    }

    private DashboardService service(UserService userService, HotspotLiveQueryService hotspotLiveQueryService, WorkspaceService workspaceService) {
        return new DashboardService(
                userService,
                null,
                null,
                null,
                null,
                null,
                null,
                hotspotLiveQueryService,
                null,
                null,
                workspaceService
        );
    }
}
