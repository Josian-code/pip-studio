package com.pip.studio.module.inspiration.service.admin;

import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.inspiration.entity.TbInspirationPlatform;
import com.pip.studio.module.inspiration.mapper.TbHotspotItemMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationPlatformMapper;
import com.pip.studio.module.inspiration.model.form.admin.InspirationAdminPlatformUpdateForm;
import com.pip.studio.module.inspiration.model.vo.admin.InspirationAdminPlatformVO;
import com.pip.studio.module.inspiration.service.ops.HotspotCacheService;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class InspirationAdminPlatformManagementServiceTest {

    @Mock
    private TbInspirationPlatformMapper platformMapper;
    @Mock
    private TbHotspotItemMapper hotspotItemMapper;
    @Mock
    private InspirationAdminCatalogQueryService queryService;
    @Mock
    private HotspotCacheService hotspotCacheService;
    @Mock
    private AuditLogService auditLogService;

    @BeforeEach
    void initMyBatisMetadata() {
        if (TableInfoHelper.getTableInfo(TbInspirationPlatform.class) == null) {
            TableInfoHelper.initTableInfo(
                    new MapperBuilderAssistant(new Configuration(), ""),
                    TbInspirationPlatform.class
            );
        }
    }

    @Test
    void updateKeepsLogoFieldsWhenTheAdminDetailDoesNotReturnTheirRawValues() {
        TbInspirationPlatform current = platform();
        TbInspirationPlatform after = platform();
        after.setPlatformName("Daily Hot News");
        after.setVersion(5L);
        InspirationAdminPlatformUpdateForm form = updateForm();
        InspirationAdminPlatformVO result = InspirationAdminPlatformVO.builder()
                .platformId(1L)
                .platformKey("daily")
                .platformName("Daily Hot News")
                .build();
        when(platformMapper.selectOne(any())).thenReturn(current, after);
        when(platformMapper.update(any(), any())).thenReturn(1);
        when(queryService.getPlatform("daily")).thenReturn(result);

        InspirationAdminPlatformVO updated = service().update(form, 9L);

        assertThat(form.getLogoSourceUrl()).isEqualTo("https://img.example/daily.png");
        assertThat(form.getLogoStorageKey()).isEqualTo("platform/daily.png");
        assertThat(updated.getPlatformName()).isEqualTo("Daily Hot News");
        verify(hotspotItemMapper).markHotspotsDirtyByPlatformIds(List.of(1L));
    }

    @Test
    void updateRejectsHeatWeightAboveOneBeforeWriting() {
        when(platformMapper.selectOne(any())).thenReturn(platform());
        InspirationAdminPlatformUpdateForm form = updateForm();
        form.setHeatWeight(new BigDecimal("1.1000"));

        assertThatThrownBy(() -> service().update(form, 9L))
                .isInstanceOf(com.pip.studio.common.exception.BusinessException.class);

        verify(platformMapper, never()).update(any(), any());
        verify(hotspotItemMapper, never()).markHotspotsDirtyByPlatformIds(any());
    }

    private InspirationAdminPlatformManagementService service() {
        return new InspirationAdminPlatformManagementService(
                platformMapper,
                hotspotItemMapper,
                queryService,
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
        platform.setAccessRegion("domestic");
        platform.setNsfw(false);
        platform.setHomeUrl("https://daily.example");
        platform.setLogoSourceUrl("https://img.example/daily.png");
        platform.setLogoStorageKey("platform/daily.png");
        platform.setAliasJson("[\"Daily\"]");
        platform.setCatalogVisible(true);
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
        form.setAccessRegion("domestic");
        form.setNsfw(false);
        form.setHomeUrl("https://daily.example");
        form.setAliases(List.of("Daily"));
        form.setCatalogVisible(true);
        form.setHeatWeight(BigDecimal.ONE);
        form.setSortWeight(10);
        return form;
    }
}
