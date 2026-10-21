package com.pip.studio.module.publish.service;

import com.pip.studio.module.publish.mapper.PublishAccountAdminQueryMapper;
import com.pip.studio.module.publish.model.dto.PublishAccountRecordDTO;
import com.pip.studio.module.publish.model.dto.PublishAccountRefDTO;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.mapping.BoundSql;
import org.apache.ibatis.reflection.ParamNameResolver;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** 实际 Mapper 参数绑定与查询边界契约；PostgreSQL 方言和结果由可选只读数据库测试验证。 */
class PublishAccountAdminQueryMapperTest {
    private static final Configuration CONFIGURATION = new Configuration();

    @BeforeAll
    static void parseMapper() throws Exception {
        var path = Path.of("src/main/resources/mapper/PublishAccountAdminQueryMapper.xml");
        try (var input = Files.newInputStream(path)) {
            new XMLMapperBuilder(input, CONFIGURATION, path.toString(), CONFIGURATION.getSqlFragments()).parse();
        }
    }

    @Test
    void platformStatisticsAreOneGroupedQueryWithOnlyBoundRequestedKeys() throws Exception {
        var query = query("selectPlatformStatistics", List.of("douyin", "value') OR TRUE --"));
        String sql = compact(query);
        assertThat(sql).contains("p.f_platform_key IN ( ? , ? )", "GROUP BY rp.platformKey")
                .doesNotContain("value')", "tb_platform_account", "tb_article", "f_is_published");
        assertThat(query.getParameterMappings()).hasSize(2);
    }

    @Test
    void accountStatisticsBindWorkspaceAccountPairsInsteadOfCrossProductInLists() throws Exception {
        var query = query("selectAccountStatistics",
                List.of(new PublishAccountRefDTO(200L, 7L), new PublishAccountRefDTO(300L, 8L)));
        String sql = compact(query);
        assertThat(sql).contains("(p.f_workspace_id = ? AND p.f_platform_account_id = ?) OR",
                        "GROUP BY rp.workspaceId, rp.accountId")
                .doesNotContain("p.f_workspace_id IN", "p.f_platform_account_id IN");
        var properties = query.getParameterMappings().stream().map(value -> value.getProperty()).toList();
        assertThat(properties).hasSize(4);
        assertThat(properties.stream().map(query::getAdditionalParameter).toList()).containsExactly(200L, 7L, 300L, 8L);
    }

    @Test
    void packagePageIsLimitedBeforeResolvingAttemptsAndUsesDeterministicLatestFacts() throws Exception {
        String sql = compact(query("selectAccountPackagePage", 200L, 7L, 40L, 20));
        assertThat(sql).contains("p.f_workspace_id = ? AND p.f_platform_account_id = ?",
                        "ORDER BY p.f_create_time DESC, p.f_id DESC LIMIT ? OFFSET ?",
                        "a.f_create_time DESC, a.f_id DESC",
                        "r.f_provider_sequence DESC, r.f_id DESC")
                .doesNotContain("SELECT *", "a.*", "r.*");
        assertThat(sql.indexOf("LIMIT ? OFFSET ?")).isLessThan(sql.indexOf("FROM tb_publish_attempt a"));
    }

    @Test
    void attemptHistoryIsPhysicallyPagedAndJoinsTheHistoricalFrozenVersion() throws Exception {
        var query = query("selectAccountAttemptPage", 200L, 7L, 20L, 20);
        String sql = compact(query);
        assertThat(sql).contains("a.f_workspace_id = ? AND a.f_platform_account_id = ? AND a.f_deleted = 0",
                "ORDER BY a.f_create_time DESC, a.f_id DESC LIMIT ? OFFSET ?",
                "COALESCE(a.f_package_version_id, p.f_current_version_id)",
                "v.f_workspace_id = p.f_workspace_id", "v.f_platform_account_id = p.f_platform_account_id",
                "WHERE a.f_id IS NOT NULL");
        assertThat(sql.indexOf("LIMIT ? OFFSET ?")).isLessThan(sql.indexOf("effect_receipts AS"));
    }

    @Test
    void positivePublicStatisticsRequireAcceptedAndAnIndependentOrderedFormalProviderReceipt() throws Exception {
        String sql = compact(query("selectPlatformStatistics", List.of("wechat_mp", "douyin")));
        assertThat(sql).contains("r.f_receipt_type = 'providerStatus'", "r.f_provider_sequence > 0",
                        "r.f_provider_occurred_at_utc IS NOT NULL", "r.f_received_time IS NOT NULL",
                        "a.f_action_type = 'submit' AND a.f_status = 'succeeded'",
                        "a.f_external_ref_id = r.f_external_ref_id",
                        "r.f_receipt_type = 'accepted' AND r.f_status = 'succeeded'",
                        "JOIN accepted_receipts ar",
                        "r.f_received_time >= ar.f_received_time",
                        "CASE WHEN r.f_meta_json IS JSON OBJECT THEN r.f_meta_json::json ->> 'source' END",
                        "IN ('callback', 'query')",
                        "a.f_action_type = 'submit' AND r.f_receipt_type = 'accepted'",
                        "a.f_action_type IN ('saveDraft', 'createDraft')",
                        "r.f_receipt_type IN ('draftSaved', 'wechatDraft', 'wechatNewspicDraft')",
                        "THEN 'draftSaved'",
                        "r.f_receipt_type = 'manualReconciliation'",
                        "THEN 'effectConfirmed'",
                        "COUNT(*) FILTER (WHERE rp.deliveryStatus = 'public') AS publicCount",
                        "COUNT(*) FILTER (WHERE rp.deliveryStatus = 'unknown') AS unknownCount",
                        "COALESCE(SUM(ac.attemptCount), 0)::bigint AS attemptCount")
                .doesNotContain("media_id", "isPublished", "lateDeliveryObservation",
                        "f_request_json", "f_response_json", "f_receipt_json", "f_error_message", "f_external_url");
    }

    @Test
    void invalidLatestProviderEvidenceCannotFallBackToAnOlderPublicEvent() {
        String sql = compact(query("selectPlatformStatistics", List.of("douyin")));
        assertThat(sql.indexOf("r.f_provider_sequence DESC, r.f_id DESC"))
                .isLessThan(sql.indexOf("r.f_meta_json IS JSON OBJECT"));
        assertThat(sql).contains("FROM provider_receipt_candidates r",
                "JOIN accepted_receipts ar", "a.f_external_ref_id = r.f_external_ref_id");
    }

    @Test
    void newerVerifiedProviderEvidenceDoesNotGetMaskedByManualObservation() {
        String sql = compact(query("selectAccountPackagePage", 200L, 7L, 0L, 20));
        assertThat(sql).contains("r.f_receipt_type IS DISTINCT FROM 'manualReconciliation'",
                        "sr.f_received_time > r.f_received_time",
                        "sr.f_received_time = r.f_received_time AND sr.f_id > r.f_id",
                        "THEN ar.f_id ELSE r.f_id END AS receiptId",
                        "THEN sr.f_received_time ELSE r.f_received_time END AS receivedTime")
                .doesNotContain("CASE WHEN r.f_receipt_type = 'manualReconciliation' THEN 0 ELSE 1 END");
        int deliveryProjection = sql.indexOf("CASE WHEN sr.f_id IS NOT NULL", sql.indexOf("AS actionType"));
        assertThat(deliveryProjection).isPositive().isLessThan(sql.indexOf("THEN 'effectConfirmed'"));
    }

    @Test
    void packageAttemptReceiptAndPlanJoinsKeepScopeAndExcludeDeletedFacts() throws Exception {
        String sql = compact(query("selectAccountPackagePage", 200L, 7L, 0L, 20));
        assertThat(sql).contains("p.f_deleted = 0", "WHERE a.f_deleted = 0", "WHERE r.f_deleted = 0",
                "p.f_workspace_id = a.f_workspace_id", "p.f_platform_account_id = a.f_platform_account_id",
                "a.f_workspace_id = r.f_workspace_id", "a.f_platform_account_id = r.f_platform_account_id",
                "p.f_platform_key = r.f_platform_key", "v.f_deleted = 0", "t.f_deleted = 0",
                "plan.f_workspace_id = p.f_workspace_id", "plan.f_deleted = 0");
        for (String method : List.of("countAccountPackages", "countAccountAttempts")) {
            var count = query(method, 200L, 7L);
            assertThat(compact(count)).contains("f_workspace_id = ?", "f_platform_account_id = ?", "f_deleted = 0");
            assertThat(count.getParameterMappings()).extracting("property").containsExactly("workspaceId", "accountId");
        }
    }

    @Test
    void publicRecordSurfaceHasNoSensitivePayloadOrExternalLocator() {
        assertThat(Arrays.stream(PublishAccountRecordDTO.class.getRecordComponents()).map(value -> value.getName()))
                .contains("deliveryStatus", "attemptId", "providerReceiptId", "externalRefPresent")
                .doesNotContain("requestJson", "responseJson", "receiptJson", "packageJson", "payloadJson",
                        "errorMessage", "externalRefId", "externalUrl", "credential", "token", "secret");
    }

    private BoundSql query(String name, Object... values) {
        var method = Arrays.stream(PublishAccountAdminQueryMapper.class.getDeclaredMethods())
                .filter(value -> value.getName().equals(name)).findFirst().orElseThrow();
        var parameters = new ParamNameResolver(CONFIGURATION, method).getNamedParams(values);
        return CONFIGURATION.getMappedStatement(PublishAccountAdminQueryMapper.class.getName() + "." + name)
                .getBoundSql(parameters);
    }

    private String compact(BoundSql query) {
        return query.getSql().replaceAll("\\s+", " ").trim();
    }
}
