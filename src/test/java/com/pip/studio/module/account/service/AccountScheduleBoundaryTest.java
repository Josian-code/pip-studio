package com.pip.studio.module.account.service;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 账号模块边界测试，防止旧账号热点/定时草稿链路回流。
 */
class AccountScheduleBoundaryTest {

    @Test
    void accountModuleDoesNotKeepLegacyHotspotDraftScheduleArtifacts() throws Exception {
        List<Path> files = List.of(
                Path.of("sql/account/01_schema.sql"),
                Path.of("sql/system/99_schema_checks.sql"),
                Path.of("src/main/java/com/pip/studio/module/account/service/PlatformAccountService.java"),
                Path.of("src/main/java/com/pip/studio/module/workspace/service/WorkspaceSettingsService.java"),
                Path.of("src/main/java/com/pip/studio/module/workspace/model/vo/SettingsPayloadVO.java")
        );

        for (Path file : files) {
            assertThat(Files.readString(file))
                    .as(file.toString())
                    .doesNotContain("tb_account_schedule")
                    .doesNotContain("PlatformAccountSchedule")
                    .doesNotContain("selectedAccountSchedules")
                    .doesNotContain("selectedAccountStickerSchedules")
                    .doesNotContain("articleSchedules")
                    .doesNotContain("stickerSchedules")
                    .doesNotContain("lastPickedHotspotTitle")
                    .doesNotContain("last_picked_hotspot")
                    .doesNotContain("daily_content_to_draft")
                    .doesNotContain("daily_sticker_post_draft");
        }

        assertThat(Path.of("src/main/java/com/pip/studio/module/account/entity/TbAccountSchedule.java"))
                .doesNotExist();
        assertThat(Path.of("src/main/java/com/pip/studio/module/account/mapper/TbAccountScheduleMapper.java"))
                .doesNotExist();
        assertThat(Path.of("src/main/java/com/pip/studio/module/account/service/AccountScheduleReferenceService.java"))
                .doesNotExist();
        assertThat(Path.of("src/main/java/com/pip/studio/module/account/model/form/PlatformAccountScheduleForm.java"))
                .doesNotExist();
        assertThat(Path.of("src/main/java/com/pip/studio/module/account/model/dto/PlatformAccountScheduleDTO.java"))
                .doesNotExist();
        assertThat(Path.of("src/main/java/com/pip/studio/module/account/model/vo/PlatformAccountScheduleVO.java"))
                .doesNotExist();
        assertThat(Path.of("src/main/java/com/pip/studio/module/workspace/model/vo/SettingsScheduleVO.java"))
                .doesNotExist();
    }
}
