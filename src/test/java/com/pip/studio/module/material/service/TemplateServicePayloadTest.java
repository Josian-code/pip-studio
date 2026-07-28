package com.pip.studio.module.material.service;

import com.pip.studio.module.material.model.dto.TemplateLibrarySnapshot;
import com.pip.studio.module.material.model.vo.TemplateImportResultVO;
import com.pip.studio.module.material.model.vo.TemplateLibraryVO;
import com.pip.studio.module.user.model.dto.UserRefDTO;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class TemplateServicePayloadTest {

    @Test
    void templateLibraryReturnsTypedLowerCamelVo() {
        TestTemplateService service = new TestTemplateService();
        service.libraryPayload = libraryPayload();

        TemplateLibraryVO result = service.templateLibrary(user());

        assertThat(result.getOk()).isTrue();
        assertThat(result.getSession().getUser().getId()).isEqualTo(100L);
        assertThat(result.getSession().getUser().getName()).isEqualTo("运营同学");
        assertThat(result.getAccount().getName()).isEqualTo("公众号账号");
        assertThat(result.getStats().getArticleTemplateCount()).isEqualTo(3);
        assertThat(result.getStats().getTemplateAssetPackCount()).isEqualTo(5);
        assertThat(result.getBuiltInThemes()).hasSize(1);
        assertThat(result.getBuiltInThemes().getFirst().getThemeKey()).isEqualTo("clean");
        assertThat(result.getLearnedStyles().getFirst().getPreviewKind()).isEqualTo("learned_theme");
        assertThat(result.getArticleTemplates().getCategories().getFirst().getName()).isEqualTo("增长");
        assertThat(result.getArticleTemplates().getItems().getFirst().getPreviewKey()).isEqualTo("tpl_001");
        assertThat(result.getAssetRegistry().getComponentCount()).isEqualTo(12);
        assertThat(result.getAssetRegistry().getStylePackCount()).isEqualTo(5);

        TemplateLibrarySnapshot snapshot = service.templateLibrarySnapshot(user());
        assertThat(snapshot.getSystemTemplates().isArray()).isTrue();
        assertThat(snapshot.getSystemTemplates().size()).isEqualTo(2);
        assertThat(snapshot.getSystemTemplates().get(0).get("preview_kind").asText()).isEqualTo("system_theme");
        assertThat(snapshot.getSystemTemplates().get(1).get("preview_kind").asText()).isEqualTo("html_template");
        assertThat(snapshot.getLearnedTemplates().isArray()).isTrue();
        assertThat(snapshot.getLearnedTemplates().size()).isEqualTo(1);
        assertThat(snapshot.getLearnedTemplates().get(0).get("preview_kind").asText()).isEqualTo("learned_theme");
    }

    @Test
    void importTemplateFileReturnsTypedResultWithJsonNodes() {
        TestTemplateService service = new TestTemplateService();
        service.importPayload = new TemplatePayloadObject();
        service.importPayload.put("ok", true);
        service.importPayload.put("message", "导入完成");
        service.importPayload.put("library", libraryPayload());
        service.importPayload.put("manifest", new TemplatePayloadObject().put("template_id", "tpl_001"));
        service.importPayload.put("pack", new TemplatePayloadObject().put("id", "pack_001"));
        service.importPayload.put("packs", new TemplatePayloadArray().add(new TemplatePayloadObject().put("id", "pack_001")));

        TemplateImportResultVO result = service.importTemplateFile(user(), null);

        assertThat(result.getOk()).isTrue();
        assertThat(result.getMessage()).isEqualTo("导入完成");
        assertThat(result.getLibrary().getStats().getArticleTemplateCount()).isEqualTo(3);
        assertThat(result.getManifest().get("template_id").asText()).isEqualTo("tpl_001");
        assertThat(result.getPack().get("id").asText()).isEqualTo("pack_001");
        assertThat(result.getPacks().get(0).get("id").asText()).isEqualTo("pack_001");
    }

    private static UserRefDTO user() {
        return new UserRefDTO(100L, "运营同学", "admin", true);
    }

    private static TemplatePayloadObject libraryPayload() {
        TemplatePayloadObject sessionUser = new TemplatePayloadObject()
                .put("id", 100L)
                .put("name", "运营同学")
                .put("role", "admin");
        TemplatePayloadObject session = new TemplatePayloadObject().put("user", sessionUser);
        TemplatePayloadObject account = new TemplatePayloadObject()
                .put("id", 200L)
                .put("name", "公众号账号");
        TemplatePayloadObject stats = new TemplatePayloadObject()
                .put("article_template_count", 3)
                .put("article_template_category_count", 1)
                .put("built_in_theme_count", 1)
                .put("learned_style_count", 1)
                .put("template_asset_pack_count", 5)
                .put("template_asset_component_count", 12);
        TemplatePayloadObject builtInTheme = new TemplatePayloadObject()
                .put("id", "theme-clean")
                .put("name", "专业清爽")
                .put("theme_key", "clean")
                .put("preview_kind", "system_theme")
                .put("preview_key", "clean");
        TemplatePayloadObject learnedStyle = new TemplatePayloadObject()
                .put("id", "style-1")
                .put("name", "用户风格")
                .put("preview_kind", "learned_theme")
                .put("preview_key", "learned-1");
        TemplatePayloadObject category = new TemplatePayloadObject()
                .put("name", "增长")
                .put("count", 1);
        TemplatePayloadObject template = new TemplatePayloadObject()
                .put("id", "tpl_001")
                .put("name", "增长模板")
                .put("label", "增长模板")
                .put("source_value", "templates/growth.html")
                .put("preview_kind", "html_template")
                .put("preview_key", "tpl_001");
        TemplatePayloadObject articleTemplates = new TemplatePayloadObject()
                .put("available", true)
                .put("categories", new TemplatePayloadArray().add(category))
                .put("items", new TemplatePayloadArray().add(template));
        TemplatePayloadObject assetRegistry = new TemplatePayloadObject()
                .put("component_count", 12)
                .put("style_pack_count", 5);
        return new TemplatePayloadObject()
                .put("ok", true)
                .put("session", session)
                .put("account", account)
                .put("stats", stats)
                .put("built_in_themes", new TemplatePayloadArray().add(builtInTheme))
                .put("learned_styles", new TemplatePayloadArray().add(learnedStyle))
                .put("article_templates", articleTemplates)
                .put("asset_registry", assetRegistry);
    }

    private static final class TestTemplateService extends TemplateService {
        private TemplatePayloadObject libraryPayload;
        private TemplatePayloadObject importPayload;

        private TestTemplateService() {
            super(null, null, null, null, null, null, null, null, null);
        }

        @Override
        TemplatePayloadObject templateLibraryPayload(UserRefDTO user) {
            return libraryPayload;
        }

        @Override
        TemplatePayloadObject importTemplateFilePayload(UserRefDTO user, com.pip.studio.module.material.model.form.TemplateImportFileForm form) {
            return importPayload;
        }
    }
}
