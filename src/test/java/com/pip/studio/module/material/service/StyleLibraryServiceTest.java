package com.pip.studio.module.material.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.pip.studio.module.material.entity.TbStyleLibrary;
import com.pip.studio.module.material.mapper.TbStyleLibraryMapper;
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
class StyleLibraryServiceTest {

    @BeforeAll
    static void initMybatisPlusTableInfo() {
        if (TableInfoHelper.getTableInfo(TbStyleLibrary.class) == null) {
            TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new Configuration(), ""), TbStyleLibrary.class);
        }
    }

    @Mock
    private TbStyleLibraryMapper styleLibraryMapper;

    @Test
    void listStylesFiltersByWorkspaceAndOptionalAccount() {
        when(styleLibraryMapper.selectList(any())).thenReturn(List.of());

        service().listStyles(100L, 200L);

        ArgumentCaptor<LambdaQueryWrapper> queryCaptor = ArgumentCaptor.forClass(LambdaQueryWrapper.class);
        verify(styleLibraryMapper).selectList(queryCaptor.capture());
        assertThat(queryCaptor.getValue().getCustomSqlSegment())
                .contains("f_workspace_id")
                .contains("f_account_id")
                .doesNotContain("f_owner_user_id");
    }

    @Test
    void addStyleLinkPersistsWorkspaceAndOperator() {
        when(styleLibraryMapper.selectOne(any())).thenReturn(null);

        service().addStyleLink(100L, 77L, 200L, "参考风格", "https://example.com/style", "link-theme", "ready", "ok", "body{color:#111;}", "<article>骨架</article>");

        ArgumentCaptor<TbStyleLibrary> rowCaptor = ArgumentCaptor.forClass(TbStyleLibrary.class);
        verify(styleLibraryMapper).insert(rowCaptor.capture());
        TbStyleLibrary row = rowCaptor.getValue();
        assertThat(row.getWorkspaceId()).isEqualTo(100L);
        assertThat(row.getOwnerUserId()).isEqualTo(77L);
        assertThat(row.getAccountId()).isEqualTo(200L);
        assertThat(row.getName()).isEqualTo("参考风格");
        assertThat(row.getSourceType()).isEqualTo("link");
        assertThat(row.getSourceValue()).isEqualTo("https://example.com/style");
        assertThat(row.getThemeKey()).isEqualTo("link-theme");
        assertThat(row.getStatus()).isEqualTo("ready");
        assertThat(row.getThemeCss()).isEqualTo("body{color:#111;}");
        assertThat(row.getSnapshotHtml()).isEqualTo("<article>骨架</article>");
    }

    @Test
    void findActiveThemeReturnsLearningAssets() {
        TbStyleLibrary row = new TbStyleLibrary();
        row.setId(10L);
        row.setWorkspaceId(100L);
        row.setName("参考风格");
        row.setSourceType("link");
        row.setSourceValue("https://example.com/style");
        row.setThemeKey("link-theme");
        row.setStatus("ready");
        row.setNotes("ok");
        row.setThemeCss("body{color:#111;}");
        row.setSnapshotHtml("<article>骨架</article>");
        when(styleLibraryMapper.selectOne(any())).thenReturn(row);

        var result = service().findActiveTheme(100L, "link-theme");

        assertThat(result).isNotNull();
        assertThat(result.getThemeKey()).isEqualTo("link-theme");
        assertThat(result.getThemeCss()).isEqualTo("body{color:#111;}");
        assertThat(result.getSnapshotHtml()).isEqualTo("<article>骨架</article>");
        ArgumentCaptor<LambdaQueryWrapper> queryCaptor = ArgumentCaptor.forClass(LambdaQueryWrapper.class);
        verify(styleLibraryMapper).selectOne(queryCaptor.capture());
        assertThat(queryCaptor.getValue().getCustomSqlSegment())
                .contains("f_workspace_id")
                .contains("f_theme_key");
    }

    private StyleLibraryService service() {
        return new StyleLibraryService(styleLibraryMapper);
    }
}
