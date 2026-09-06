package com.pip.studio.module.inspiration.service.admin;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.inspiration.entity.TbInspirationIndustry;
import com.pip.studio.module.inspiration.mapper.TbInspirationConfigProfileMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationIndustryMapper;
import com.pip.studio.module.inspiration.model.form.admin.InspirationAdminIndustryPreviewForm;
import com.pip.studio.module.inspiration.model.form.admin.InspirationAdminIndustrySaveForm;
import com.pip.studio.module.inspiration.service.hotspot.HotspotTextClassifier;
import com.pip.studio.module.inspiration.service.ops.HotspotCacheService;
import com.pip.studio.module.inspiration.service.ops.InspirationConfigPolicy;
import com.pip.studio.module.inspiration.service.ops.InspirationNewsConfigService;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class InspirationAdminIndustryServiceTest {
    @Mock TbInspirationIndustryMapper mapper;
    @Mock TbInspirationConfigProfileMapper configMapper;
    @Mock InspirationNewsConfigService config;
    @Mock AuditLogService audit;
    @Mock HotspotCacheService cache;

    @BeforeAll
    static void metadata() {
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""), TbInspirationIndustry.class);
    }

    @Test
    void editUsesExistingIdentityNormalizesWordsAndKeepsAuditWithoutAReason() {
        var current = industry();
        when(mapper.selectById(1L)).thenReturn(current);
        when(mapper.updateById(any(TbInspirationIndustry.class))).thenReturn(1);
        var form = form();
        form.setKeywords(List.of(" NewWord ", "newword"));
        var result = service().save(form, 9L);
        assertThat(result.keywords()).containsExactly("newword");
        assertThat(current.getIndustryKey()).isEqualTo("custom");
        assertThat(current.getOperatorUserId()).isEqualTo(9L);
        verify(configMapper).lockGlobalPolicy("industry_dictionary");
        verify(audit).recordSystemAction(eq(9L), eq("inspiration_industry"), eq(1L), eq("inspiration.industry.save"),
                eq("current"), eq("current"), eq("succeeded"), eq("200"),
                argThat(value -> value.toString().contains("before") && !value.has("changeReason")));
        verify(cache).invalidateHotspotViewCaches();
    }

    @Test
    void staleEditsSourceScopeAndFallbackDisableAreRejected() {
        var row = industry();
        when(mapper.selectById(1L)).thenReturn(row);
        var form = form();
        form.setExpectedVersion(0L);
        assertThatThrownBy(() -> service().save(form, 9L)).isInstanceOf(BusinessException.class).hasMessageContaining("其他管理员");
        row.setClassificationScope("source");
        assertThatThrownBy(() -> service().save(form(), 9L)).isInstanceOf(BusinessException.class);
        row.setClassificationScope("content");
        row.setIndustryKey("other");
        var disabled = form();
        disabled.setEnabled(false);
        assertThatThrownBy(() -> service().save(disabled, 9L)).hasMessageContaining("不能停用");
        verify(mapper, never()).updateById(any(TbInspirationIndustry.class));
        verifyNoInteractions(audit, cache);
    }

    @Test
    void previewUsesUnsavedDraftWithCurrentThresholdAndNeverWrites() {
        var row = industry();
        when(mapper.selectList(any())).thenReturn(List.of(row));
        var policy = InspirationConfigPolicy.effective("industry", null);
        when(config.effectiveConfig("industry")).thenReturn(policy);
        var form = new InspirationAdminIndustryPreviewForm();
        form.setTitle("NewWord update");
        form.setDraft(form());
        var result = service().preview(form);
        assertThat(result.selectedIndustry()).isEqualTo("新行业");
        assertThat(result.matches().getFirst().keywords()).containsExactly("newword");
        policy.put("autoClassificationEnabled", false);
        assertThat(service().preview(form).selectedIndustry()).isEmpty();
        policy.put("autoClassificationEnabled", true);
        policy.put("minimumAutoConfidencePercent", 100);
        assertThat(service().preview(form).selectedIndustry()).isEmpty();
        verify(mapper, never()).insert(any(TbInspirationIndustry.class));
        verify(mapper, never()).updateById(any(TbInspirationIndustry.class));
        verifyNoInteractions(audit, cache, configMapper);
    }

    @Test
    void conflictingWordsAreRejectedAndTheFormHasBoundedInput() {
        var form = form();
        form.setIndustryId(null);
        form.setExcludedKeywords(List.of("NEWWORD"));
        assertThatThrownBy(() -> service().save(form, 9L)).hasMessageContaining("不能相同");
        form.setExcludedKeywords(List.of());
        form.setAmbiguousKeywords(List.of("missing"));
        assertThatThrownBy(() -> service().save(form, 9L)).hasMessageContaining("必须先包含");
        form.setName(" ");
        try (var factory = jakarta.validation.Validation.buildDefaultValidatorFactory()) {
            assertThat(factory.getValidator().validate(form)).isNotEmpty();
        }
        verify(mapper, never()).insert(any(TbInspirationIndustry.class));
    }

    private InspirationAdminIndustryService service() {
        return new InspirationAdminIndustryService(mapper, configMapper, config, new HotspotTextClassifier(), audit, cache);
    }

    private TbInspirationIndustry industry() {
        var row = new TbInspirationIndustry();
        row.setId(1L);
        row.setVersion(2L);
        row.setClassificationScope("content");
        row.setIndustryKey("custom");
        row.setIndustryName("原行业");
        row.setLifecycleStatus("active");
        row.setKeywordJson("[\"oldword\"]");
        return row;
    }

    private InspirationAdminIndustrySaveForm form() {
        var form = new InspirationAdminIndustrySaveForm();
        form.setIndustryId(1L);
        form.setExpectedVersion(2L);
        form.setName("新行业");
        form.setEnabled(true);
        form.setVisible(true);
        form.setSortOrder(1);
        form.setMatchPriority(100);
        form.setKeywords(List.of("newword"));
        return form;
    }
}
