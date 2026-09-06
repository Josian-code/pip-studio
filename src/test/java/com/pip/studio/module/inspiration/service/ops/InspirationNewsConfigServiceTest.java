package com.pip.studio.module.inspiration.service.ops;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.inspiration.entity.TbInspirationConfigProfile;
import com.pip.studio.module.inspiration.mapper.TbInspirationConfigProfileMapper;
import com.pip.studio.module.inspiration.model.form.admin.InspirationAdminConfigSaveForm;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class InspirationNewsConfigServiceTest {
    @Mock TbInspirationConfigProfileMapper mapper;
    @Mock AuditLogService audit;
    private final Clock clock = Clock.fixed(Instant.parse("2026-09-05T12:00:00Z"), ZoneOffset.UTC);

    @BeforeAll
    static void metadata() {
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""),
                TbInspirationConfigProfile.class);
    }

    @Test
    void sourceCreationGatesAreDynamicAndOpmlIsSubordinateToTheMasterSwitch() {
        var profile = profile();
        profile.setConfigType("subscription");
        profile.setConfigJson("{\"userSourceCreationEnabled\":false,\"opmlImportEnabled\":true}");
        when(mapper.selectOne(any())).thenReturn(profile);
        assertThatThrownBy(() -> service().requireUserSourceCreation(false))
                .isInstanceOf(BusinessException.class).hasMessageContaining("暂停新增渠道");
        assertThatThrownBy(() -> service().requireUserSourceCreation(true))
                .isInstanceOf(BusinessException.class).hasMessageContaining("暂停新增渠道");
        profile.setConfigJson("{\"userSourceCreationEnabled\":true,\"opmlImportEnabled\":false}");
        assertThatCode(() -> service().requireUserSourceCreation(false)).doesNotThrowAnyException();
        assertThatThrownBy(() -> service().requireUserSourceCreation(true)).hasMessageContaining("暂停 OPML");
        profile.setConfigJson("{}");
        assertThatCode(() -> service().requireUserSourceCreation(true)).doesNotThrowAnyException();
    }

    @Test
    void publicOptionsUseCurrentPolicyAndCannotOverrideTheMasterSwitch() {
        var profile = profile();
        profile.setConfigType("subscription");
        when(mapper.selectOne(any())).thenReturn(profile);
        var facade = new com.pip.studio.module.inspiration.service.application.SubscriptionDiscoveryFacade(
                null, null, null, null, null, null, service());
        profile.setConfigJson("{\"userSourceCreationEnabled\":false}");
        assertThat(facade.options().sourceCreationEnabled()).isFalse();
        assertThat(facade.options().opmlImportEnabled()).isFalse();
        assertThat(facade.options().htmlToRssEnabled()).isFalse();
        profile.setConfigJson("{\"userSourceCreationEnabled\":true,\"opmlImportEnabled\":false}");
        assertThat(facade.options().sourceCreationEnabled()).isTrue();
        assertThat(facade.options().opmlImportEnabled()).isFalse();
        assertThat(facade.options().htmlToRssEnabled()).isTrue();
    }

    @Test
    void listsOnlyCurrentGlobalPoliciesAndSuppliesRealDefaults() {
        when(mapper.selectList(any())).thenAnswer(invocation -> {
            LambdaQueryWrapper<?> query = invocation.getArgument(0);
            assertThat(query.getSqlSegment()).contains("f_scope_type", "f_scope_key", "f_status");
            assertThat(query.getParamNameValuePairs().values()).contains("global", "published");
            return List.of(profile());
        });
        var profiles = service().listProfiles();
        assertThat(profiles).hasSize(9);
        assertThat(profiles).extracting("configType").containsExactlyElementsOf(InspirationConfigPolicy.TYPES);
        assertThat(profiles.get(0).getProfileId()).isZero();
        assertThat(profiles.get(4).getProfileId()).isEqualTo(42L);
        assertThat(service().currentAdminBatchPolicy().maxConcurrency()).isEqualTo(4);
    }

    @Test
    void savesDirectlyAndPreservesImmutableHistoryAndUneditedAlgorithmEvidence() {
        var previous = profile();
        when(mapper.selectOne(any())).thenReturn(previous);
        when(mapper.insert(any(TbInspirationConfigProfile.class))).thenAnswer(invocation -> {
            ((TbInspirationConfigProfile) invocation.getArgument(0)).setId(43L);
            return 1;
        });
        var form = form("heat", 42L);
        ((ObjectNode) form.getValues()).put("recalculationBatchSize", 1000);
        var result = service().saveCurrent(form, 9L);
        assertThat(result.getProfileId()).isEqualTo(43L);
        assertThat(result.getStatus()).isEqualTo("published");
        assertThat(result.getConfigJson()).contains("\"heatVersion\":\"heat-v8\"", "\"recalculationBatchSize\":1000");
        assertThat(previous.getConfigJson()).isEqualTo("{\"heatVersion\":\"heat-v8\"}");
        assertThat(previous.getStatus()).isEqualTo("published");
        var captured = ArgumentCaptor.forClass(TbInspirationConfigProfile.class);
        var order = inOrder(mapper, audit);
        order.verify(mapper).lockGlobalPolicy("heat");
        order.verify(mapper).selectOne(any());
        order.verify(mapper).update(isNull(), any());
        order.verify(mapper).insert(captured.capture());
        order.verify(audit).recordSystemAction(eq(9L), eq("inspiration_config"), eq(43L),
                eq("inspiration.config.save"), eq("current"), eq("current"), eq("succeeded"), eq("200"),
                argThat(summary -> summary.toString().contains("\"recalculationBatchSize\":500")
                        && summary.toString().contains("\"recalculationBatchSize\":1000")));
        assertThat(captured.getValue().getPreviousConfigId()).isEqualTo(42L);
        assertThat(captured.getValue().getChangeReason()).isEmpty();
        assertThat(captured.getValue().getScopeKey()).isEqualTo("global");
        assertThat(captured.getValue().getPublishedTime().toInstant(ZoneOffset.UTC)).isEqualTo(clock.instant());
    }

    @Test
    void firstSaveAlsoRequiresCurrentTokenAndUsesTheSameLock() {
        when(mapper.selectOne(any())).thenReturn(null);
        service().saveCurrent(form("subscription", 0L), 9L);
        verify(mapper).lockGlobalPolicy("subscription");
        verify(mapper).insert(any(TbInspirationConfigProfile.class));
    }

    @Test
    void concurrentReplacementCannotOverwriteAnotherAdministratorsSave() {
        when(mapper.selectOne(any())).thenReturn(profile());
        assertThatThrownBy(() -> service().saveCurrent(form("heat", 0L), 9L))
                .isInstanceOf(BusinessException.class).hasMessageContaining("其他管理员");
        verify(mapper, never()).update(isNull(), any());
        verify(mapper, never()).insert(any(TbInspirationConfigProfile.class));
        verifyNoInteractions(audit);
    }

    @Test
    void rejectsInvalidTrustBoundaryBeforeAcquiringLock() {
        assertThatThrownBy(() -> service().saveCurrent(form("heat", 0L), null))
                .isInstanceOf(BusinessException.class);
        var blank = form("heat", 0L);
        blank.setExpectedProfileId(null);
        assertThatThrownBy(() -> service().saveCurrent(blank, 9L)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> InspirationConfigPolicy.fields(null)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> InspirationConfigPolicy.validate("unknown", JsonPayloads.objectNode()))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service().saveCurrent(form("quality", 0L), 9L))
                .isInstanceOf(BusinessException.class);
        for (String json : List.of("{}", "[]", "{\"recalculationBatchSize\":\"500\"}",
                "{\"recalculationBatchSize\":null}", "{\"recalculationBatchSize\":0}",
                "{\"recalculationBatchSize\":500,\"extra\":true}")) {
            var invalid = form("heat", 0L);
            invalid.setValues(JsonPayloads.parseJson(json));
            assertThatThrownBy(() -> service().saveCurrent(invalid, 9L)).isInstanceOf(BusinessException.class);
        }
        verifyNoInteractions(mapper, audit);
    }

    @Test
    void validatesRetrySequenceAndCrossFieldLimitsAndNormalizesLegacyValues() {
        for (String type : InspirationConfigPolicy.TYPES) {
            assertThat(InspirationConfigPolicy.fields(type)).allSatisfy(field ->
                    assertThat(field.description()).isNotBlank());
            if (!InspirationConfigPolicy.fields(type).isEmpty()) {
                assertThatCode(() -> InspirationConfigPolicy.validate(type, InspirationConfigPolicy.effective(type, null)))
                        .doesNotThrowAnyException();
            }
        }
        var collection = InspirationConfigPolicy.effective("collection", null);
        InspirationConfigPolicy.put(collection, "channelRecovery.retryDelaysSeconds", JsonPayloads.parseJson("[300,60]"));
        var invalidRetries = collection;
        assertThatThrownBy(() -> InspirationConfigPolicy.validate("collection", invalidRetries))
                .isInstanceOf(BusinessException.class);
        collection = InspirationConfigPolicy.effective("collection", collection);
        InspirationConfigPolicy.put(collection, "adminBatchGovernance.maxTargets", JsonPayloads.toJsonNode(1));
        var inconsistent = collection;
        assertThatThrownBy(() -> InspirationConfigPolicy.validate("collection", inconsistent))
                .isInstanceOf(BusinessException.class);
        var normalized = InspirationConfigPolicy.effective("collection", collection);
        assertThat(InspirationConfigPolicy.at(normalized, "adminBatchGovernance.chunkSize").asInt()).isEqualTo(1);
        var reading = InspirationConfigPolicy.effective("reading", null).put("articlePreviewHourLimit", 1);
        assertThatThrownBy(() -> InspirationConfigPolicy.validate("reading", reading))
                .isInstanceOf(BusinessException.class);
        var retention = InspirationConfigPolicy.effective("retention", null).put("rawObservationDays", 30);
        assertThatThrownBy(() -> InspirationConfigPolicy.validate("retention", retention))
                .isInstanceOf(BusinessException.class);
    }

    private InspirationNewsConfigService service() {
        return new InspirationNewsConfigService(mapper, audit, clock);
    }

    private InspirationAdminConfigSaveForm form(String type, long expected) {
        var form = new InspirationAdminConfigSaveForm();
        form.setConfigType(type);
        form.setExpectedProfileId(expected);
        form.setValues(InspirationConfigPolicy.effective(type, null));
        return form;
    }

    private TbInspirationConfigProfile profile() {
        var profile = new TbInspirationConfigProfile();
        profile.setId(42L);
        profile.setConfigType("heat");
        profile.setConfigVersion("heat-v8");
        profile.setScopeType("global");
        profile.setScopeKey("global");
        profile.setStatus("published");
        profile.setConfigJson("{\"heatVersion\":\"heat-v8\"}");
        return profile;
    }
}
