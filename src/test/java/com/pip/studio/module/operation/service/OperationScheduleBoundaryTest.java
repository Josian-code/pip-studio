package com.pip.studio.module.operation.service;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Operation 日历边界测试，防止旧账号热点/定时生成草稿语义回流。
 */
class OperationScheduleBoundaryTest {

    @Test
    void operationCalendarDoesNotKeepLegacyScheduledDraftNaming() throws Exception {
        List<Path> files = List.of(
                Path.of("src/main/java/com/pip/studio/module/operation/service/OperationPlanningService.java"),
                Path.of("src/test/java/com/pip/studio/module/operation/service/OperationPlanningApplicationServiceTest.java")
        );
        List<String> forbiddenTokens = List.of(
                "scheduled_content_" + "to_draft",
                "daily_content_" + "to_draft",
                "daily_sticker_post_" + "draft",
                "定时热点文章",
                "定时公众号贴图"
        );

        for (Path file : files) {
            String content = Files.readString(file);
            for (String token : forbiddenTokens) {
                assertThat(content)
                        .as(file + " should not contain " + token)
                        .doesNotContain(token);
            }
        }
    }
}
