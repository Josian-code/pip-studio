package com.pip.studio.module.material.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.pip.studio.module.material.entity.TbTemplateAsset;
import com.pip.studio.module.material.mapper.TbTemplateAssetMapper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TemplateAssetServiceTest {

    @BeforeAll
    static void initMybatisPlusTableInfo() {
        if (TableInfoHelper.getTableInfo(TbTemplateAsset.class) == null) {
            TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new Configuration(), ""), TbTemplateAsset.class);
        }
    }

    @Mock
    private TbTemplateAssetMapper templateAssetMapper;

    @Test
    void saveImportedSourcePersistsWorkspaceTemplateFact() {
        when(templateAssetMapper.selectOne(any())).thenReturn(null);

        var result = service().saveImportedSource(
                100L,
                77L,
                200L,
                "增长模板",
                "用户上传",
                "uploaded_template",
                "growth.html",
                "html",
                "<article><h1>增长模板</h1></article>"
        );

        ArgumentCaptor<LambdaQueryWrapper> queryCaptor = ArgumentCaptor.forClass(LambdaQueryWrapper.class);
        verify(templateAssetMapper).selectOne(queryCaptor.capture());
        assertThat(queryCaptor.getValue().getCustomSqlSegment())
                .contains("f_workspace_id")
                .contains("f_source_format")
                .contains("f_source_hash");

        ArgumentCaptor<TbTemplateAsset> rowCaptor = ArgumentCaptor.forClass(TbTemplateAsset.class);
        verify(templateAssetMapper).insert(rowCaptor.capture());
        TbTemplateAsset row = rowCaptor.getValue();
        assertThat(row.getWorkspaceId()).isEqualTo(100L);
        assertThat(row.getOwnerUserId()).isEqualTo(77L);
        assertThat(row.getAccountId()).isEqualTo(200L);
        assertThat(row.getTemplateName()).isEqualTo("增长模板");
        assertThat(row.getSourceType()).isEqualTo("uploaded_template");
        assertThat(row.getSourceValue()).isEqualTo("growth.html");
        assertThat(row.getSourceFormat()).isEqualTo("html");
        assertThat(row.getSourceContent()).isEqualTo("<article><h1>增长模板</h1></article>");
        assertThat(row.getTemplateId()).startsWith("tpl_");
        assertThat(result.getTemplateId()).isEqualTo(row.getTemplateId());
    }

    @Test
    void saveStylePackUpdatesWorkspaceScopedTemplateAsset() {
        TbTemplateAsset row = new TbTemplateAsset();
        row.setId(10L);
        row.setWorkspaceId(100L);
        row.setTemplateId("tpl_demo");
        when(templateAssetMapper.selectOne(any())).thenReturn(row);

        var result = service().saveStylePack(
                100L,
                "tpl_demo",
                "{\"template_meta\":{\"template_id\":\"tpl_demo\"}}",
                "{\"template_id\":\"tpl_demo\"}",
                "<article>preview</article>",
                "rules",
                "template-asset-engine-v1"
        );

        ArgumentCaptor<LambdaQueryWrapper> queryCaptor = ArgumentCaptor.forClass(LambdaQueryWrapper.class);
        verify(templateAssetMapper).selectOne(queryCaptor.capture());
        assertThat(queryCaptor.getValue().getCustomSqlSegment())
                .contains("f_workspace_id")
                .contains("f_template_id");

        ArgumentCaptor<TbTemplateAsset> rowCaptor = ArgumentCaptor.forClass(TbTemplateAsset.class);
        verify(templateAssetMapper).updateById(rowCaptor.capture());
        TbTemplateAsset updated = rowCaptor.getValue();
        assertThat(updated.getStatus()).isEqualTo("ready");
        assertThat(updated.getStylePackJson()).contains("template_meta");
        assertThat(updated.getSummaryJson()).contains("tpl_demo");
        assertThat(updated.getPreviewHtml()).isEqualTo("<article>preview</article>");
        assertThat(updated.getExtractionMode()).isEqualTo("rules");
        assertThat(updated.getEngineVersion()).isEqualTo("template-asset-engine-v1");
        assertThat(result.getStatus()).isEqualTo("ready");
    }

    @Test
    void findWorkspaceAssetFiltersByWorkspaceAndMatchesTemplateId() {
        TbTemplateAsset row = new TbTemplateAsset();
        row.setWorkspaceId(100L);
        row.setTemplateId("tpl_demo");
        row.setTemplateName("增长模板");
        row.setSourceValue("growth.html");
        when(templateAssetMapper.selectList(any())).thenReturn(List.of(row));

        var result = service().findWorkspaceAsset(100L, "tpl_demo");

        ArgumentCaptor<LambdaQueryWrapper> queryCaptor = ArgumentCaptor.forClass(LambdaQueryWrapper.class);
        verify(templateAssetMapper).selectList(queryCaptor.capture());
        assertThat(queryCaptor.getValue().getCustomSqlSegment()).contains("f_workspace_id");
        assertThat(result).isNotNull();
        assertThat(result.getTemplateId()).isEqualTo("tpl_demo");
    }

    private TemplateAssetService service() {
        return new TemplateAssetService(templateAssetMapper);
    }
}
