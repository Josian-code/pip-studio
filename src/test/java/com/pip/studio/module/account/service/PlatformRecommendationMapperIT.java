package com.pip.studio.module.account.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.pip.studio.PipStudioApplication;
import com.pip.studio.module.account.entity.TbPlatformAccount;
import com.pip.studio.module.account.entity.TbPlatformScene;
import com.pip.studio.module.account.entity.TbSocialPlatform;
import com.pip.studio.module.account.mapper.TbPlatformAccountMapper;
import com.pip.studio.module.account.mapper.TbPlatformSceneMapper;
import com.pip.studio.module.account.mapper.TbSocialPlatformMapper;
import com.pip.studio.module.publish.service.fixture.OwnerFlowEnvironment;
import com.pip.studio.module.user.entity.TbUser;
import com.pip.studio.module.user.mapper.TbUserMapper;
import com.pip.studio.module.user.model.form.UserRegisterForm;
import com.pip.studio.module.user.service.UserService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 显式隔离 PostgreSQL 读取资产，复用 OwnerFlow 环境，所有 fixture 随测试事务回滚。
 * 只写目录/场景/账号读取谓词；无规则指针、grant、授权或投递，不证明可发布资格。
 */
@Tag("ownerflow")
@ActiveProfiles({"test", "ownerflow"})
@ContextConfiguration(initializers = OwnerFlowEnvironment.class)
@SpringBootTest(classes = PipStudioApplication.class, webEnvironment = SpringBootTest.WebEnvironment.MOCK)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@Transactional
class PlatformRecommendationMapperIT {
    @Autowired private TbPlatformSceneMapper scenes;
    @Autowired private TbPlatformAccountMapper accountRows;
    @Autowired private TbSocialPlatformMapper platforms;
    @Autowired private PlatformAccountService accounts;
    @Autowired private UserService users;
    @Autowired private TbUserMapper userRows;
    @Autowired private WorkspaceService workspaces;

    @Test
    @Timeout(60)
    void contentTypeIsFilteredInPostgresBeforeCountAndPhysicalPaging() {
        String platform = key("paging");
        directory(platform);
        var imageIds = new ArrayList<Long>();
        for (int index = 0; index < 125; index++) {
            var row = scene(platform, String.format(java.util.Locale.ROOT, "%03d", index),
                    index % 2 == 0 ? "article" : "image");
            if (index % 2 != 0) imageIds.add(row.getId());
        }
        var first = scenes.selectFilteredPage(new Page<>(1, 50), platform, "image");
        var second = scenes.selectFilteredPage(new Page<>(2, 50), platform, "image");
        var repeated = scenes.selectFilteredPage(new Page<>(1, 50), platform, "image");
        assertThat(first.getTotal()).isEqualTo(62);
        assertThat(second.getTotal()).isEqualTo(62);
        assertThat(first.getRecords()).hasSize(50).allMatch(row -> "image".equals(row.getContentType()));
        assertThat(second.getRecords()).hasSize(12).allMatch(row -> "image".equals(row.getContentType()));
        var combined = new ArrayList<>(first.getRecords());
        combined.addAll(second.getRecords());
        assertThat(combined).extracting(TbPlatformScene::getId).containsExactlyElementsOf(imageIds);
        assertThat(repeated.getRecords()).extracting(TbPlatformScene::getId)
                .containsExactlyElementsOf(first.getRecords().stream().map(TbPlatformScene::getId).toList());
        assertThat(scenes.selectFilteredPage(new Page<>(3, 50), platform, "image").getRecords()).isEmpty();
        assertThat(scenes.selectFilteredPage(new Page<>(1, 50), platform, null).getTotal()).isEqualTo(125);
    }

    @Test
    @Timeout(60)
    void oneHundredAndOneRecallIsBoundedBeforeOwnerProfilesAndPreservesWorkspaceIsolation() {
        var context = registeredContext();
        var other = registeredContext();
        var original = new ArrayList<TbPlatformAccount>();
        for (int platformIndex = 0; platformIndex < 35; platformIndex++) {
            String platform = key("candidate");
            directory(platform);
            scene(platform, "image", "image");
            for (int accountIndex = 0; accountIndex < 3; accountIndex++) {
                original.add(account(context.getWorkspaceId(), platform));
            }
            account(other.getWorkspaceId(), platform);
        }
        var expected = original.stream().map(TbPlatformAccount::getId).sorted(Comparator.reverseOrder()).toList();
        var raw = accountRows.selectRecommendationCandidates(context.getWorkspaceId(), "image",
                List.of(), List.of(), List.of(), "", 101);
        assertThat(raw).hasSize(101);
        assertThat(raw).extracting(TbPlatformAccount::getId).containsExactlyElementsOf(expected.subList(0, 101));
        assertThat(raw).allMatch(row -> row.getWorkspaceId().equals(context.getWorkspaceId()));
        assertThat(raw.stream().collect(Collectors.groupingBy(TbPlatformAccount::getPlatformKey, Collectors.counting()))
                .values()).allMatch(count -> count <= 3);
        var truncated = accounts.recommendationCandidateBatch(context, "image", List.of(), List.of(), List.of());
        assertThat(truncated.truncated()).isTrue();
        assertThat(truncated.records()).hasSize(100);
        assertThat(truncated.records()).extracting(value -> value.id()).containsExactlyElementsOf(expected.subList(0, 100));
        // 画像匹配不依赖当前发布场景；仅有图片投放场景也可按账号画像创作文章。
        assertThat(accounts.recommendationCandidateBatch(context, "article", List.of(), List.of(), List.of()).records())
                .extracting(value -> value.id()).containsExactlyElementsOf(expected.subList(0, 100));
        // 只改变读取谓词；不构造任何授权/投递事实。
        assertThat(accountRows.update(null, Wrappers.<TbPlatformAccount>lambdaUpdate()
                .eq(TbPlatformAccount::getWorkspaceId, context.getWorkspaceId())
                .in(TbPlatformAccount::getId, expected.subList(100, 105))
                .set(TbPlatformAccount::getStatus, "disabled"))).isEqualTo(5);
        var complete = accounts.recommendationCandidateBatch(context, "image", List.of(), List.of(), List.of());
        assertThat(complete.truncated()).isFalse();
        assertThat(complete.records()).hasSize(100);
        assertThat(complete.records()).extracting(value -> value.id()).containsExactlyElementsOf(expected.subList(0, 100));
    }

    private WorkspaceRequestContext registeredContext() {
        var form = new UserRegisterForm();
        form.setName(key("mapper_user"));
        form.setPassword(cn.hutool.crypto.digest.DigestUtil.md5Hex(UUID.randomUUID().toString()));
        users.register(form);
        var user = userRows.selectOne(Wrappers.<TbUser>lambdaQuery().eq(TbUser::getName, form.getName()));
        return WorkspaceRequestContext.builder().workspaceId(workspaces.findDefaultWorkspaceShell(user.getId()).id())
                .operatorUserId(user.getId()).requestSource("test").build();
    }

    private void directory(String key) {
        var row = new TbSocialPlatform();
        row.setPlatformKey(key);
        row.setName("隔离读取目录");
        row.setStatus("active");
        row.setAllowAddAccount(false);
        row.setAllowPrepare(false);
        row.setAllowSubmit(false);
        assertThat(platforms.insert(row)).isEqualTo(1);
    }

    private TbPlatformScene scene(String platform, String suffix, String type) {
        var row = new TbPlatformScene();
        row.setPlatformKey(platform);
        row.setSceneKey(platform + "." + suffix);
        row.setName("隔离读取场景");
        row.setContentType(type);
        row.setPresentationSubtype("image".equals(type) ? "imageGallery" : "richArticle");
        row.setDeliveryMode("export");
        row.setDeliveryAction("export");
        row.setDisabled(false);
        row.setEmergencyDisabled(false);
        assertThat(scenes.insert(row)).isEqualTo(1);
        return row;
    }

    private TbPlatformAccount account(Long workspaceId, String platform) {
        var row = new TbPlatformAccount();
        row.setWorkspaceId(workspaceId);
        row.setPlatformKey(platform);
        row.setName("隔离读取账号");
        row.setStatus("active");
        row.setAuthStatus("unconfigured");
        row.setActive(false);
        assertThat(accountRows.insert(row)).isEqualTo(1);
        return row;
    }

    private String key(String purpose) {
        return "test_" + purpose + "_" + UUID.randomUUID().toString().replace("-", "");
    }
}
