package com.pip.studio.module.inspiration.service.admin;

import com.pip.studio.module.audit.service.AuditLogService;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.inspiration.entity.TbInspirationChannel;
import com.pip.studio.module.inspiration.entity.TbInspirationCollectRecord;
import com.pip.studio.module.inspiration.mapper.TbInspirationCollectRecordMapper;
import com.pip.studio.module.inspiration.model.dto.HotspotCollectExecutionContext;
import com.pip.studio.module.inspiration.service.hotspot.HotspotChannelRecoveryPolicy;
import com.pip.studio.module.execution.model.dto.JobRefDTO;
import com.pip.studio.module.execution.service.JobService;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.common.constant.BasicConstant;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import com.pip.studio.module.inspiration.mapper.TbInspirationChannelMapper;
import com.pip.studio.module.inspiration.mapper.TbHotspotItemMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationPlatformMapper;
import com.pip.studio.module.inspiration.model.dto.InspirationAdminChangePreviewSnapshot;
import com.pip.studio.module.inspiration.model.form.admin.InspirationAdminChannelUpdateForm;
import com.pip.studio.module.inspiration.model.vo.admin.InspirationAdminSubscriptionSummaryVO;
import com.pip.studio.module.inspiration.service.ops.HotspotCacheService;
import com.pip.studio.module.inspiration.service.hotspot.HotspotIdentityService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.apache.ibatis.session.Configuration;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.never;

@ExtendWith(MockitoExtension.class)
class InspirationAdminChannelManagementServiceTest {

    @Mock
    private TbInspirationChannelMapper channelMapper;
    @Mock
    private TbHotspotItemMapper hotspotItemMapper;
    @Mock
    private TbInspirationPlatformMapper platformMapper;
    @Mock
    private InspirationAdminCatalogQueryService queryService;
    @Mock
    private InspirationAdminChangePreviewCacheService previewCacheService;
    @Mock
    private InspirationAdminChannelConfigSchemaService configSchemaService;
    @Mock
    private HotspotCacheService hotspotCacheService;
    @Mock
    private HotspotIdentityService identityService;
    @Mock
    private AuditLogService auditLogService;
    @Mock
    private com.pip.studio.module.inspiration.service.subscription.InspirationCustomSubscriptionPersistenceService subscriptionPersistenceService;

    @ParameterizedTest
    @ValueSource(strings = {"system", "workspace", "failed", "partial", "empty", "cached", "wrong-job",
            "wrong-token", "stale-config", "stale-governance", "stale-ownership", "canceled", "lease-lost"})
    void activationRequiresCurrentSuccessfulEvidenceAndPreservesOwnership(String scenario) {
        initTableInfo(TbInspirationChannel.class);
        var jobs = org.mockito.Mockito.mock(JobService.class);
        var records = org.mockito.Mockito.mock(TbInspirationCollectRecordMapper.class);
        var service = service();
        service.setExecutionServices(jobs, records);
        var context = new HotspotCollectExecutionContext(201L, "lease", BasicConstant.SYSTEM_WORKSPACE_ID,
                9L, "manual", 10L);
        if (List.of("canceled", "lease-lost").contains(scenario)) {
            when(jobs.lockRunningAdminJob(201L, "lease", BasicConstant.SYSTEM_WORKSPACE_ID, 9L))
                    .thenThrow(new BusinessException(com.pip.studio.common.code.Code.INSP_STATE_NOT_ALLOWED));
            assertThatThrownBy(() -> service.enableAfterValidation(context)).isInstanceOf(BusinessException.class);
            org.mockito.Mockito.verifyNoInteractions(channelMapper, records, auditLogService, hotspotCacheService);
            return;
        }
        TbInspirationChannel current = channel();
        current.setLifecycleStatus("disabled");
        current.setComplianceStatus("blocked");
        current.setManualRequired(true);
        current.setLastCollectRecordId(301L);
        if ("workspace".equals(scenario)) {
            current.setSourceScope("workspace");
            current.setWorkspaceId(999L);
        }
        var input = JsonPayloads.objectNode();
        input.put("action", "validateAndEnableHotspotChannel");
        input.put("channel_id", 10L);
        input.put("enable_fingerprint", HotspotChannelRecoveryPolicy.enableFingerprint(current));
        var job = new com.pip.studio.module.execution.entity.TbJob();
        job.setId(201L);
        job.setCommandId(101L);
        job.setType("hotspot_global_refresh");
        job.setInputJson(input.toString());
        when(jobs.lockRunningAdminJob(201L, "lease", BasicConstant.SYSTEM_WORKSPACE_ID, 9L))
                .thenReturn(new JobRefDTO(201L, BasicConstant.SYSTEM_WORKSPACE_ID, 101L, null, "", "", 9L,
                        null, null, job.getType(), "running", job.getInputJson(), "{}", "", 1, 3, 900,
                        false, null, null, "worker"));
        var run = new TbInspirationCollectRecord();
        run.setId(301L);
        run.setChannelId(10L);
        run.setJobId("wrong-job".equals(scenario) ? 202L : 201L);
        run.setExecutionToken("wrong-token".equals(scenario) ? "old" : "lease");
        run.setStatus("failed".equals(scenario) ? "failed" : "succeeded");
        run.setValidCount("empty".equals(scenario) ? 0 : 3);
        run.setInvalidCount(0);
        run.setFailedCount(0);
        run.setDiagnosticJson("{\"statusCode\":" + ("cached".equals(scenario) ? 304 : 200)
                + ",\"partial\":" + "partial".equals(scenario) + "}");
        var snapshot = JsonPayloads.objectNode();
        snapshot.putObject("channel").put("executionConfigFingerprint", HotspotChannelRecoveryPolicy.configFingerprint(current));
        run.setExecutionSnapshotJson(snapshot.toString());
        when(channelMapper.selectById(10L)).thenReturn(current);
        if ("stale-config".equals(scenario)) current.setSourceUrl("https://changed.example/feed");
        if ("stale-governance".equals(scenario)) current.setLifecycleStatus("paused");
        if ("stale-ownership".equals(scenario)) current.setWorkspaceId(888L);
        if (!scenario.startsWith("stale-")) when(records.selectById(301L)).thenReturn(run);
        if (!List.of("system", "workspace").contains(scenario)) {
            assertThatThrownBy(() -> service.enableAfterValidation(context)).isInstanceOf(BusinessException.class);
            verify(channelMapper, never()).update(any(), any());
            org.mockito.Mockito.verifyNoInteractions(auditLogService, hotspotCacheService);
            return;
        }
        when(channelMapper.update(any(), any())).thenReturn(1);
        service.enableAfterValidation(context);
        var update = ArgumentCaptor.forClass(com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper.class);
        verify(channelMapper).update(org.mockito.ArgumentMatchers.isNull(), update.capture());
        assertThat(update.getValue().getSqlSet()).contains("f_lifecycle_status", "f_compliance_status", "f_manual_required")
                .doesNotContain("f_workspace_id", "f_source_scope", "f_followable", "f_subscription_enabled",
                        "f_hotlist_enabled", "f_subscription_catalog_visible", "f_collect_policy");
        assertThat(update.getValue().getParamNameValuePairs()).containsValues("active", "allowed", "observing", false);
        verify(auditLogService).recordSystemExecutionAction(org.mockito.ArgumentMatchers.eq(9L), any(),
                org.mockito.ArgumentMatchers.eq(10L), org.mockito.ArgumentMatchers.eq("channel.validate_enable"),
                org.mockito.ArgumentMatchers.eq("disabled"), org.mockito.ArgumentMatchers.eq("active"),
                org.mockito.ArgumentMatchers.eq("succeeded"), any(), any(),
                org.mockito.ArgumentMatchers.eq(101L), org.mockito.ArgumentMatchers.eq(201L));
        verify(hotspotCacheService).invalidateInspirationCatalogCaches();
    }

    @Test
    void htmlCreationPublishesThePersistedChannelRecipeVersionWithoutUserFollows() {
        var form = new com.pip.studio.module.inspiration.model.form.admin.InspirationAdminChannelCreateForm();
        form.setPlatformId(1L);
        form.setChannelKey("admin.html.news");
        form.setChannelName("News");
        form.setSourceMode("html");
        form.setSourceKind("html");
        form.setCollectMode("html");
        form.setAdapterCode("generic_html");
        form.setSourceUrl("https://example.com/news");
        form.setConfigJson("{\"pageUrl\":\"https://example.com/news\",\"itemSelector\":\"article\"}");
        var platform = new com.pip.studio.module.inspiration.entity.TbInspirationPlatform();
        platform.setId(1L);
        when(platformMapper.selectById(1L)).thenReturn(platform);
        when(identityService.canonicalSourceUrl(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(identityService.sha256(any())).thenReturn("a".repeat(64));
        when(configSchemaService.validateConfig(any())).thenAnswer(invocation -> invocation.getArgument(0));
        org.mockito.Mockito.doAnswer(invocation -> {
            ((TbInspirationChannel) invocation.getArgument(0)).setId(10L);
            return 1;
        }).when(channelMapper).insert(any(TbInspirationChannel.class));

        service().create(form, 9L);

        var channel = ArgumentCaptor.forClass(TbInspirationChannel.class);
        var order = org.mockito.Mockito.inOrder(channelMapper, subscriptionPersistenceService);
        order.verify(channelMapper).insert(channel.capture());
        order.verify(subscriptionPersistenceService).publishHtmlRecipeProfile(
                org.mockito.ArgumentMatchers.same(channel.getValue()), org.mockito.ArgumentMatchers.eq(9L), any());
        assertThat(channel.getValue().getSourceScope()).isEqualTo("system");
        assertThat(channel.getValue().getConfigSchemaVersion()).isEqualTo("inspiration-html-rss-v1");
        assertThat(channel.getValue().getTemplateVersion()).isEqualTo("html-rss-aaaaaaaaaaaa-1");
        assertThat(channel.getValue().getMetaJson()).contains("\"recipeVersion\":\"html-rss-aaaaaaaaaaaa-1\"");
    }

    @Test
    void previewKeepsProtectedSourceAndConfigFieldsWhenTheyAreOmitted() {
        TbInspirationChannel current = channel();
        InspirationAdminChannelUpdateForm form = updateForm();
        when(channelMapper.selectById(10L)).thenReturn(current);
        when(queryService.getSubscriptionSummary(10L))
                .thenReturn(InspirationAdminSubscriptionSummaryVO.builder()
                        .channelId(10L)
                        .subscriptionCount(5L)
                        .workspaceCount(2L)
                        .inspirationTypeCounts(Map.of("article", 5L))
                        .build());
        when(hotspotCacheService.queryHash(any())).thenReturn("payload-hash");
        when(previewCacheService.save(any())).thenReturn("preview-token");
        when(configSchemaService.mergePatch(any(), any(), any(), any()))
                .thenReturn("{\"route\":\"/rss\"}");

        var preview = service().preview(form);

        assertThat(form.getSourceUrl()).isEqualTo("https://feed.example/rss.xml");
        assertThat(form.getTemplateSchemaJson()).isEqualTo("{\"type\":\"object\"}");
        assertThat(form.getConfigJson()).isEqualTo("{\"route\":\"/rss\"}");
        assertThat(preview.getPreviewToken()).isEqualTo("preview-token");
        ArgumentCaptor<InspirationAdminChangePreviewSnapshot> captor =
                ArgumentCaptor.forClass(InspirationAdminChangePreviewSnapshot.class);
        verify(previewCacheService).save(captor.capture());
        assertThat(captor.getValue().getPayloadHash()).isEqualTo("payload-hash");
    }

    @Test
    void hotlistOnlyChannelKeepsFollowabilityWhenEditing() {
        TbInspirationChannel current = channel();
        current.setHotlistEnabled(true);
        current.setSubscriptionEnabled(false);
        current.setFollowable(true);
        InspirationAdminChannelUpdateForm form = updateForm();
        form.setHotlistEnabled(true);
        form.setSubscriptionEnabled(false);
        form.setFollowable(true);
        stubPreview(current);

        assertThat(service().preview(form).getPreviewToken()).isEqualTo("preview-token");
        assertThat(form.getFollowable()).isTrue();
    }

    @Test
    void previewRejectsHeatWeightAboveOne() {
        TbInspirationChannel current = channel();
        InspirationAdminChannelUpdateForm form = updateForm();
        form.setHeatWeight(new BigDecimal("1.0001"));
        when(channelMapper.selectById(10L)).thenReturn(current);

        assertThatThrownBy(() -> service().preview(form))
                .isInstanceOf(BusinessException.class);
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({
            "active,restricted", "active,candidate", "restricted,paused",
            "restricted,active", "candidate,active", "disabled,active"
    })
    void lifecycleEditingCannotInventFaultsOrBypassVerifiedActivation(String currentStatus, String targetStatus) {
        var current = channel();
        current.setLifecycleStatus(currentStatus);
        var form = updateForm();
        form.setLifecycleStatus(targetStatus);
        when(channelMapper.selectById(10L)).thenReturn(current);
        assertThatThrownBy(() -> service().preview(form)).isInstanceOf(BusinessException.class);
        verify(channelMapper, never()).update(any(), any());
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({
            "rss,true,false", "rss,false,true", "rss,true,true",
            "json,true,false", "json,false,true", "json,true,true",
            "html,true,false", "html,false,true", "html,true,true"
    })
    void updatesPurposeIndependentlyOfSourceFormat(String sourceKind, boolean hotlist, boolean subscription) {
        initTableInfo(TbInspirationChannel.class);
        var current = channel();
        current.setSourceKind(sourceKind);
        current.setHotlistEnabled(!hotlist);
        current.setSubscriptionEnabled(true);
        var form = updateForm();
        form.setSourceKind(sourceKind);
        form.setHotlistEnabled(hotlist);
        form.setSubscriptionEnabled(subscription);
        var platform = new com.pip.studio.module.inspiration.entity.TbInspirationPlatform();
        platform.setId(1L);
        when(channelMapper.selectById(10L)).thenReturn(current);
        when(platformMapper.selectById(1L)).thenReturn(platform);
        when(configSchemaService.mergePatch(any(), any(), any(), any())).thenReturn(current.getConfigJson());
        when(channelMapper.update(any(), any())).thenReturn(1);
        org.mockito.Mockito.lenient().when(identityService.canonicalSourceUrl(any()))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(identityService.sha256(any())).thenReturn("a".repeat(64));

        service().update(form, 9L);

        var update = ArgumentCaptor.forClass(com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper.class);
        verify(channelMapper).update(org.mockito.ArgumentMatchers.isNull(), update.capture());
        assertThat(update.getValue().getSqlSet()).contains("f_hotlist_enabled", "f_subscription_enabled", "f_next_collect_time")
                .doesNotContain("f_workspace_id", "f_fetch_checkpoint_json");
        assertThat(form.getHotlistEnabled()).isEqualTo(hotlist);
        assertThat(form.getSubscriptionEnabled()).isEqualTo(subscription);
        assertThat(form.getConfigJson()).isEqualTo(current.getConfigJson());
    }

    @Test
    void workspaceChannelCanBeEditedWithoutBecomingPublicOrClearingManualState() {
        TbInspirationChannel current = channel();
        current.setSourceScope("workspace");
        current.setWorkspaceId(88L);
        current.setManualRequired(true);
        current.setManualRequiredReason("source_blocked");
        InspirationAdminChannelUpdateForm form = updateForm();
        stubPreview(current);
        var preview = service().preview(form);
        assertThat(preview.getPreviewToken()).isEqualTo("preview-token");
        assertThat(form.getManualRequired()).isTrue();
        assertThat(form.getManualRequiredReason()).isEqualTo("source_blocked");
        form.setSubscriptionCatalogVisible(true);
        assertThatThrownBy(() -> service().preview(form)).isInstanceOf(BusinessException.class)
                .hasMessageContaining("公共目录");
    }

    @Test
    void operationalPausePreservesHistoryWithoutResettingCursors() {
        TbInspirationChannel current = channel();
        InspirationAdminChannelUpdateForm form = updateForm();
        form.setLifecycleStatus("paused");
        stubPreview(current);
        var preview = service().preview(form);
        assertThat(preview.getCursorReset()).isFalse();
        assertThat(preview.getReschedule()).isFalse();
        assertThat(preview.getHistoryPreserved()).isTrue();
        var collection = preview.getServiceChanges().stream()
                .filter(change -> "collectable".equals(change.getFieldCode())).findFirst().orElseThrow();
        assertThat(collection.getBeforeValue()).isNotEqualTo(collection.getAfterValue());
        var reading = preview.getServiceChanges().stream()
                .filter(change -> "existingUserReadable".equals(change.getFieldCode())).findFirst().orElseThrow();
        assertThat(reading.getBeforeValue()).isEqualTo(reading.getAfterValue());
    }

    @Test
    void sourceChangeUpdatesCollectorUrlAndRedactsImpactValues() {
        TbInspirationChannel current = channel();
        InspirationAdminChannelUpdateForm form = updateForm();
        form.setSourceUrl("https://feed.example/new.xml");
        stubPreview(current);
        when(identityService.canonicalSourceUrl(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(configSchemaService.validateConfig(any())).thenAnswer(invocation -> invocation.getArgument(0));
        var preview = service().preview(form);
        assertThat(form.getConfigJson()).contains("\"feedUrl\":\"https://feed.example/new.xml\"");
        assertThat(preview.toString()).doesNotContain("https://feed.example/new.xml");
        assertThat(preview.getCursorReset()).isTrue();
        assertThat(preview.getReschedule()).isTrue();
        assertThat(preview.getHistoryPreserved()).isTrue();
    }

    @Test
    void editCannotSwitchCollectorIdentity() {
        when(channelMapper.selectById(10L)).thenReturn(channel());
        InspirationAdminChannelUpdateForm form = updateForm();
        form.setAdapterCode("another-adapter");
        assertThatThrownBy(() -> service().preview(form)).isInstanceOf(BusinessException.class)
                .hasMessageContaining("不可在编辑中切换");
    }

    @Test
    void operationOnlyEditDoesNotRequireSourcePreview() {
        TbInspirationChannel current = channel();
        when(channelMapper.selectById(10L)).thenReturn(current);
        when(configSchemaService.mergePatch(any(), any(), any(), any())).thenReturn(current.getConfigJson());

        assertThat(service().sourceDraft(updateForm(), true)).isNull();
    }

    @Test
    void sourceDraftPreservesEntityAndCanBeReusedForImpactPreview() {
        TbInspirationChannel current = channel();
        current.setConfigStatus("incomplete");
        InspirationAdminChannelUpdateForm form = updateForm();
        form.setConfigPatchJson("{\"timeoutSeconds\":20}");
        form.setSubscriptionCatalogVisible(true);
        stubPreview(current);
        when(configSchemaService.mergePatch(any(), any(), any(), any()))
                .thenReturn("{\"route\":\"/rss\",\"timeoutSeconds\":20}");
        when(configSchemaService.validateConfig(any())).thenAnswer(invocation -> invocation.getArgument(0));

        TbInspirationChannel draft = service().sourceDraft(form, true);
        assertThat(draft).isNotSameAs(current);
        assertThat(draft.getConfigJson()).contains("\"timeoutSeconds\":20");
        assertThat(current.getConfigJson()).isEqualTo("{\"route\":\"/rss\"}");
        assertThat(form.getConfigPatchJson()).isNull();
        assertThat(service().preview(form).getPreviewToken()).isEqualTo("preview-token");
    }

    private void stubPreview(TbInspirationChannel current) {
        when(channelMapper.selectById(10L)).thenReturn(current);
        when(configSchemaService.mergePatch(any(), any(), any(), any())).thenReturn(current.getConfigJson());
        when(queryService.getSubscriptionSummary(10L)).thenReturn(InspirationAdminSubscriptionSummaryVO.builder()
                .channelId(10L).subscriptionCount(0L).workspaceCount(0L).inspirationTypeCounts(Map.of()).build());
        when(hotspotCacheService.queryHash(any())).thenReturn("payload-hash");
        when(previewCacheService.save(any())).thenReturn("preview-token");
    }

    @Test
    void resumingAnOperationalPauseReschedulesWithoutClearingTheCursor() {
        var current = channel();
        current.setLifecycleStatus("paused");
        stubPreview(current);
        var preview = service().preview(updateForm());
        assertThat(preview.getReschedule()).isTrue();
        assertThat(preview.getCursorReset()).isFalse();
    }

    @Test
    void intervalChangesRescheduleOnlyAutomaticEligibleChannelsWithoutClearingHistory() {
        var current = channel();
        stubPreview(current);
        var form = updateForm();
        form.setRefreshIntervalSeconds(current.getRefreshIntervalSeconds() + 600);
        var preview = service().preview(form);
        assertThat(preview.getReschedule()).isTrue();
        assertThat(preview.getCursorReset()).isFalse();
        form.setLifecycleStatus("paused");
        assertThat(service().preview(form).getReschedule()).isFalse();
        form.setLifecycleStatus("active");
        form.setCollectPolicy("manual");
        assertThat(service().preview(form).getReschedule()).isFalse();
    }

    @Test
    void directUpdateDoesNotRequireAChangePreviewTokenOrReasonAndStillAudits() {
        initTableInfo(TbInspirationChannel.class);
        var current = channel();
        var platform = new com.pip.studio.module.inspiration.entity.TbInspirationPlatform();
        platform.setId(1L);
        var form = updateForm();
        form.setChannelName("Renamed feed");
        form.setRefreshIntervalSeconds(current.getRefreshIntervalSeconds() + 60);
        form.setReason(null);
        when(channelMapper.selectById(10L)).thenReturn(current);
        when(platformMapper.selectById(1L)).thenReturn(platform);
        when(configSchemaService.mergePatch(any(), any(), any(), any())).thenReturn(current.getConfigJson());
        when(channelMapper.update(any(), any())).thenReturn(1);
        when(identityService.canonicalSourceUrl(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(identityService.sha256(any())).thenReturn("a".repeat(64));

        service().update(form, 9L);

        verify(previewCacheService, never()).require(any(), any(), any(), any(), any());
        var update = ArgumentCaptor.forClass(com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper.class);
        verify(channelMapper).update(org.mockito.ArgumentMatchers.isNull(), update.capture());
        assertThat(update.getValue().getSqlSet()).contains("f_next_collect_time")
                .doesNotContain("f_fetch_checkpoint_json", "f_workspace_id");
        verify(auditLogService).recordSystemAction(eq(9L), eq("inspiration_channel"), eq(10L),
                eq("inspiration.channel.update"), any(), any(), eq("succeeded"), eq("200"), any());
    }

    @Test
    void sanitizedHomeAddressDoesNotReplaceTheStoredAddress() {
        var current = channel();
        current.setHomeUrl("https://feed.example/?token=secret");
        stubPreview(current);
        var form = updateForm();
        form.setHomeUrl(InspirationAdminCatalogQueryService.sanitizeUrl(current.getHomeUrl()));
        service().preview(form);
        assertThat(form.getHomeUrl()).isEqualTo(current.getHomeUrl());
    }

    @Test
    void templateParametersCannotBeRemovedAndTemplatesCannotBecomeExecutable() {
        var current = channel();
        current.setEntryType("route_template");
        current.setLifecycleStatus("paused");
        current.setCollectPolicy("manual");
        current.setTemplateSchemaJson("{\"properties\":{\"id\":{\"type\":\"string\"}}}");
        when(channelMapper.selectById(10L)).thenReturn(current);
        var form = updateForm();
        form.setEntryType("route_template");
        form.setCollectPolicy("manual");
        form.setLifecycleStatus("paused");
        form.setTemplateSchemaJson("{\"properties\":{}}");
        assertThatThrownBy(() -> service().preview(form)).isInstanceOf(BusinessException.class)
                .hasMessageContaining("路由协议");
        form.setTemplateSchemaJson(current.getTemplateSchemaJson());
        form.setLifecycleStatus("active");
        assertThatThrownBy(() -> service().preview(form)).isInstanceOf(BusinessException.class)
                .hasMessageContaining("参数模板不能直接采集");
    }

    @Test
    void hotlistCannotUseOnFollowCollectionAndManualFaultCannotBeActivatedByEditing() {
        var current = channel();
        current.setHotlistEnabled(true);
        when(channelMapper.selectById(10L)).thenReturn(current);
        var form = updateForm();
        form.setHotlistEnabled(true);
        form.setCollectPolicy("on_follow");
        assertThatThrownBy(() -> service().preview(form)).isInstanceOf(BusinessException.class)
                .hasMessageContaining("持续采集");
        current.setLifecycleStatus("paused");
        current.setManualRequired(true);
        current.setManualRequiredReason("consecutive_collect_failure");
        form.setCollectPolicy("always");
        assertThatThrownBy(() -> service().preview(form)).isInstanceOf(BusinessException.class)
                .hasMessageContaining("故障修复");
    }

    private InspirationAdminChannelManagementService service() {
        return new InspirationAdminChannelManagementService(
                channelMapper,
                hotspotItemMapper,
                platformMapper,
                queryService,
                previewCacheService,
                configSchemaService,
                hotspotCacheService,
                identityService,
                auditLogService,
                subscriptionPersistenceService
        );
    }

    private TbInspirationChannel channel() {
        TbInspirationChannel channel = new TbInspirationChannel();
        channel.setId(10L);
        channel.setVersion(7L);
        channel.setSourceScope("system");
        channel.setPlatformId(1L);
        channel.setChannelKey("daily.rss");
        channel.setChannelName("Daily RSS");
        channel.setChannelDescription("Daily feed");
        channel.setIconSourceUrl("https://img.example/rss.png");
        channel.setIconStorageKey("channel/rss.png");
        channel.setSourceKind("rss");
        channel.setHotlistEnabled(false);
        channel.setSubscriptionEnabled(true);
        channel.setRecommendedInspirationType("article");
        channel.setEntryType("executable_channel");
        channel.setPrimaryHotlist(false);
        channel.setRegionOverride("global");
        channel.setLanguageOverride("zh-CN");
        channel.setTimezoneOverride("Asia/Shanghai");
        channel.setHotlistCatalogVisible(false);
        channel.setSubscriptionCatalogVisible(false);
        channel.setFollowable(false);
        channel.setCollectPolicy("always");
        channel.setCollectMode("rss");
        channel.setAdapterCode("rss");
        channel.setAuthMode("none");
        channel.setSourceUrl("https://feed.example/rss.xml");
        channel.setSourceUrlHash("source-hash");
        channel.setHomeUrl("https://feed.example");
        channel.setTemplateSchemaJson("{\"type\":\"object\"}");
        channel.setConfigSchemaVersion("inspiration-channel-v1");
        channel.setConfigJson("{\"route\":\"/rss\"}");
        channel.setConfigHash("config-hash");
        channel.setConfigStatus("ready");
        channel.setCredentialProfileKey("none");
        channel.setRefreshIntervalSeconds(300);
        channel.setPriority(100);
        channel.setLifecycleStatus("active");
        channel.setComplianceStatus("allowed");
        channel.setManualRequired(false);
        channel.setManualRequiredReason("none");
        channel.setHeatWeight(BigDecimal.ONE);
        channel.setSortWeight(0);
        channel.setMetaJson("{}");
        return channel;
    }

    private InspirationAdminChannelUpdateForm updateForm() {
        InspirationAdminChannelUpdateForm form = new InspirationAdminChannelUpdateForm();
        form.setChannelId(10L);
        form.setVersion(7L);
        form.setPlatformId(1L);
        form.setChannelName("Daily RSS Updated");
        form.setChannelDescription("Daily feed");
        form.setSourceKind("rss");
        form.setHotlistEnabled(false);
        form.setSubscriptionEnabled(true);
        form.setRecommendedInspirationType("article");
        form.setEntryType("executable_channel");
        form.setPrimaryHotlist(false);
        form.setHotlistCatalogVisible(false);
        form.setSubscriptionCatalogVisible(false);
        form.setFollowable(false);
        form.setCollectPolicy("always");
        form.setCollectMode("rss");
        form.setAdapterCode("rss");
        form.setHomeUrl("https://feed.example");
        form.setRefreshIntervalSeconds(300);
        form.setPriority(100);
        form.setLifecycleStatus("active");
        form.setComplianceStatus("allowed");
        form.setManualRequired(false);
        form.setManualRequiredReason("none");
        form.setHeatWeight(BigDecimal.ONE);
        form.setSortWeight(0);
        return form;
    }

    private static void initTableInfo(Class<?> entityType) {
        if (TableInfoHelper.getTableInfo(entityType) == null) {
            TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new Configuration(), ""), entityType);
        }
    }
}
