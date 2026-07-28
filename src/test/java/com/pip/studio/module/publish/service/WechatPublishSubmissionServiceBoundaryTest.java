package com.pip.studio.module.publish.service;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class WechatPublishSubmissionServiceBoundaryTest {

    @Test
    void wechatPublishSubmissionServiceDoesNotDependOnContentArticlePersistenceTypes() throws Exception {
        String source = Files.readString(Path.of("src/main/java/com/pip/studio/module/publish/service/WechatPublishSubmissionService.java"));

        assertThat(source)
                .doesNotContain("com.pip.studio.module.content.entity.")
                .doesNotContain("com.pip.studio.module.content.entity.TbArticle")
                .doesNotContain("com.pip.studio.module.content.mapper.TbArticleMapper")
                .doesNotContain("com.pip.studio.module.user.entity.")
                .doesNotContain("com.pip.studio.module.user.mapper.TbUserMapper")
                .doesNotContain("com.pip.studio.module.execution.mapper.TbJobMapper")
                .doesNotContain("com.pip.studio.module.execution.entity.")
                .doesNotContain("com.pip.studio.module.execution.entity.TbCommandRequest")
                .doesNotContain("com.pip.studio.module.execution.entity.TbJob")
                .doesNotContain("com.pip.studio.module.content.entity.TbContentItem")
                .doesNotContain("com.pip.studio.module.workspace.entity.TbWorkspace");
    }
}
