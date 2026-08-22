package com.pip.studio.module.inspiration.service.admin;

import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.inspiration.entity.TbInspirationPlatform;
import com.pip.studio.module.inspiration.mapper.TbHotspotItemMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationChannelMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationPlatformMapper;
import com.pip.studio.module.inspiration.model.dto.InspirationAdminChangePreviewSnapshot;
import com.pip.studio.module.inspiration.model.form.admin.InspirationAdminPlatformUpdateForm;
import com.pip.studio.module.inspiration.model.vo.admin.InspirationAdminPlatformUserSummaryVO;
import com.pip.studio.module.inspiration.service.ops.HotspotCacheService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class InspirationAdminPlatformManagementServiceTest {

    @Mock
    private TbInspirationPlatformMapper platformMapper;
    @Mock
    private TbHotspotItemMapper hotspotItemMapper;
    @Mock
    private TbInspirationChannelMapper channelMapper;
    @Mock
    private InspirationAdminCatalogQueryService queryService;
    @Mock
    private InspirationAdminChangePreviewCacheService previewCacheService;
    @Mock
    private HotspotCacheService hotspotCacheService;
    @Mock
    private AuditLogService auditLogService;

    @Test
    void previewKeepsLogoFieldsWhenTheAdminDetailDoesNotReturnTheirRawValues() {
        TbInspirationPlatform current = platform();
        InspirationAdminPlatformUpdateForm form = updateForm();
        when(platformMapper.selectOne(any())).thenReturn(current);
        when(channelMapper.selectCount(any())).thenReturn(2L);
        when(queryService.getPlatformUserSummary("daily"))
                .thenReturn(InspirationAdminPlatformUserSummaryVO.builder()
                        .subscriptionCount(3L)
                        .subscriptionWorkspaceCount(2L)
                        .build());
        when(hotspotCacheService.queryHash(any())).thenReturn("payload-hash");
        when(previewCacheService.save(any())).thenReturn("preview-token");

        var preview = service().preview(form);

        assertThat(form.getLogoSourceUrl()).isEqualTo("https://img.example/daily.png");
        assertThat(form.getLogoStorageKey()).isEqualTo("platform/daily.png");
        assertThat(preview.getPreviewToken()).isEqualTo("preview-token");
        ArgumentCaptor<InspirationAdminChangePreviewSnapshot> captor =
                ArgumentCaptor.forClass(InspirationAdminChangePreviewSnapshot.class);
        verify(previewCacheService).save(captor.capture());
        assertThat(captor.getValue().getPayloadHash()).isEqualTo("payload-hash");
    }

    private InspirationAdminPlatformManagementService service() {
        return new InspirationAdminPlatformManagementService(
                platformMapper,
                hotspotItemMapper,
                channelMapper,
                queryService,
                previewCacheService,
                hotspotCacheService,
                auditLogService
        );
    }

    private TbInspirationPlatform platform() {
        TbInspirationPlatform platform = new TbInspirationPlatform();
        platform.setId(1L);
        platform.setVersion(4L);
        platform.setPlatformKey("daily");
        platform.setPlatformName("Daily Hot");
        platform.setPlatformType("media");
        platform.setDefaultRegion("global");
        platform.setDefaultLanguage("zh-CN");
        platform.setDefaultTimezone("Asia/Shanghai");
        platform.setHomeUrl("https://daily.example");
        platform.setLogoSourceUrl("https://img.example/daily.png");
        platform.setLogoStorageKey("platform/daily.png");
        platform.setAliasJson("[\"Daily\"]");
        platform.setCatalogVisible(true);
        platform.setLifecycleStatus("active");
        platform.setHeatWeight(BigDecimal.ONE);
        platform.setSortWeight(10);
        return platform;
    }

    private InspirationAdminPlatformUpdateForm updateForm() {
        InspirationAdminPlatformUpdateForm form = new InspirationAdminPlatformUpdateForm();
        form.setPlatformKey("daily");
        form.setVersion(4L);
        form.setPlatformName("Daily Hot News");
        form.setPlatformType("media");
        form.setDefaultRegion("global");
        form.setDefaultLanguage("zh-CN");
        form.setDefaultTimezone("Asia/Shanghai");
        form.setHomeUrl("https://daily.example");
        form.setAliases(List.of("Daily"));
        form.setCatalogVisible(true);
        form.setLifecycleStatus("active");
        form.setHeatWeight(BigDecimal.ONE);
        form.setSortWeight(10);
        return form;
    }
}
