package com.pip.studio.module.execution.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.extension.spring.MybatisSqlSessionFactoryBean;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.admin.service.SystemSettingService;
import com.pip.studio.module.execution.mapper.TaskFeedMapper;
import com.pip.studio.module.publish.mapper.TbPublishPlanTargetMapper;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceContextService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.mybatis.spring.SqlSessionTemplate;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.FileSystemResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** 只能指向本机一次性 pip_task_test。测试使用隔离 schema 和正式建表脚本，无模型及平台调用。 */
@EnabledIfEnvironmentVariable(named = "PIP_TASK_TEST_PORT", matches = "[0-9]{4,5}")
class TaskFeedPostgresTest {
    private final String schema = "task_" + UUID.randomUUID().toString().replace("-", "");
    private final SystemSettingService settings = mock(SystemSettingService.class);
    private JdbcTemplate db;
    private TaskFeedService feed;
    private TbPublishPlanTargetMapper targets;

    @BeforeEach
    void setup() throws Exception {
        var ds = new DriverManagerDataSource("jdbc:postgresql://localhost:" + System.getenv("PIP_TASK_TEST_PORT")
                + "/pip_task_test?currentSchema=" + schema, "postgres", System.getenv("PIP_TASK_TEST_PASSWORD"));
        db = new JdbcTemplate(ds);
        db.execute("CREATE SCHEMA " + schema);
        new ResourceDatabasePopulator(Stream.of("account","execution","content","billing","publish","material")
                .map(module -> new FileSystemResource("sql/" + module + "/01_schema.sql"))
                .toArray(FileSystemResource[]::new)).execute(ds);
        var config = new MybatisConfiguration();
        config.setMapUnderscoreToCamelCase(true);
        var factory = new MybatisSqlSessionFactoryBean();
        factory.setDataSource(ds);
        factory.setConfiguration(config);
        factory.setMapperLocations(Stream.of("TaskFeedMapper", "TbPublishPlanTargetMapper", "TbCreativeBriefVersionMapper",
                "TbMediaAssetMapper", "TbUsageRecordMapper").map(name -> new ClassPathResource("mapper/" + name + ".xml"))
                .toArray(ClassPathResource[]::new));
        var sql = new SqlSessionTemplate(java.util.Objects.requireNonNull(factory.getObject()));
        targets = sql.getMapper(TbPublishPlanTargetMapper.class);
        var contexts = mock(WorkspaceContextService.class);
        var ctx = WorkspaceRequestContext.builder().workspaceId(42L).operatorUserId(51L)
                .permissions(Arrays.stream(WorkspacePermissionEnum.values()).map(WorkspacePermissionEnum::getValue).toList()).build();
        when(contexts.resolveExecution(42L, 51L, "web", null, WorkspacePermissionEnum.EXECUTION_READ)).thenReturn(ctx);
        feed = new TaskFeedService(sql.getMapper(TaskFeedMapper.class), contexts, settings);
    }

    @AfterEach
    void cleanup() {
        if (db != null) db.execute("DROP SCHEMA IF EXISTS " + schema + " CASCADE");
    }

    @Test
    void countsAllOwnedGroupsBeforeLimitingAndKeepsPageCursor() {
        assertEquals(0, feed.overview(42L,51L,null).counts().all());
        db.execute("""
                INSERT INTO tb_job(f_id,f_workspace_id,f_user_id,f_status,f_type,f_create_time)
                SELECT v,42,51,'queued','content.article.generate',now() + v * interval '1 second' FROM generate_series(1,9) v;
                INSERT INTO tb_job(f_id,f_workspace_id,f_user_id,f_status,f_type) VALUES
                    (10,42,52,'running','content.image.generate'),(11,43,51,'running','content.article.generate'),
                    (12,42,51,'running','pipeline.quality_check'),(13,42,51,'canceled','content.image.generate'),
                    (14,42,51,'completed','content.article.generate');
                """);
        var initial = feed.overview(42L,51L,null);
        assertEquals(9,initial.counts().active());
        assertEquals(3,initial.active().size());
        assertEquals("1",initial.active().getFirst().jobId());
        assertEquals(11,initial.counts().all());
        assertEquals(1,initial.recent().size());
        assertTrue(initial.changes().isEmpty());
        assertThrows(BusinessException.class, () -> feed.group(42L,51L,10L));
        assertThrows(BusinessException.class, () -> feed.group(42L,51L,11L));
        var page = feed.page(42L,51L,"active","article",null,null,5);
        assertEquals("5",page.nextCursor());
        var next = feed.page(42L,51L,"active","article",null,5L,5);
        assertNull(next.nextCursor());
        assertEquals(4,next.tasks().size());
        db.update("UPDATE tb_job SET f_status='failed', f_update_time=now() WHERE f_id IN (1,2,3)");
        var update = feed.overview(42L,51L,initial.asOf());
        assertEquals(3,update.changes().size());
        assertEquals(3,update.counts().attention());
        assertEquals(2,update.attention().size());
        assertNotEquals(initial.revision(),update.revision());
        var failed = feed.group(42L,51L,1L);
        assertTrue(failed.actions().contains("dismiss"));
        assertThrows(BusinessException.class, () -> feed.dismiss(42L,51L,1L,"wrong"));
        assertTrue(feed.dismiss(42L,51L,1L,failed.version()));
        verify(settings).saveStringList("task.failures.dismissed:42:51",List.of("1:0"));
        when(settings.getStringList(anyString(),anyList())).thenReturn(List.of("1:0"));
        assertEquals("ended", feed.group(42L,51L,1L).bucket());
        db.update("UPDATE tb_job SET f_version=1 WHERE f_id=1");
        assertEquals("attention", feed.group(42L,51L,1L).bucket());
    }

    private void createImageRun() {
        db.execute("""
            INSERT INTO tb_command_request(f_id,f_workspace_id,f_operator_user_id,f_command_type,f_quota_reservation_id,f_request_json)
            VALUES (1,42,51,'content.creation.generate',71,'{"contentItemId":"2","briefVersionId":3,"inputHash":"abcd"}');
            INSERT INTO tb_content_item(f_id,f_workspace_id,f_title) VALUES (2,42,'夏日旅行 100%');
            INSERT INTO tb_creative_brief_version(f_id,f_workspace_id,f_brief_id,f_version_no,f_brief_head_version,
              f_request_id,f_request_hash,f_schema_version,f_content_type,f_input_hash,f_input_json,f_create_user_id)
              VALUES (3,42,4,1,1,'req','hash',1,'image','abcd',
              '{"imageSteps":[{"stepKey":"a","invocation":{"size":"512x512"},"quote":{"inputHash":"A"}},{"stepKey":"b","invocation":{"size":"512x512"},"quote":{"inputHash":"B"}},
              {"stepKey":"c","invocation":{"size":"512x512"},"quote":{"inputHash":"C"}}]}',51);
            INSERT INTO tb_job(f_id,f_workspace_id,f_user_id,f_command_id,f_type,f_status)
              VALUES (100,42,51,1,'content.image.generate','running');
            INSERT INTO tb_media_asset(f_id,f_workspace_id,f_asset_type,f_source_type,f_immutable,f_storage_kind,f_storage_key,
              f_width,f_height,f_checksum,f_content_type)
              VALUES(51,42,'image','generatedCreationImage',true,'object_storage','immutable-image/51.png',512,512,'asset51','image/png'),
                    (52,43,'image','generatedCreationImage',true,'object_storage','immutable-image/52.png',512,512,'asset52','image/png');
            INSERT INTO tb_usage_record(f_id,f_workspace_id,f_command_id,f_job_id,f_quota_reservation_id,f_step_key,
              f_input_hash,f_usage_type,f_status,f_meta_json) VALUES
              (31,42,1,100,71,'a','A','imageCall','settled','{"receipt":{"assetId":51,"assetChecksum":"asset51","inputHash":"A"}}'),
              (32,42,1,100,71,'b','B','imageCall','settled','{"receipt":{"assetId":52,"assetChecksum":"asset52","inputHash":"B"}}'),
              (33,42,1,100,71,'x','C','imageCall','settled','{"receipt":{"assetId":53,"inputHash":"C"}}');
            """);
    }

    @Test
    void settledImagesNeedAnAssetAndFrozenStepAndBillingCannotBeDismissed() {
        createImageRun();
        var task = feed.page(42L,51L,"active","image","100%",null,null).tasks().getFirst();
        assertEquals("已生成 1/3 张",task.stageLabel());
        assertEquals(List.of(1),task.progress().positions());
        assertEquals("2",task.locator().itemId());
        assertTrue(task.actions().contains("cancel"));
        var related = feed.overview(42L,51L,null).related();
        assertEquals("100", related.getFirst().jobId());
        assertEquals("2", related.getFirst().itemId());
        db.update("UPDATE tb_media_asset SET f_checksum='mismatch' WHERE f_id=51");
        assertEquals(0,feed.group(42L,51L,100L).progress().done());
        db.update("UPDATE tb_media_asset SET f_checksum='asset51',f_deleted=1 WHERE f_id=51");
        assertEquals(0,feed.group(42L,51L,100L).progress().done());
        db.update("UPDATE tb_media_asset SET f_deleted=0 WHERE f_id=51");
        db.update("UPDATE tb_job SET f_status='completed',f_output_json='{\"candidateBodyId\":123}' WHERE f_id=100");
        db.update("INSERT INTO tb_content_body(f_id,f_workspace_id,f_content_item_id,f_generation_job_id) VALUES (123,42,2,100)");
        var partial = feed.group(42L,51L,100L);
        assertEquals("partial",partial.resultStatus());
        assertEquals("123",partial.locator().candidateBodyId());
        db.update("UPDATE tb_usage_record SET f_status='unknown' WHERE f_id=32");
        var pending = feed.group(42L,51L,100L);
        assertEquals("费用待核对",pending.stageLabel());
        assertFalse(pending.actions().contains("dismiss"));
        assertThrows(BusinessException.class, () -> feed.dismiss(42L,51L,100L,pending.version()));
    }

    @Test
    void imageRetryCountsOnlyItsOwnStepAndKeepsRemainingPagesVisible() {
        createImageRun();
        db.execute("""
            UPDATE tb_job SET f_status='completed', f_output_json='{"candidateBodyId":123}' WHERE f_id=100;
            INSERT INTO tb_content_body(f_id,f_workspace_id,f_content_item_id,f_generation_job_id,f_media_manifest_json)
              VALUES (123,42,2,100,'[{"assetId":51}]');
            INSERT INTO tb_command_request(f_id,f_workspace_id,f_operator_user_id,f_command_type,f_quota_reservation_id,f_request_json)
              VALUES (7,42,51,'content.creation.generate',72,
                '{"contentItemId":"2","briefVersionId":3,"inputHash":"abcd","retryOfCommandId":"1","retryStepKey":"b"}');
            INSERT INTO tb_content_image_retry_claim(f_id,f_workspace_id,f_parent_command_id,f_child_command_id,
              f_original_step_key,f_create_user_id,f_update_user_id) VALUES (81,42,1,7,'b',51,51);
            INSERT INTO tb_job(f_id,f_workspace_id,f_user_id,f_command_id,f_type,f_status)
              VALUES (101,42,51,7,'content.image.generate','running');
            """);
        var active = feed.group(42L,51L,101L);
        assertEquals("1", active.locator().retryOfCommandId());
        assertEquals("已生成 0/1 张", active.stageLabel());
        assertEquals("attention",feed.group(42L,51L,100L).bucket());
        db.execute("""
            INSERT INTO tb_media_asset(f_id,f_workspace_id,f_asset_type,f_source_type,f_immutable,f_storage_kind,f_storage_key,
              f_width,f_height,f_checksum,f_content_type)
              VALUES (55,42,'image','generatedCreationImage',true,'object_storage','immutable-image/55.png',512,512,'asset55','image/png');
            INSERT INTO tb_usage_record(f_id,f_workspace_id,f_command_id,f_job_id,f_quota_reservation_id,f_step_key,
              f_input_hash,f_usage_type,f_status,f_meta_json)
              VALUES (34,42,7,101,72,'image.retry.7','B','imageCall','settled',
                '{"receipt":{"assetId":55,"assetChecksum":"asset55","inputHash":"B"}}');
            UPDATE tb_job SET f_status='completed', f_output_json='{"candidateBodyId":124}' WHERE f_id=101;
            INSERT INTO tb_content_body(f_id,f_workspace_id,f_content_item_id,f_generation_job_id,f_media_manifest_json)
              VALUES (124,42,2,101,'[{"assetId":51},{"assetId":55}]');
            """);
        var child = feed.group(42L,51L,101L);
        assertEquals("partial", child.resultStatus());
        assertEquals(1, child.progress().done());
        assertEquals(1, child.progress().total());
        assertEquals("124", child.locator().candidateBodyId());
        assertEquals("ended",feed.group(42L,51L,100L).bucket());
        assertEquals(1,feed.overview(42L,51L,null).counts().attention());
    }

    @Test
    void retryKeepsBothHistoryRowsAndMovesParentOutOfAttentionOnlyAfterSuccess() {
        db.execute("""
            INSERT INTO tb_job(f_id,f_workspace_id,f_user_id,f_parent_job_id,f_status,f_type,f_job_key)
            VALUES (18,42,51,null,'failed','hotspot_global_refresh','refresh'),
              (19,42,51,18,'running','hotspot_global_refresh','task.retry:18:123'),
              (20,42,51,19,'running','content.article.generate','pipeline:19:step');
            """);
        assertEquals(2,feed.overview(42L,51L,null).counts().all());
        assertFalse(feed.group(42L,51L,18L).actions().contains("retry"));
        assertEquals(1,feed.overview(42L,51L,null).counts().attention());
        db.update("UPDATE tb_job SET f_status='failed' WHERE f_id=19");
        assertTrue(feed.group(42L,51L,18L).actions().contains("retry"));
        db.update("UPDATE tb_job SET f_status='completed' WHERE f_id=19");
        var parent = feed.group(42L,51L,18L);
        assertEquals("ended",parent.bucket());
        assertEquals("failed",parent.resultStatus());
        assertFalse(parent.actions().contains("retry"));
        assertEquals(0,feed.overview(42L,51L,null).counts().attention());
    }

    @Test
    void mixedPlanStaysOneGroupAndFollowsReceiptsEvenWithoutJobEvents() {
        db.execute("""
            INSERT INTO tb_job(f_id,f_workspace_id,f_user_id,f_status,f_type)
                SELECT v,42,51,'queued','content.article.generate' FROM generate_series(1,9) v;
            INSERT INTO tb_command_request(f_id,f_workspace_id,f_operator_user_id,f_command_type)
                VALUES (70,42,51,'publish.plan.execute');
            INSERT INTO tb_publish_plan(f_id,f_workspace_id,f_request_id,f_request_hash,f_content_item_id,
                f_content_body_id,f_body_hash,f_distribution_identity,f_target_count,f_create_user_id,f_update_user_id)
                VALUES(80,42,'req','abc',1,2,'x',4,3,51,51);
            INSERT INTO tb_platform_account(f_id,f_workspace_id,f_platform_key,f_account_name)
                SELECT v,42,'platform'||v,'渠道'||v FROM generate_series(1,3) v;
            INSERT INTO tb_publish_plan_target(f_id,f_workspace_id,f_plan_id,f_platform_key,f_platform_account_id,
                f_identity_version,f_scene_key,f_scene_version,f_delivery_mode,f_delivery_action,f_claim_id,
                f_publish_package_id,f_create_user_id,f_update_user_id)
                SELECT v,42,80,'platform'||v,v,1,'scene',1,'serverApi',CASE WHEN v=1 THEN 'saveDraft' ELSE 'submit' END,
                    v,v,51,51 FROM generate_series(1,3) v;
            INSERT INTO tb_publish_package(f_id,f_workspace_id,f_platform_account_id,f_plan_target_id,f_title)
                SELECT v,42,v,v,'春日来信' FROM generate_series(1,3) v;
            INSERT INTO tb_publish_package_version(f_id,f_workspace_id,f_publish_package_id,f_plan_target_id,
                f_version_no,f_content_body_id,f_platform_account_id,f_platform_key,f_scene_key,f_scene_version,
                f_rule_bundle_id,f_rule_version_no,f_rule_hash,f_adapter_key,f_status,f_payload_json,f_payload_hash,
                f_create_user_id,f_update_user_id)
                SELECT v,42,v,v,1,2,v,'platform'||v,'scene',1,1,1,'def','test','confirmed','{}','hash',51,51
                FROM generate_series(1,3) v;
            INSERT INTO tb_publish_target_claim(f_id,f_workspace_id,f_distribution_identity,f_platform_key,
                f_platform_account_id,f_identity_version,f_owner_plan_target_id,f_status,f_claim_version,
                f_create_user_id,f_update_user_id)
                SELECT v,42,4,'platform'||v,v,1,v,'reserved',1,51,51 FROM generate_series(1,3) v;
            INSERT INTO tb_job(f_id,f_workspace_id,f_user_id,f_status,f_type,f_command_id,f_job_key,f_account_id)
                SELECT v+10,42,51,'running','publish.plan.target.deliver',70,'publish-plan-target:80:'||v||':'||v,v
                FROM generate_series(1,3) v;
            """);
        db.update("INSERT INTO tb_content_item(f_id,f_workspace_id,f_title) VALUES (1,42,'春日来信')");
        var start = feed.overview(42L,51L,null);
        assertEquals(10, start.counts().active());
        assertEquals(10, start.counts().all());
        db.execute("""
            UPDATE tb_job SET f_status='completed' WHERE f_id IN (11,12);
            UPDATE tb_publish_target_claim SET f_status='effectRecorded' WHERE f_id=1;
            UPDATE tb_publish_target_claim SET f_status='unknown' WHERE f_id=2;
            INSERT INTO tb_publish_attempt(f_id,f_workspace_id,f_publish_package_id,f_package_version_id,
                f_platform_account_id,f_job_id,f_claim_id,f_status)
                SELECT v,42,v,v,v,v+10,v,'succeeded' FROM generate_series(1,2) v;
            INSERT INTO tb_publish_receipt(f_id,f_workspace_id,f_publish_package_id,f_publish_attempt_id,
                f_platform_account_id,f_platform_key,f_receipt_type,f_status,f_received_time)
                VALUES (1,42,1,1,1,'platform1','draftSaved','succeeded',now());
            """);
        var mixed = feed.overview(42L,51L,start.asOf());
        assertEquals(9, mixed.counts().active());
        assertEquals(1, mixed.counts().attention());
        var group = mixed.attention().getFirst();
        assertEquals("unknown",group.resultStatus());
        assertEquals(3,group.targets().size());
        assertEquals("提交平台",group.targets().getFirst().actionLabel());
        assertTrue(group.targets().stream().anyMatch(target -> "保存草稿".equals(target.actionLabel())));
        assertEquals("1",group.locator().itemId());
        assertEquals(3,mixed.changes().getFirst().jobIds().size());
        assertEquals("2",group.locator().targetId());
        assertTrue(group.inFlight());
        assertEquals(List.of("plan"),group.actions());
        assertTrue(group.stageLabel().contains("已存入平台草稿箱"));
        assertEquals(3,feed.page(42L,51L,null,"publish","渠道1",null,1).tasks().getFirst().targets().size());
        assertEquals(group,feed.group(42L,51L,11L));
        db.execute("UPDATE tb_publish_target_claim SET f_status='effectRecorded' WHERE f_id=2");
        assertEquals("needsAttention",feed.group(42L,51L,12L).resultStatus());
        db.execute("""
            INSERT INTO tb_publish_receipt(f_id,f_workspace_id,f_publish_package_id,f_publish_attempt_id,
                f_platform_account_id,f_platform_key,f_receipt_type,f_status,f_received_time)
                VALUES(2,42,2,2,2,'platform2','accepted','succeeded',now()),
                      (3,42,2,2,2,'platform2','providerStatus','underReview',now());
            """);
        var checking = feed.group(42L,51L,12L);
        assertEquals("active",checking.bucket());
        assertTrue(checking.stageLabel().contains("审核中"));
        assertEquals("underReview",targets.selectResultRows(42L,80L,4).get(1).getResultStatus());
        db.execute("""
            UPDATE tb_publish_receipt SET f_status='public' WHERE f_id=3;
            UPDATE tb_job SET f_status='failed' WHERE f_id=13;
            UPDATE tb_publish_target_claim SET f_status='released' WHERE f_id=3;
            """);
        var failed = feed.group(42L,51L,12L);
        assertTrue(failed.targets().getFirst().canPrepareAgain());
        assertTrue(failed.stageLabel().contains("已公开"));
        assertFalse(failed.actions().contains("retry"));
        assertFalse(failed.actions().contains("cancel"));
    }
}
