package com.pip.studio.module.operation.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.extension.spring.MybatisSqlSessionFactoryBean;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.account.model.dto.OperationAccountDTO;
import com.pip.studio.module.account.service.OperationAccountService;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.content.service.ContentService;
import com.pip.studio.module.operation.mapper.OperationAnalyticsMapper;
import com.pip.studio.module.operation.mapper.OperationEntryMapper;
import com.pip.studio.module.operation.mapper.TbMetricSourceMapper;
import com.pip.studio.module.operation.model.form.AnalyticsForm.Entry;
import com.pip.studio.module.operation.model.form.AnalyticsForm.Link;
import com.pip.studio.module.operation.model.vo.AnalyticsVO.Overview;
import com.pip.studio.module.publish.mapper.PublishReceiptSummaryMapper;
import com.pip.studio.module.publish.service.PublishReceiptSummaryService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.mybatis.spring.SqlSessionTemplate;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.FileSystemResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** 专用本地测试库中每个用例创建独立 schema。实际执行统计、修订、撤销和关联 SQL。 */
@EnabledIfEnvironmentVariable(named = "PIP_OPERATION_TEST_PORT", matches = "[0-9]{4,5}")
class OperationAnalyticsPostgresTest {
    private final String schema = "ops_" + UUID.randomUUID().toString().replace("-", "");
    private final WorkspaceRequestContext ctx = WorkspaceRequestContext.builder().workspaceId(42L)
            .operatorUserId(51L).permissions(List.of("operation.read", "operation.write", "publish.read", "account.read")).traceId("ops-test").build();
    private final OperationAccountDTO first = new OperationAccountDTO(71L, 1, "wechat_mp", "公众号", "一号");
    private final OperationAccountDTO second = new OperationAccountDTO(72L, 1, "xiaohongshu", "小红书", "二号");
    private final OperationAccountService accounts = mock(OperationAccountService.class);
    private final LocalDate end = LocalDate.of(2025, 5, 19);
    private JdbcTemplate jdbc;
    private TransactionTemplate tx;
    private OperationAnalyticsService analytics;
    private OperationEntryService entries;
    private PublishReceiptSummaryService receipts;

    @BeforeEach
    void setup() throws Exception {
        var ds = new DriverManagerDataSource("jdbc:postgresql://localhost:" + System.getenv("PIP_OPERATION_TEST_PORT")
                + "/pip_ops_verify?currentSchema=" + schema, "postgres", System.getenv("PIP_OPERATION_TEST_PASSWORD"));
        jdbc = new JdbcTemplate(ds);
        jdbc.execute("CREATE SCHEMA " + schema);
        new ResourceDatabasePopulator(new FileSystemResource("sql/operation/01_schema.sql")).execute(ds);
        new ResourceDatabasePopulator(new FileSystemResource("sql/publish/01_schema.sql")).execute(ds);
        tx = new TransactionTemplate(new DataSourceTransactionManager(ds));
        var factory = new MybatisSqlSessionFactoryBean();
        factory.setDataSource(ds);
        var config = new MybatisConfiguration();
        config.setMapUnderscoreToCamelCase(true);
        config.addMapper(TbMetricSourceMapper.class);
        factory.setConfiguration(config);
        factory.setMapperLocations(new ClassPathResource("mapper/OperationEntryMapper.xml"),
                new ClassPathResource("mapper/OperationAnalyticsMapper.xml"),
                new ClassPathResource("mapper/TbPublishPlanTargetMapper.xml"),
                new ClassPathResource("mapper/PublishReceiptSummaryMapper.xml"));
        var sql = new SqlSessionTemplate(Objects.requireNonNull(factory.getObject()));
        var workspace = mock(WorkspaceService.class);
        var content = mock(ContentService.class);
        when(accounts.visible(ctx, null)).thenReturn(List.of(first, second));
        when(accounts.lock(ctx, 71L)).thenReturn(first);
        when(accounts.lock(ctx, 72L)).thenReturn(second);
        receipts = new PublishReceiptSummaryService(workspace, sql.getMapper(PublishReceiptSummaryMapper.class));
        analytics = new OperationAnalyticsService(accounts, sql.getMapper(OperationAnalyticsMapper.class), workspace, content, receipts);
        entries = new OperationEntryService(workspace, accounts, analytics, content, sql.getMapper(OperationEntryMapper.class),
                sql.getMapper(TbMetricSourceMapper.class), mock(ReviewService.class), mock(AuditLogService.class));
    }

    @AfterEach
    void cleanup() {
        if (jdbc != null) jdbc.execute("DROP SCHEMA IF EXISTS " + schema + " CASCADE");
    }

    private <T> T in(Supplier<T> action) { return tx.execute(status -> action.get()); }

    /** 构造发布 Owner 的完整证据，编号空间互不相交。 */
    private void delivered(long id, OperationAccountDTO account, int daysAgo, long content, String type) {
        boolean telegram = "telegram".equals(account.platformKey());
        var when = end.minusDays(daysAgo).atStartOfDay().minusHours(7);
        var adapter = telegram ? "telegram_gallery_adapter" : "test_api";
        var scene = telegram ? "telegram.image.submit" : "test.scene";
        var platform = account.platformKey();
        var external = telegram ? Long.toString(id + 900) : "submission-" + id;
        jdbc.update("""
                INSERT INTO tb_publish_plan (f_id,f_workspace_id,f_request_id,f_request_hash,f_content_item_id,
                  f_content_body_id,f_body_hash,f_distribution_identity,f_target_count,f_create_user_id,f_update_user_id)
                  VALUES (?,42,?,'hash',?,?,'body',?,1,51,51)
                """, id, "request-" + id, content, id, id);
        jdbc.update("""
                INSERT INTO tb_publish_plan_target (f_id,f_workspace_id,f_plan_id,f_platform_key,f_platform_account_id,
                  f_identity_version,f_scene_key,f_scene_version,f_delivery_mode,f_delivery_action,f_claim_id,
                  f_publish_package_id,f_create_user_id,f_update_user_id)
                  VALUES (?,42,?,?,?,1,?,1,'serverApi','submit',?,?,51,51)
                """, id, id, platform, account.accountId(), scene, id, id);
        jdbc.update("""
                INSERT INTO tb_publish_target_claim (f_id,f_workspace_id,f_distribution_identity,f_platform_key,
                  f_platform_account_id,f_identity_version,f_owner_plan_target_id,f_status,f_claim_version,
                  f_evidence_receipt_id,f_create_user_id,f_update_user_id)
                  VALUES (?,42,?,?,?,1,?,'effectRecorded',1,?,51,51)
                """, id, id, platform, account.accountId(), id, 10 * id);
        jdbc.update("""
                INSERT INTO tb_publish_package_version (f_id,f_workspace_id,f_publish_package_id,f_plan_target_id,
                  f_version_no,f_content_body_id,f_platform_account_id,f_platform_key,f_scene_key,f_scene_version,
                  f_rule_bundle_id,f_rule_version_no,f_rule_hash,f_adapter_key,f_status,f_payload_json,f_payload_hash,
                  f_create_user_id,f_update_user_id)
                  VALUES (?,42,?,?,1,?,?,?,?,1,1,1,'r',?,'ready',?,'p',51,51)
                """, id, id, id, id, account.accountId(), platform, scene, adapter,
                "{\"fields\":{\"title\":\"同一标题\"},\"contentType\":\"" + type + "\"}");
        jdbc.update("""
                INSERT INTO tb_publish_attempt (f_id,f_workspace_id,f_publish_package_id,f_package_version_id,
                  f_platform_account_id,f_claim_id,f_status,f_action_type,f_external_ref_id,f_claim_version,f_adapter_key)
                  VALUES (?,42,?,?,?,?,'succeeded','submit',?,1,?)
                """, id, id, id, account.accountId(), id, external, adapter);
        jdbc.update("""
                INSERT INTO tb_publish_receipt (f_id,f_workspace_id,f_publish_package_id,f_publish_attempt_id,
                  f_platform_account_id,f_platform_key,f_receipt_type,f_status,f_received_time,f_receipt_json,f_external_ref_id)
                  VALUES (?,42,?,?,?,?,'accepted','succeeded',?,?,?)
                """, 10 * id, id, id, account.accountId(), platform, when, telegram
                ? "{\"accepted\":true,\"messageIds\":[" + external + ",9999]}" : "{}", external);
        if (!telegram) jdbc.update("""
                INSERT INTO tb_publish_receipt (f_id,f_workspace_id,f_publish_package_id,f_publish_attempt_id,
                  f_platform_account_id,f_platform_key,f_receipt_type,f_status,f_received_time,f_provider_occurred_at_utc,
                  f_provider_sequence,f_provider_event_id,f_external_ref_id)
                  VALUES (?,42,?,?,?,?,'providerStatus','public',?,?,2,?,?)
                """, 10 * id + 1, id, id, account.accountId(), platform, when.plusHours(2), when, "evt-" + id, external);
    }

    private Entry row(Long account, long id, int daysAgo, Long views, Long likes, Long source, String category) {
        return new Entry(42L, account, 1, end.minusDays(daysAgo), null, null, null, null,
                null, views, likes, null, null, null, null, null, null, source, null, category, id);
    }

    private Overview overview(String period) {
        return in(() -> analytics.overview(ctx, null, end, period, "", "likes", null, false, 1, 20));
    }

    @Test
    void computesOnlyObservedEndpointsAndRestoresUndoWithoutDuplicatingSameTitle() {
        delivered(1, first, 13, 11, "article");
        delivered(2, first, 13, 12, "article");
        var baseline = row(71L, 1, 7, 1000L, 20L, null, null);
        var start = in(() -> entries.record(ctx, baseline));
        var actual = row(71L, 1, 0, 1240L, 18L, null, null);
        var original = in(() -> entries.record(ctx, actual));
        assertEquals(0, in(() -> entries.record(ctx, actual)).count());
        in(() -> entries.record(ctx, row(71L, 2, 0, 400L, 0L, null, null)));
        var week = overview("week");
        assertEquals(2L, week.works().getTotalCount());
        var account = week.accounts().getFirst();
        assertEquals(-2L, account.values().likes());
        assertEquals(240L, account.consumption().getFirst().value());
        assertEquals(1, account.consumption().getFirst().covered());
        assertEquals(2, account.consumption().getFirst().posts());
        var firstWeek = overview("first");
        assertEquals(1000L, firstWeek.accounts().getFirst().values().views());
        var weekPost = week.works().getRecords().stream().flatMap(w -> w.versions().stream())
                .filter(p -> "1".equals(p.postId())).findFirst().orElseThrow();
        assertEquals(start.sourceId(), weekPost.baseSourceId());
        assertEquals(original.sourceId(), weekPost.endSourceId());
        var firstPost = firstWeek.works().getRecords().stream().flatMap(w -> w.versions().stream())
                .filter(p -> "1".equals(p.postId())).findFirst().orElseThrow();
        assertEquals(start.sourceId(), firstPost.endSourceId());
        assertEquals(original.sourceId(), firstPost.sourceId());
        assertNull(firstPost.baseSourceId());
        var amended = row(71L, 1, 0, null, 0L, Long.valueOf(original.sourceId()), null);
        var change = in(() -> entries.record(ctx, amended));
        assertEquals(1640L, overview("total").accounts().getFirst().values().views());
        assertEquals(0L, overview("total").accounts().getFirst().values().likes());
        in(() -> entries.undo(ctx, Long.valueOf(change.sourceId())));
        assertEquals(18L, overview("total").accounts().getFirst().values().likes());
        assertEquals(0, in(() -> entries.undo(ctx, Long.valueOf(change.sourceId()))).count());
    }

    @Test
    void boardCountsPublicationsIndependentlyOfPagesAndPreservesSnapshotCutoff() {
        delivered(1, first, 6, 11, "article");
        delivered(2, second, 6, 11, "video");
        delivered(3, first, 13, 12, "article");
        in(() -> entries.record(ctx, new Entry(42L, 71L, 1, end.minusDays(3), end.minusDays(6),
                "同一标题", null, null, "read", 123L, null, null, null, null, 110L, null, null, null, "article", "旅行", 1L)));
        in(() -> entries.record(ctx, row(72L, 2, 0, 7L, 0L, null, "旅行")));
        in(() -> entries.record(ctx, row(71L, 1, 0, 145L, null, null, null)));
        in(() -> entries.record(ctx, row(71L, 3, 0, 10L, null, null, null)));
        in(() -> {
            for (int i = 0; i < 22; i++) {
                delivered(100 + i, first, 0, 200 + i, "image");
                entries.record(ctx, row(71L, 100 + i, 0, 1L, null, null, null));
            }
            return null;
        });
        var board = in(() -> analytics.board(ctx, null, null, end, 7));
        assertEquals(24, board.posts());
        assertEquals(23, board.groups());
        assertEquals(2, board.daily().size());
        assertEquals(1, board.daily().getFirst().groups());
        assertEquals(2, board.daily().getFirst().posts());
        assertEquals(22, board.daily().getLast().posts());
        assertEquals(22, board.formats().getFirst().posts());
        assertEquals("image", board.formats().getFirst().key());
        assertEquals("未分类", board.categories().getFirst().key());
        assertEquals(2, board.categories().getLast().posts());
        assertNull(board.accounts().getFirst().values().views());
        assertEquals(145L, board.accounts().getFirst().consumption().getFirst().value());
        assertEquals(110L, board.accounts().getFirst().followers());
        assertNull(board.accounts().getFirst().values().likes());
        assertEquals(0L, board.accounts().getLast().values().likes());
        assertEquals(1, in(() -> analytics.board(ctx, null, "xiaohongshu", end, 7)).posts());
        assertEquals(25, in(() -> analytics.board(ctx, null, null, end, 0)).posts());
        var page = in(() -> analytics.publications(ctx, null, null, end, end.minusDays(6), end, null, null, 2));
        assertEquals(24L, page.getTotalCount());
        assertEquals(4, page.getRecords().size());
        var filtered = in(() -> analytics.publications(ctx, 71L, "wechat_mp", end, end.minusDays(6),
                end.minusDays(6), "article", "旅行", 1));
        assertEquals(1L, filtered.getTotalCount());
        assertEquals(145L, filtered.getRecords().getFirst().values().views());
        assertThrows(BusinessException.class, () -> analytics.board(ctx, 71L, "xiaohongshu", end, 7));
        assertThrows(BusinessException.class, () -> analytics.board(ctx, null, null, end, 13));
        when(accounts.visible(ctx, null)).thenReturn(List.of(new OperationAccountDTO(71L, 2, "wechat_mp", "公众号", "新账号")));
        assertEquals(0, in(() -> analytics.board(ctx, null, null, end, 30)).posts());
    }

    @Test
    void countsANewPublicationBeforeAnyCountersAreAvailable() {
        delivered(1, first, 1, 11, "video");
        var initial = in(() -> analytics.board(ctx, null, null, end, 7));
        assertEquals(1, initial.posts());
        assertEquals(0, initial.accounts().getFirst().consumption().getFirst().covered());
        assertNull(initial.accounts().getFirst().values().views());
        var post = in(() -> analytics.detail(ctx, 11L, end, "total")).versions().getFirst();
        assertNull(post.observedOn());
        assertNull(post.externalId());
        assertEquals("同一标题", post.title());
        var input = row(71L, 1, 0, 0L, null, null, null);
        var written = in(() -> entries.record(ctx, input));
        assertEquals(0, in(() -> entries.record(ctx, input)).count());
        var updated = in(() -> analytics.board(ctx, null, null, end, 7));
        assertEquals(1, updated.posts());
        assertEquals(0L, updated.accounts().getFirst().values().views());
        assertEquals(1, updated.accounts().getFirst().consumption().getFirst().covered());
        in(() -> entries.undo(ctx, Long.valueOf(written.sourceId())));
        assertEquals(1, overview("total").works().getTotalCount());
        assertNull(overview("total").accounts().getFirst().values().views());
        assertThrows(BusinessException.class, () -> in(() -> entries.record(ctx, row(71L, 1, 0, null, null, null, null))));
    }

    @Test
    void restoresCategoriesWhenRevisionsOrLaterBatchesAreRevoked() {
        delivered(1, first, 2, 11, "image");
        var a = in(() -> entries.record(ctx, row(71L, 1, 1, 0L, null, null, "城市")));
        var b = in(() -> entries.record(ctx, row(71L, 1, 0, 3L, null, null, "北京")));
        var c = in(() -> entries.record(ctx, row(71L, 1, 0, 3L, null, Long.valueOf(b.sourceId()), "旅行")));
        assertEquals("image", in(() -> analytics.board(ctx, null, null, end, 7)).formats().getFirst().key());
        assertEquals("旅行", in(() -> analytics.board(ctx, null, null, end, 7)).categories().getFirst().key());
        assertEquals("城市", in(() -> analytics.board(ctx, null, null, end.minusDays(1), 7)).categories().getFirst().key());
        in(() -> entries.undo(ctx, Long.valueOf(c.sourceId())));
        var post = in(() -> analytics.detail(ctx, Long.valueOf(a.groupId()), end, "total")).versions().getFirst();
        assertEquals("image", post.contentType());
        assertEquals("北京", post.category());
        in(() -> entries.undo(ctx, Long.valueOf(b.sourceId())));
        assertEquals("城市", in(() -> analytics.board(ctx, null, null, end, 7)).categories().getFirst().key());
    }

    @Test
    void requiresCurrentPublicEvidenceAndDistinguishesEventFromReceiptDate() {
        delivered(1, first, 1, 11, "article");
        jdbc.update("UPDATE tb_publish_receipt SET f_received_time='2025-05-18 16:10' WHERE f_id=11");
        jdbc.update("""
                INSERT INTO tb_publish_receipt (f_id,f_workspace_id,f_publish_package_id,f_publish_attempt_id,
                  f_platform_account_id,f_platform_key,f_receipt_type,f_status,f_received_time,f_provider_sequence,
                  f_external_ref_id) VALUES (12,42,1,1,71,'wechat_mp','providerStatus','underReview','2025-05-18 17:10',1,'submission-1')
                """);
        var summary = in(() -> analytics.board(ctx, 71L, null, end, 30));
        assertEquals(1, summary.posts());
        assertEquals(end.minusDays(1), summary.daily().getFirst().date());
        assertEquals(1, summary.receipts().size());
        assertEquals("public", summary.receipts().getFirst().status());
        assertEquals(end, summary.receipts().getFirst().receivedOn());
        assertTrue(in(() -> analytics.board(ctx, 72L, null, end, 30)).receipts().isEmpty());
        var input = row(71L, 1, 0, 18L, null, null, null);
        var checked = in(() -> entries.check(ctx, first, input, null));
        in(() -> entries.record(ctx, input));
        jdbc.update("UPDATE tb_publish_receipt SET f_status='withdrawn' WHERE f_id=11");
        assertEquals("withdrawn", in(() -> receipts.daily(ctx, List.of(first), end, end)).getFirst().status());
        assertEquals(0, in(() -> analytics.board(ctx, null, null, end, 30)).posts());
        assertTrue(in(() -> analytics.history(ctx, 1L, end, 1)).isEmpty());
        assertTrue(in(() -> analytics.batches(ctx, 71L, 1)).getRecords().isEmpty());
        assertThrows(BusinessException.class, () -> in(() -> entries.importChecked(ctx, 71L, List.of(checked), 19L)));
        assertThrows(BusinessException.class, () -> in(() -> analytics.detail(ctx, 11L, end, "total")));
        jdbc.update("UPDATE tb_publish_plan_target SET f_identity_version=2");
        assertTrue(in(() -> receipts.daily(ctx, List.of(first), null, end)).isEmpty());
    }

    @Test
    void telegramCountsOneDeliveredAlbumAndRequiresMatchingReceiptAndChannel() {
        var channel = new OperationAccountDTO(73L, 1, "telegram", "Telegram", "频道");
        when(accounts.visible(ctx, null)).thenReturn(List.of(first, channel));
        when(accounts.lock(ctx, 73L)).thenReturn(channel);
        delivered(1, channel, 0, 11, "image");
        assertEquals(1, overview("total").works().getTotalCount());
        var post = overview("total").works().getRecords().getFirst().versions().getFirst();
        assertEquals("901", post.externalId());
        assertEquals(end, post.publishedOn());
        var row = new Entry(42L, 73L, 1, end, null, null, "901", null, null, 55L, null, null, null, null,
                null, null, null, null, null, null, null);
        var preview = in(() -> entries.check(ctx, channel, row, entries.reportPosts(ctx, channel, List.of(row))));
        in(() -> entries.importChecked(ctx, 73L, List.of(preview), 5L));
        assertEquals(55L, overview("total").accounts().getLast().values().views());
        assertEquals(1, in(() -> analytics.batches(ctx, null, 1)).getRecords().size());
        assertEquals(1, in(() -> analytics.history(ctx, 1, end, 1)).size());
        assertThrows(BusinessException.class, () -> in(() -> entries.record(ctx, row(71L, 1, 0, 5L, null, null, null))));
        jdbc.update("UPDATE tb_publish_plan_target SET f_test_grant_id=44");
        assertEquals(0, overview("total").works().getTotalCount());
        jdbc.update("UPDATE tb_publish_plan_target SET f_test_grant_id=NULL");
        jdbc.update("UPDATE tb_publish_receipt SET f_receipt_json='{}'");
        assertEquals(0, overview("total").works().getTotalCount());
        assertThrows(BusinessException.class, () -> in(() -> entries.record(ctx, row)));
    }

    @Test
    void excludesDraftsHandoffsUnresolvedAndUnrelatedManualRecords() {
        delivered(1, first, 0, 11, "article");
        jdbc.execute("""
                DELETE FROM tb_publish_receipt WHERE f_receipt_type='providerStatus';
                INSERT INTO tb_operation_post (f_id,f_workspace_id,f_account_id,f_identity_version,f_platform_key,
                  f_external_id,f_group_id,f_content_item_id,f_view_kind,f_create_user_id,f_update_user_id)
                  VALUES (123,42,71,1,'wechat_mp','submission-1',11,11,'read',51,51);
                INSERT INTO tb_operation_snapshot (f_id,f_workspace_id,f_account_id,f_identity_version,f_post_id,
                  f_metric_source_id,f_observed_on,f_published_on,f_title,f_views,f_create_user_id,f_update_user_id)
                  VALUES (123,42,71,1,123,555,'2025-05-19','2025-05-19','外部作品',999,51,51)
                """);
        assertEquals(0, overview("total").works().getTotalCount());
        assertTrue(in(() -> analytics.history(ctx, 123, end, 1)).isEmpty());
        var external = new Entry(42L, 71L, 1, end, end, "同一标题", "submission-1", null, "read",
                90L, null, null, null, null, null, null, null, null, null, null, null);
        assertThrows(BusinessException.class, () -> in(() -> entries.record(ctx, external)));
        for (String action : List.of("saveDraft", "handoff", "export")) {
            jdbc.update("UPDATE tb_publish_plan_target SET f_delivery_action=?", action);
            jdbc.update("UPDATE tb_publish_receipt SET f_receipt_type=?", "saveDraft".equals(action) ? "draftSaved" : "handedOff");
            assertEquals(0, in(() -> analytics.board(ctx, null, null, end, 7)).posts());
        }
    }

    @Test
    void staleRevisionDoesNotRecreateRevokedDataOrReuseAnotherDay() {
        delivered(1, first, 13, 11, "article");
        var original = in(() -> entries.record(ctx, row(71L, 1, 7, 510L, null, null, null)));
        var id = Long.valueOf(original.sourceId());
        assertThrows(BusinessException.class, () -> in(() ->
                entries.record(ctx, row(71L, 1, 0, 122L, null, id, null))));
        in(() -> entries.undo(ctx, id));
        assertThrows(BusinessException.class, () -> in(() ->
                entries.record(ctx, row(71L, 1, 7, 122L, null, id, null))));
        assertNull(overview("total").accounts().getFirst().values().views());
    }

    @Test
    void followerRevisionsRequireTheSelectedDayAndRecoverPreviousTotals() {
        delivered(1, first, 13, 11, "article");
        var fans = new Entry(42L, 71L, 1, end, null, null, null, null, null, null,
                null, null, null, null, 220L, null, null, null, null, null, null);
        var initial = in(() -> entries.record(ctx, fans));
        var point = in(() -> analytics.followers(ctx, 71L, end));
        assertEquals(220L, point.followers());
        assertEquals(initial.sourceId(), point.sourceId());
        assertNull(in(() -> analytics.followers(ctx, 71L, end.minusDays(1))).followers());
        assertNull(in(() -> analytics.followers(ctx, 72L, end)).followers());
        var corrected = new Entry(42L, 71L, 1, end, null, null, null, null, null, null,
                null, null, null, null, 222L, null, null, Long.valueOf(point.sourceId()), null, null, null);
        var edit = in(() -> entries.record(ctx, corrected));
        assertEquals(222L, overview("total").accounts().getFirst().followers());
        assertThrows(BusinessException.class, () -> in(() -> entries.record(ctx, corrected)));
        in(() -> entries.undo(ctx, Long.valueOf(edit.sourceId())));
        assertEquals(220L, overview("total").accounts().getFirst().followers());
    }

    @Test
    void scopesGroupToCurrentIdentitiesAndRejectsStaleLinks() {
        delivered(1, first, 13, 11, "article");
        delivered(2, second, 13, 11, "image");
        var base = in(() -> entries.record(ctx, row(71L, 1, 0, 25L, 10L, null, null)));
        in(() -> entries.record(ctx, row(72L, 2, 0, 40L, 20L, null, null)));
        var work = overview("total").works().getRecords().getFirst();
        assertEquals(2, work.posts());
        assertNull(work.values().views());
        assertEquals(30L, work.values().likes());
        var other = work.versions().getLast();
        var frozen = """
                {"period":"total","endDate":"2025-05-19","posts":[
                   {"postId":"%s","values":{"views":25,"likes":10}},
                   {"postId":"%s","values":{"views":40,"likes":20}}]}
                """.formatted(work.versions().getFirst().postId(), other.postId());
        jdbc.update("""
                INSERT INTO tb_review_insight (f_id, f_workspace_id, f_operation_group_id, f_review_type,
                    f_insight_text, f_evidence_json) VALUES (123,42,?,'operationReview','对比首周收藏',?)
                """, Long.valueOf(base.groupId()), frozen);
        var split = new Link(42L, Long.valueOf(other.postId()), Long.valueOf(other.version()), null, null);
        in(() -> entries.link(ctx, split));
        assertThrows(BusinessException.class, () -> in(() -> entries.link(ctx, split)));
        var history = in(() -> analytics.reviews(ctx, Long.parseLong(other.postId()), 1));
        assertEquals(1, history.size());
        assertEquals(40L, history.getFirst().values().views());
        assertNull(history.getFirst().values().favorites());
        assertEquals(end, history.getFirst().endDate());
        assertEquals("对比首周收藏", history.getFirst().text());
        assertEquals(2, overview("total").works().getTotalCount());
        when(accounts.visible(ctx, null)).thenReturn(List.of(first,
                new OperationAccountDTO(72L, 2, "xiaohongshu", "小红书", "新目标")));
        assertEquals(1, overview("total").works().getTotalCount());
        assertTrue(in(() -> analytics.history(ctx, Long.parseLong(other.postId()), end, 1)).isEmpty());
        assertTrue(in(() -> analytics.reviews(ctx, Long.parseLong(other.postId()), 1)).isEmpty());
    }
}
