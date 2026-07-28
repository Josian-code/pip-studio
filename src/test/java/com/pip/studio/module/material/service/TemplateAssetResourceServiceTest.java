package com.pip.studio.module.material.service;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class TemplateAssetResourceServiceTest {

    @TempDir
    private Path projectRoot;

    private String previousUserDir;

    @BeforeEach
    void setUp() {
        previousUserDir = System.getProperty("user.dir");
        System.setProperty("user.dir", projectRoot.toString());
    }

    @AfterEach
    void tearDown() {
        System.setProperty("user.dir", previousUserDir);
    }

    @Test
    void readsThemeTemplateMarkdownAndLearnedSnapshotResources() throws Exception {
        Path resources = projectRoot.resolve("src/main/resources");
        Path themes = resources.resolve(TemplateAssetResourceService.THEME_ROOT);
        Path htmlTemplates = resources.resolve(TemplateAssetResourceService.HTML_TEMPLATE_ROOT);
        Path learnedTemplates = resources.resolve(TemplateAssetResourceService.TEMPLATE_ASSET_ROOT).resolve("learned_templates");
        Files.createDirectories(themes);
        Files.createDirectories(htmlTemplates.resolve("category"));
        Files.createDirectories(learnedTemplates);
        Files.writeString(themes.resolve("clean.yaml"), "base_css: \"body { color: #111; }\"\n");
        Files.writeString(htmlTemplates.resolve("category/template.html"), "<article>HTML 模板</article>");
        Files.writeString(htmlTemplates.resolve("category/template.md"), "# Markdown 模板");
        Files.writeString(learnedTemplates.resolve("learned-one.html"), "<article>学习模板</article>");

        TemplateAssetResourceService service = new TemplateAssetResourceService();

        assertThat(service.themeConfig("clean").baseCssValue()).contains("#111");
        assertThat(service.htmlTemplate("category/template.html")).contains("HTML 模板");
        assertThat(service.markdownTemplate("category/template.md")).contains("Markdown 模板");
        assertThat(service.learnedTemplateSnapshot("learned-one")).contains("学习模板");
    }

    @Test
    void rejectsTemplatePathTraversalOutsideTemplateRoot() throws Exception {
        Path resources = projectRoot.resolve("src/main/resources");
        Path htmlTemplates = resources.resolve(TemplateAssetResourceService.HTML_TEMPLATE_ROOT);
        Files.createDirectories(htmlTemplates);
        Files.writeString(resources.resolve("secret.html"), "secret");

        TemplateAssetResourceService service = new TemplateAssetResourceService();

        assertThat(service.templateFile("../../secret.html")).isNull();
        assertThat(service.htmlTemplate("../../secret.html")).isBlank();
    }

    @Test
    void rejectsTemplateAssetTraversalAndAbsolutePath() throws Exception {
        Path resources = projectRoot.resolve("src/main/resources");
        Path templateAssets = resources.resolve(TemplateAssetResourceService.TEMPLATE_ASSET_ROOT);
        Files.createDirectories(templateAssets.resolve("style_packs"));
        Files.writeString(templateAssets.resolve("style_packs/pack.json"), "{\"ok\":true}");
        Files.writeString(resources.resolve("secret.json"), "{\"secret\":true}");

        TemplateAssetResourceService service = new TemplateAssetResourceService();

        assertThat(service.templateAssetText("style_packs/pack.json")).contains("\"ok\":true");
        assertThat(service.templateAssetFile("../secret.json")).isNull();
        assertThat(service.templateAssetText("../secret.json")).isBlank();
        assertThat(service.templateAssetFile(resources.resolve("secret.json").toString())).isNull();
    }

    @Test
    void ignoresNonObjectThemeYaml() throws Exception {
        Path themes = projectRoot.resolve("src/main/resources").resolve(TemplateAssetResourceService.THEME_ROOT);
        Files.createDirectories(themes);
        Files.writeString(themes.resolve("list.yaml"), "- not-a-theme-object\n");

        TemplateAssetResourceService service = new TemplateAssetResourceService();

        assertThat(service.themeConfig("list").presentValue()).isFalse();
        assertThat(service.themeConfig("list").baseCssValue()).isBlank();
    }
}
