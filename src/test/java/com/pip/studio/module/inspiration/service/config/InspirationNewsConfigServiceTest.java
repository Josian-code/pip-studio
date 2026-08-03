package com.pip.studio.module.inspiration.service.config;

import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.inspiration.entity.TbInspirationConfigProfile;
import com.pip.studio.module.inspiration.mapper.TbInspirationConfigProfileMapper;
import com.pip.studio.module.inspiration.model.dto.InspirationNewsConfigProfileDTO;
import com.pip.studio.module.inspiration.model.dto.InspirationNewsConfigProfileUpdate;
import com.pip.studio.module.inspiration.model.dto.InspirationAdminBatchPolicyDTO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class InspirationNewsConfigServiceTest {

    @Mock
    private TbInspirationConfigProfileMapper configProfileMapper;

    @Test
    void saveDraftCreatesNewDraftWhenTypeHasNoDraft() {
        when(configProfileMapper.selectOne(any())).thenReturn(null);
        when(configProfileMapper.insert(any(TbInspirationConfigProfile.class))).thenAnswer(invocation -> {
            TbInspirationConfigProfile profile = invocation.getArgument(0);
            profile.setId(101L);
            return 1;
        });

        InspirationNewsConfigProfileDTO result = service().saveConfigDraft(InspirationNewsConfigProfileUpdate.builder()
                .configType("heat")
                .title("热度算法")
                .summary("平台内排名 + 多平台共振")
                .configJson("{\"heatVersion\":\"heat-v8\"}")
                .changeReason("初始化热度配置")
                .operatorUserId(5L)
                .build());

        ArgumentCaptor<TbInspirationConfigProfile> insertCaptor = ArgumentCaptor.forClass(TbInspirationConfigProfile.class);
        verify(configProfileMapper).insert(insertCaptor.capture());
        TbInspirationConfigProfile inserted = insertCaptor.getValue();
        assertThat(inserted.getConfigType()).isEqualTo("heat");
        assertThat(inserted.getConfigVersion()).startsWith("heat-draft-");
        assertThat(inserted.getStatus()).isEqualTo(InspirationNewsConfigService.STATUS_DRAFT);
        assertThat(inserted.getConfigJson()).isEqualTo("{\"heatVersion\":\"heat-v8\"}");
        assertThat(inserted.getImpactPreviewJson()).contains("\"configType\":\"heat\"", "前台资讯选题列表排序");
        assertThat(inserted.getOperatorUserId()).isEqualTo(5L);
        assertThat(result.getProfileId()).isEqualTo(101L);
        assertThat(result.getStatus()).isEqualTo(InspirationNewsConfigService.STATUS_DRAFT);
    }

    @Test
    void saveDraftUpdatesExistingDraftWhenProfileIdProvided() {
        TbInspirationConfigProfile draft = profile(102L, "industry", "industry-draft-old", InspirationNewsConfigService.STATUS_DRAFT);
        when(configProfileMapper.selectById(102L)).thenReturn(draft);

        InspirationNewsConfigProfileDTO result = service().saveConfigDraft(InspirationNewsConfigProfileUpdate.builder()
                .profileId(102L)
                .configType("industry")
                .title("行业分类")
                .summary("补充歧义词")
                .configJson("{\"ambiguityRules\":[\"健康\"]}")
                .changeReason("修正汽车健康度误分")
                .operatorUserId(6L)
                .build());

        ArgumentCaptor<TbInspirationConfigProfile> updateCaptor = ArgumentCaptor.forClass(TbInspirationConfigProfile.class);
        verify(configProfileMapper).updateById(updateCaptor.capture());
        verify(configProfileMapper, never()).insert(any(TbInspirationConfigProfile.class));
        TbInspirationConfigProfile updated = updateCaptor.getValue();
        assertThat(updated.getId()).isEqualTo(102L);
        assertThat(updated.getConfigType()).isEqualTo("industry");
        assertThat(updated.getStatus()).isEqualTo(InspirationNewsConfigService.STATUS_DRAFT);
        assertThat(updated.getConfigJson()).contains("ambiguityRules");
        assertThat(updated.getChangeReason()).isEqualTo("修正汽车健康度误分");
        assertThat(updated.getOperatorUserId()).isEqualTo(6L);
        assertThat(result.getProfileId()).isEqualTo(102L);
    }

    @Test
    void publishDraftArchivesCurrentPublishedAndPublishesDraft() {
        TbInspirationConfigProfile draft = profile(201L, "heat", "heat-draft-20260709100000", InspirationNewsConfigService.STATUS_DRAFT);
        TbInspirationConfigProfile current = profile(200L, "heat", "heat-v20260708090000", InspirationNewsConfigService.STATUS_PUBLISHED);
        when(configProfileMapper.selectById(201L)).thenReturn(draft);
        when(configProfileMapper.selectOne(any())).thenReturn(current);

        InspirationNewsConfigProfileDTO result = service().publishDraft(201L, 5L);

        ArgumentCaptor<TbInspirationConfigProfile> updateCaptor = ArgumentCaptor.forClass(TbInspirationConfigProfile.class);
        verify(configProfileMapper, times(2)).updateById(updateCaptor.capture());
        List<TbInspirationConfigProfile> updates = updateCaptor.getAllValues();
        assertThat(updates.get(0).getId()).isEqualTo(200L);
        assertThat(updates.get(0).getStatus()).isEqualTo(InspirationNewsConfigService.STATUS_ARCHIVED);
        assertThat(updates.get(0).getArchivedTime()).isNotNull();
        assertThat(updates.get(1).getId()).isEqualTo(201L);
        assertThat(updates.get(1).getStatus()).isEqualTo(InspirationNewsConfigService.STATUS_PUBLISHED);
        assertThat(updates.get(1).getConfigVersion()).startsWith("heat-v");
        assertThat(updates.get(1).getPublishedTime()).isNotNull();
        assertThat(updates.get(1).getOperatorUserId()).isEqualTo(5L);
        assertThat(result.getStatus()).isEqualTo(InspirationNewsConfigService.STATUS_PUBLISHED);
    }

    @Test
    void rollbackToProfileCopiesTargetIntoNewPublishedVersion() {
        TbInspirationConfigProfile target = profile(301L, "dedup", "dedup-v20260708090000", InspirationNewsConfigService.STATUS_ARCHIVED);
        TbInspirationConfigProfile current = profile(302L, "dedup", "dedup-v20260709090000", InspirationNewsConfigService.STATUS_PUBLISHED);
        when(configProfileMapper.selectById(301L)).thenReturn(target);
        when(configProfileMapper.selectOne(any())).thenReturn(current);
        when(configProfileMapper.insert(any(TbInspirationConfigProfile.class))).thenAnswer(invocation -> {
            TbInspirationConfigProfile profile = invocation.getArgument(0);
            profile.setId(303L);
            return 1;
        });

        InspirationNewsConfigProfileDTO result = service().rollbackToProfile(301L, 5L, "误合并过多，回滚稳定规则");

        ArgumentCaptor<TbInspirationConfigProfile> archiveCaptor = ArgumentCaptor.forClass(TbInspirationConfigProfile.class);
        ArgumentCaptor<TbInspirationConfigProfile> insertCaptor = ArgumentCaptor.forClass(TbInspirationConfigProfile.class);
        verify(configProfileMapper).updateById(archiveCaptor.capture());
        verify(configProfileMapper).insert(insertCaptor.capture());
        assertThat(archiveCaptor.getValue().getId()).isEqualTo(302L);
        assertThat(archiveCaptor.getValue().getStatus()).isEqualTo(InspirationNewsConfigService.STATUS_ARCHIVED);
        TbInspirationConfigProfile inserted = insertCaptor.getValue();
        assertThat(inserted.getId()).isEqualTo(303L);
        assertThat(inserted.getConfigType()).isEqualTo("dedup");
        assertThat(inserted.getConfigVersion()).startsWith("dedup-rollback-");
        assertThat(inserted.getStatus()).isEqualTo(InspirationNewsConfigService.STATUS_PUBLISHED);
        assertThat(inserted.getTitle()).startsWith("回滚：");
        assertThat(inserted.getChangeReason()).isEqualTo("误合并过多，回滚稳定规则");
        assertThat(inserted.getImpactPreviewJson()).contains("\"rollback\":true", "dedup-v20260708090000");
        assertThat(result.getProfileId()).isEqualTo(303L);
    }

    @Test
    void rollbackRejectsDraftTarget() {
        TbInspirationConfigProfile target = profile(401L, "quality", "quality-draft-20260709100000", InspirationNewsConfigService.STATUS_DRAFT);
        when(configProfileMapper.selectById(401L)).thenReturn(target);

        assertThatThrownBy(() -> service().rollbackToProfile(401L, 5L, "不能回滚草稿"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("不能回滚到草稿配置");

        verify(configProfileMapper, never()).selectOne(any());
        verify(configProfileMapper, never()).insert(any(TbInspirationConfigProfile.class));
        verify(configProfileMapper, never()).updateById(any(TbInspirationConfigProfile.class));
    }

    @Test
    void saveDraftRejectsInvalidConfigJson() {
        when(configProfileMapper.selectOne(any())).thenReturn(null);

        assertThatThrownBy(() -> service().saveConfigDraft(InspirationNewsConfigProfileUpdate.builder()
                .configType("retention")
                .configJson("[\"not-object\"]")
                .build()))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("配置 JSON 必须是对象");

        verify(configProfileMapper, never()).insert(any(TbInspirationConfigProfile.class));
        verify(configProfileMapper, never()).updateById(any(TbInspirationConfigProfile.class));
    }

    @Test
    void saveDraftRejectsTemporaryHotspotConfigTypes() {
        assertThatThrownBy(() -> service().saveConfigDraft(InspirationNewsConfigProfileUpdate.builder()
                .configType("expansion")
                .configJson("{}")
                .build()))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("不支持的资讯选题配置类型");

        assertThatThrownBy(() -> service().previewImpact(InspirationNewsConfigProfileUpdate.builder()
                .configType("article_reference")
                .configJson("{}")
                .build()))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("不支持的资讯选题配置类型");

        verify(configProfileMapper, never()).insert(any(TbInspirationConfigProfile.class));
        verify(configProfileMapper, never()).updateById(any(TbInspirationConfigProfile.class));
    }

    @Test
    void currentAdminBatchPolicyUsesControlledDefaultsWhenCollectionProfileIsMissing() {
        when(configProfileMapper.selectOne(any())).thenReturn(null);

        InspirationAdminBatchPolicyDTO policy = service().currentAdminBatchPolicy();

        assertThat(policy.configVersion()).isEqualTo("collection-default");
        assertThat(policy.maxTargets()).isEqualTo(500);
        assertThat(policy.previewTtlSeconds()).isEqualTo(600);
        assertThat(policy.chunkSize()).isEqualTo(50);
        assertThat(policy.maxConcurrency()).isEqualTo(1);
        assertThat(policy.objectTimeoutSeconds()).isEqualTo(30);
        assertThat(policy.jobTimeoutSeconds()).isEqualTo(3600);
        assertThat(policy.maxRetries()).isEqualTo(2);
    }

    @Test
    void currentAdminBatchPolicyBoundsInvalidPublishedValues() {
        TbInspirationConfigProfile collection = profile(
                501L,
                "collection",
                "collection-v3",
                InspirationNewsConfigService.STATUS_PUBLISHED
        );
        collection.setConfigJson("""
                {
                  "adminBatchGovernance": {
                    "maxTargets": 99999,
                    "previewTtlSeconds": 1,
                    "chunkSize": 0,
                    "maxConcurrency": 99,
                    "objectTimeoutSeconds": 1,
                    "jobTimeoutSeconds": 999999,
                    "maxRetries": 0
                  }
                }
                """);
        when(configProfileMapper.selectOne(any())).thenReturn(collection);

        InspirationAdminBatchPolicyDTO policy = service().currentAdminBatchPolicy();

        assertThat(policy.configVersion()).isEqualTo("collection-v3");
        assertThat(policy.maxTargets()).isEqualTo(2000);
        assertThat(policy.previewTtlSeconds()).isEqualTo(60);
        assertThat(policy.chunkSize()).isEqualTo(1);
        assertThat(policy.maxConcurrency()).isEqualTo(8);
        assertThat(policy.objectTimeoutSeconds()).isEqualTo(5);
        assertThat(policy.jobTimeoutSeconds()).isEqualTo(86400);
        assertThat(policy.maxRetries()).isEqualTo(1);
    }

    private InspirationNewsConfigService service() {
        return new InspirationNewsConfigService(configProfileMapper);
    }

    private TbInspirationConfigProfile profile(Long id, String configType, String configVersion, String status) {
        TbInspirationConfigProfile profile = new TbInspirationConfigProfile();
        profile.setId(id);
        profile.setConfigType(configType);
        profile.setConfigVersion(configVersion);
        profile.setStatus(status);
        profile.setTitle(configType + " 配置");
        profile.setSummary("配置摘要");
        profile.setConfigJson("{\"enabled\":true}");
        profile.setImpactPreviewJson("{\"riskLevel\":\"medium\"}");
        profile.setChangeReason("测试变更");
        profile.setOperatorUserId(1L);
        profile.setCreateTime(LocalDateTime.of(2026, 7, 9, 9, 0));
        profile.setUpdateTime(LocalDateTime.of(2026, 7, 9, 9, 30));
        return profile;
    }
}
