package com.pip.studio.module.publish.service;

import com.pip.studio.module.publish.mapper.PublishAccountAdminQueryMapper;
import com.pip.studio.module.publish.model.dto.PublishAccountRefDTO;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.mapping.BoundSql;
import org.apache.ibatis.reflection.ParamNameResolver;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 可选 PostgreSQL 语义测试：实际 MyBatis BoundSql 使用同名 VALUES CTE 遮蔽全部业务表，只执行 SELECT。
 * 启用：-Dpublish.adminQuery.postgres.enabled=true；默认不要求本地 Docker 或数据库。
 */
@EnabledIfSystemProperty(named = "publish.adminQuery.postgres.enabled", matches = "true")
class PublishAccountAdminQueryPostgresTest {
    private static final LocalDateTime BASE_TIME = LocalDateTime.of(2026, 10, 9, 8, 0);
    private static final Map<Long, String> ACCOUNT_OUTCOMES = Map.ofEntries(
            Map.entry(101L, "public"), Map.entry(102L, "accepted"), Map.entry(103L, "unknown"),
            Map.entry(104L, "failed"), Map.entry(105L, "underReview"), Map.entry(106L, "rejected"),
            Map.entry(107L, "withdrawn"), Map.entry(108L, "handedOff"), Map.entry(109L, "exported"),
            Map.entry(110L, "effectConfirmed"), Map.entry(111L, "noEffectConfirmed"),
            Map.entry(112L, "needsAttention"), Map.entry(113L, "accepted"), Map.entry(114L, "accepted"),
            Map.entry(115L, "accepted"), Map.entry(116L, "accepted"), Map.entry(117L, "public"),
            Map.entry(118L, "effectConfirmed"), Map.entry(119L, "prepared"), Map.entry(123L, "prepared"),
            Map.entry(124L, "accepted"), Map.entry(125L, "accepted"), Map.entry(126L, "handoffReady"),
            Map.entry(127L, "canceled"), Map.entry(128L, "pending"), Map.entry(129L, "running"),
            Map.entry(130L, "needsAttention"));

    @Test
    @Timeout(45)
    void actualQueriesKeepPublishingEvidenceScopeRetriesAndPagination() throws Exception {
        var configuration = new Configuration();
        var mapperPath = Path.of("src/main/resources/mapper/PublishAccountAdminQueryMapper.xml");
        try (var input = Files.newInputStream(mapperPath)) {
            new XMLMapperBuilder(input, configuration, mapperPath.toString(), configuration.getSqlFragments()).parse();
        }
        String sources = fixtureSources();
        var script = new StringBuilder();
        script.append(select(sources, boundSql(configuration, "selectAccountStatistics",
                        List.of(new PublishAccountRefDTO(200L, 7L), new PublishAccountRefDTO(300L, 8L),
                                new PublishAccountRefDTO(200L, 9L))),
                "'account-stat', workspaceId, accountId, packageCount, attemptCount, draftSavedCount,"
                        + " acceptedCount, underReviewCount, publicCount, failedCount, unknownCount",
                "workspaceId, accountId"));
        script.append(select(sources, boundSql(configuration, "selectPlatformStatistics", List.of("douyin", "wechat_mp")),
                "'platform-stat', platformKey, packageCount, attemptCount, draftSavedCount,"
                        + " acceptedCount, underReviewCount, publicCount, failedCount, unknownCount", "platformKey"));
        script.append(select(sources, boundSql(configuration, "selectPlatformStatistics", List.of("wechat_mp")),
                "'single-platform', platformKey, packageCount, draftSavedCount, publicCount", "platformKey"));
        script.append(select(sources, boundSql(configuration, "countAccountPackages", 200L, 7L),
                "'package-count', *", null));
        script.append(select(sources, boundSql(configuration, "countAccountAttempts", 200L, 7L),
                "'attempt-count', *", null));
        script.append(select(sources, boundSql(configuration, "selectAccountPackagePage", 200L, 7L, 0L, 100),
                "'package', publishPackageId, deliveryStatus, attemptId, packageVersionId, sceneKey,"
                        + " receiptId, providerReceiptId, contentItemId, receivedTime", "publishPackageId"));
        script.append(select(sources, boundSql(configuration, "selectAccountPackagePage", 200L, 7L, 2L, 5),
                "'package-page', publishPackageId", "publishPackageId"));
        script.append(select(sources, boundSql(configuration, "selectAccountAttemptPage", 200L, 7L, 0L, 100),
                "'attempt', attemptId, publishPackageId, deliveryStatus, packageVersionId, sceneKey", "attemptId"));
        script.append(select(sources, boundSql(configuration, "selectAccountAttemptPage", 200L, 7L, 2L, 5),
                "'attempt-page', attemptId", "attemptId"));
        script.append(select(sources, boundSql(configuration, "selectAccountPackagePage", 200L, 9L, 0L, 100),
                "'wechat-package', publishPackageId, deliveryStatus", "publishPackageId"));

        var output = executeSelects(script.toString()).lines().filter(line -> !line.isBlank())
                .map(line -> line.split("\t", -1)).toList();
        assertThat(rows(output, "account-stat")).containsExactly(
                "200\t7\t27\t26\t0\t7\t1\t2\t1\t1",
                "200\t9\t4\t4\t3\t0\t0\t0\t0\t0",
                "300\t8\t1\t1\t0\t0\t0\t1\t0\t0");
        assertThat(rows(output, "platform-stat")).containsExactly(
                "douyin\t30\t29\t0\t7\t1\t5\t1\t1", "wechat_mp\t4\t4\t3\t0\t0\t0\t0\t0");
        assertThat(rows(output, "single-platform")).containsExactly("wechat_mp\t4\t3\t0");
        assertThat(rows(output, "package-count")).containsExactly("27");
        assertThat(rows(output, "attempt-count")).containsExactly("26");
        var packages = output.stream().filter(row -> row[0].equals("package")).toList();
        assertThat(packages).hasSize(27);
        var actualOutcomes = packages.stream()
                .collect(Collectors.toMap(row -> Long.valueOf(row[1]), row -> row[2]));
        assertThat(actualOutcomes).containsExactlyInAnyOrderEntriesOf(ACCOUNT_OUTCOMES);
        assertThat(packages.stream().filter(row -> row[1].equals("101")).findFirst().orElseThrow())
                .containsExactly("package", "101", "public", "1012", "502", "current-scene",
                        "10110", "10112", "9001", "2026-10-09 08:13:00");
        assertThat(packages.stream().filter(row -> row[1].equals("117")).findFirst().orElseThrow()[6]).isEqualTo("11710");
        assertThat(packages.stream().filter(row -> row[1].equals("118")).findFirst().orElseThrow()[6]).isEqualTo("11812");
        assertThat(rows(output, "package-page")).containsExactly("124", "125", "126", "127", "128");
        var attempts = output.stream().filter(row -> row[0].equals("attempt")).toList();
        assertThat(attempts).hasSize(26);
        assertThat(attempts.stream().filter(row -> row[1].equals("1011")).findFirst().orElseThrow())
                .containsExactly("attempt", "1011", "101", "failed", "501", "legacy-scene");
        assertThat(rows(output, "attempt-page")).containsExactly("1241", "1251", "1261", "1271", "1281");
        assertThat(rows(output, "wechat-package")).containsExactly(
                "201\tdraftSaved", "202\tdraftSaved", "203\tneedsAttention", "204\tdraftSaved");
    }

    private String boundSql(Configuration configuration, String name, Object... values) {
        var method = Arrays.stream(PublishAccountAdminQueryMapper.class.getDeclaredMethods())
                .filter(value -> value.getName().equals(name)).findFirst().orElseThrow();
        var parameters = new ParamNameResolver(configuration, method).getNamedParams(values);
        BoundSql bound = configuration.getMappedStatement(PublishAccountAdminQueryMapper.class.getName() + "." + name)
                .getBoundSql(parameters);
        var metadata = configuration.newMetaObject(bound.getParameterObject());
        var parts = bound.getSql().split("\\?", -1);
        assertThat(parts).hasSize(bound.getParameterMappings().size() + 1);
        var sql = new StringBuilder(parts[0]);
        for (int index = 0; index < bound.getParameterMappings().size(); index++) {
            var property = bound.getParameterMappings().get(index).getProperty();
            Object value = bound.hasAdditionalParameter(property) ? bound.getAdditionalParameter(property)
                    : metadata.getValue(property);
            sql.append(literal(value)).append(parts[index + 1]);
        }
        return sql.toString();
    }

    private String select(String sources, String actualSql, String projection, String order) {
        return "WITH " + sources + ", actual_result AS (" + actualSql + ")\nSELECT " + projection
                + " FROM actual_result" + (order == null ? "" : " ORDER BY " + order) + ";\n";
    }

    private String executeSelects(String sql) throws Exception {
        String container = System.getProperty("publish.adminQuery.postgres.container", "pip-studio-postgres");
        var process = new ProcessBuilder("docker", "exec", "-i", container, "psql",
                "-U", "pip_studio", "-d", "pip_studio", "-X", "-v", "ON_ERROR_STOP=1", "-At", "-F", "\t")
                .redirectErrorStream(true).start();
        try {
            try (var input = process.getOutputStream()) {
                input.write(sql.getBytes(StandardCharsets.UTF_8));
            }
            assertThat(process.waitFor(30, TimeUnit.SECONDS)).as("read-only PostgreSQL fixture completed").isTrue();
            String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            assertThat(process.exitValue()).as(output).isZero();
            return output;
        } finally {
            if (process.isAlive()) process.destroyForcibly();
        }
    }

    private List<String> rows(List<String[]> output, String label) {
        return output.stream().filter(row -> row[0].equals(label))
                .map(row -> String.join("\t", Arrays.copyOfRange(row, 1, row.length))).toList();
    }

    private String fixtureSources() {
        var packages = new FixtureTable("tb_publish_package", "f_id:bigint,f_workspace_id:bigint,"
                + "f_platform_account_id:bigint,f_platform_key:text,f_content_item_id:bigint,f_plan_target_id:bigint,"
                + "f_current_version_id:bigint,f_scene_key:text,f_content_type:text,f_title:text,f_status:text,"
                + "f_create_time:timestamp,f_deleted:smallint");
        var attempts = new FixtureTable("tb_publish_attempt", "f_id:bigint,f_workspace_id:bigint,"
                + "f_publish_package_id:bigint,f_package_version_id:bigint,f_platform_account_id:bigint,"
                + "f_action_type:text,f_status:text,f_failure_category:text,f_error_code:text,f_external_ref_id:text,"
                + "f_started_time:timestamp,f_finished_time:timestamp,f_create_time:timestamp,f_deleted:smallint");
        var receipts = new FixtureTable("tb_publish_receipt", "f_id:bigint,f_workspace_id:bigint,"
                + "f_publish_attempt_id:bigint,f_publish_package_id:bigint,f_platform_account_id:bigint,"
                + "f_platform_key:text,f_receipt_type:text,f_status:text,f_external_ref_id:text,f_received_time:timestamp,"
                + "f_provider_sequence:bigint,f_provider_event_id:text,f_provider_occurred_at_utc:timestamp,"
                + "f_meta_json:text,f_deleted:smallint");
        for (long id : ACCOUNT_OUTCOMES.keySet()) {
            packages.add(packageRow(id, 200, 7, "douyin"));
            if (id == 119 || id == 123) continue;
            String action = id == 108 || id == 126 ? "handoff" : id == 109 ? "export" : "submit";
            String status = switch ((int) id) {
                case 103, 110, 111 -> "unknown";
                case 104 -> "failed";
                case 127 -> "canceled";
                case 128 -> "pending";
                case 129 -> "running";
                default -> "succeeded";
            };
            attempts.add(attemptRow(id, id == 101 ? 1012 : id * 10 + 1, 200, 7, action, status));
            if ("submit".equals(action) && "succeeded".equals(status) && id != 112 && id != 130) {
                receipts.add(receiptRow(id, id * 100 + 10, 200, 7, "douyin", "accepted", "succeeded", time(10)));
            }
        }
        packages.rows.stream().filter(row -> row.get("f_id").equals(101L)).findFirst().orElseThrow()
                .putAll(row("f_plan_target_id", 10001L, "f_current_version_id", 502L));
        attempts.rows.stream().filter(row -> row.get("f_id").equals(1012L)).findFirst().orElseThrow()
                .put("f_package_version_id", 502L);
        attempts.add(merge(attemptRow(101, 1011, 200, 7, "submit", "failed"), row("f_package_version_id", 501L)));
        receipts.add(providerRow(101, 10111, 200, 7, "underReview", 1, time(12), "{\"source\":\"query\"}"));
        receipts.add(providerRow(101, 10112, 200, 7, "public", 2, time(13), "{\"source\":\"callback\"}"));
        receipts.add(receiptRow(103, 10310, 200, 7, "douyin", "lateDeliveryObservation", "succeeded", time(20)));
        receipts.add(receiptRow(104, 10410, 200, 7, "douyin", "deliveryObservation", "failed", time(20)));
        receipts.add(providerRow(105, 10511, 200, 7, "underReview", 1, time(12), "{\"source\":\"query\"}"));
        receipts.add(providerRow(106, 10611, 200, 7, "rejected", 1, time(12), "{\"source\":\"callback\"}"));
        receipts.add(providerRow(107, 10711, 200, 7, "withdrawn", 1, time(12), "{\"source\":\"callback\"}"));
        receipts.add(receiptRow(108, 10810, 200, 7, "douyin", "handoffReady", "succeeded", time(10)));
        receipts.add(receiptRow(108, 10811, 200, 7, "douyin", "handedOff", "succeeded", time(11)));
        receipts.add(receiptRow(109, 10910, 200, 7, "douyin", "exported", "succeeded", time(10)));
        receipts.add(receiptRow(110, 11010, 200, 7, "douyin", "manualReconciliation", "effectConfirmed", time(10)));
        receipts.add(receiptRow(111, 11110, 200, 7, "douyin", "manualReconciliation", "noEffectConfirmed", time(10)));
        receipts.add(merge(receiptRow(112, 11210, 200, 7, "douyin", "accepted", "succeeded", time(10)),
                row("f_deleted", 1)));
        receipts.add(providerRow(112, 11211, 200, 7, "public", 1, time(12), "{\"source\":\"callback\"}"));
        receipts.add(providerRow(113, 11311, 200, 7, "public", 1, time(9), "{\"source\":\"callback\"}"));
        receipts.add(providerRow(114, 11411, 200, 7, "public", 1, time(12), "{\"source\":\"manual\"}"));
        receipts.add(providerRow(115, 11511, 200, 7, "public", 1, time(12), "{broken JSON"));
        receipts.add(providerRow(116, 11611, 200, 7, "public", 1, time(20), "{\"source\":\"callback\"}"));
        receipts.add(providerRow(116, 11612, 200, 7, "public", 2, time(12), "{broken JSON"));
        receipts.add(receiptRow(117, 11711, 200, 7, "douyin", "manualReconciliation", "effectConfirmed", time(12)));
        receipts.add(providerRow(117, 11712, 200, 7, "public", 1, time(13), "{\"source\":\"callback\"}"));
        receipts.add(providerRow(118, 11811, 200, 7, "public", 1, time(13), "{\"source\":\"callback\"}"));
        receipts.add(receiptRow(118, 11812, 200, 7, "douyin", "manualReconciliation", "effectConfirmed", time(14)));
        packages.add(merge(packageRow(120, 200, 7, "douyin"), row("f_deleted", 1)));
        attempts.add(attemptRow(120, 1201, 200, 7, "submit", "failed"));
        attempts.add(merge(attemptRow(123, 1231, 200, 7, "submit", "failed"), row("f_deleted", 1)));
        receipts.add(merge(providerRow(124, 12411, 200, 7, "public", 1, time(12), "{\"source\":\"callback\"}"),
                row("f_deleted", 1)));
        receipts.add(providerRow(125, 12511, 300, 7, "public", 1, time(12), "{\"source\":\"callback\"}"));
        receipts.add(providerRow(125, 12512, 200, 8, "public", 2, time(12), "{\"source\":\"callback\"}"));
        receipts.add(merge(providerRow(125, 12513, 200, 7, "public", 3, time(12), "{\"source\":\"callback\"}"),
                row("f_publish_package_id", 999L)));
        receipts.add(merge(providerRow(125, 12514, 200, 7, "public", 4, time(12), "{\"source\":\"callback\"}"),
                row("f_platform_key", "wechat_mp")));
        receipts.add(receiptRow(126, 12610, 200, 7, "douyin", "handoffReady", "succeeded", time(10)));
        for (long[] ref : List.of(new long[]{121, 300, 7}, new long[]{122, 200, 8}, new long[]{301, 300, 8})) {
            packages.add(packageRow(ref[0], ref[1], ref[2], "douyin"));
            attempts.add(attemptRow(ref[0], ref[0] * 10 + 1, ref[1], ref[2], "submit", "succeeded"));
            receipts.add(receiptRow(ref[0], ref[0] * 100 + 10, ref[1], ref[2],
                    "douyin", "accepted", "succeeded", time(10)));
            receipts.add(providerRow(ref[0], ref[0] * 100 + 11, ref[1], ref[2],
                    "public", 1, time(12), "{\"source\":\"query\"}"));
        }
        for (long id : List.of(201L, 202L, 203L, 204L)) {
            packages.add(merge(packageRow(id, 200, 9, "wechat_mp"),
                    row("f_content_type", id == 204 ? "stickerPost" : "article")));
            var attempt = attemptRow(id, id * 10 + 1, 200, 9, id == 201 ? "saveDraft" : "createDraft", "succeeded");
            var receipt = receiptRow(id, id * 100 + 10, 200, 9, "wechat_mp",
                    id == 201 ? "draftSaved" : id == 204 ? "wechatNewspicDraft" : "wechatDraft", "succeeded", time(10));
            if (id == 203) {
                attempt.put("f_external_ref_id", "");
                receipt.put("f_external_ref_id", "");
            }
            attempts.add(attempt);
            receipts.add(receipt);
        }
        var versions = new FixtureTable("tb_publish_package_version", "f_id:bigint,f_workspace_id:bigint,"
                + "f_publish_package_id:bigint,f_platform_account_id:bigint,f_platform_key:text,f_scene_key:text,f_deleted:smallint");
        for (long id : List.of(501L, 502L)) {
            versions.add(row("f_id", id, "f_workspace_id", 200L, "f_publish_package_id", 101L,
                    "f_platform_account_id", 7L, "f_platform_key", "douyin",
                    "f_scene_key", id == 501 ? "legacy-scene" : "current-scene", "f_deleted", 0));
        }
        var targets = new FixtureTable("tb_publish_plan_target", "f_id:bigint,f_workspace_id:bigint,"
                + "f_publish_package_id:bigint,f_platform_account_id:bigint,f_platform_key:text,f_plan_id:bigint,"
                + "f_delivery_action:text,f_deleted:smallint");
        targets.add(row("f_id", 10001L, "f_workspace_id", 200L, "f_publish_package_id", 101L,
                "f_platform_account_id", 7L, "f_platform_key", "douyin", "f_plan_id", 100001L,
                "f_delivery_action", "submit", "f_deleted", 0));
        var plans = new FixtureTable("tb_publish_plan", "f_id:bigint,f_workspace_id:bigint,f_content_item_id:bigint,f_deleted:smallint");
        plans.add(row("f_id", 100001L, "f_workspace_id", 200L, "f_content_item_id", 9001L, "f_deleted", 0));
        return List.of(packages, attempts, receipts, versions, targets, plans).stream()
                .map(FixtureTable::sql).collect(Collectors.joining(",\n"));
    }

    private Map<String, Object> packageRow(long id, long workspace, long account, String platform) {
        return row("f_id", id, "f_workspace_id", workspace, "f_platform_account_id", account,
                "f_platform_key", platform, "f_scene_key", "package-scene", "f_content_type", "video",
                "f_title", "fixture-" + id, "f_status", "prepared", "f_create_time", BASE_TIME.plusSeconds(id), "f_deleted", 0);
    }

    private Map<String, Object> attemptRow(long packageId, long id, long workspace, long account, String action, String status) {
        return row("f_id", id, "f_workspace_id", workspace, "f_publish_package_id", packageId,
                "f_platform_account_id", account, "f_action_type", action, "f_status", status,
                "f_external_ref_id", "ref-" + packageId, "f_started_time", BASE_TIME.plusSeconds(id),
                "f_finished_time", BASE_TIME.plusSeconds(id + 1), "f_create_time", BASE_TIME.plusSeconds(id), "f_deleted", 0);
    }

    private Map<String, Object> receiptRow(long packageId, long id, long workspace, long account,
            String platform, String type, String status, LocalDateTime receivedTime) {
        return row("f_id", id, "f_workspace_id", workspace, "f_publish_attempt_id", packageId == 101 ? 1012L : packageId * 10 + 1,
                "f_publish_package_id", packageId, "f_platform_account_id", account, "f_platform_key", platform,
                "f_receipt_type", type, "f_status", status, "f_external_ref_id", "ref-" + packageId,
                "f_received_time", receivedTime, "f_meta_json", "{}", "f_deleted", 0);
    }

    private Map<String, Object> providerRow(long packageId, long id, long workspace, long account,
            String status, long sequence, LocalDateTime receivedTime, String metadata) {
        return merge(receiptRow(packageId, id, workspace, account, "douyin", "providerStatus", status, receivedTime),
                row("f_provider_sequence", sequence, "f_provider_event_id", "event-" + id,
                        "f_provider_occurred_at_utc", receivedTime.minusSeconds(1), "f_meta_json", metadata));
    }

    private static LocalDateTime time(int minute) {
        return BASE_TIME.plusMinutes(minute);
    }

    private static Map<String, Object> row(Object... pairs) {
        var row = new LinkedHashMap<String, Object>();
        for (int index = 0; index < pairs.length; index += 2) row.put((String) pairs[index], pairs[index + 1]);
        return row;
    }

    private static Map<String, Object> merge(Map<String, Object> base, Map<String, Object> overrides) {
        base.putAll(overrides);
        return base;
    }

    private static String literal(Object value) {
        if (value == null) return "NULL";
        if (value instanceof Number) return value.toString();
        return "'" + value.toString().replace("'", "''") + "'";
    }

    private static final class FixtureTable {
        private final String name;
        private final List<String[]> columns;
        private final List<Map<String, Object>> rows = new ArrayList<>();

        private FixtureTable(String name, String specification) {
            this.name = name;
            this.columns = Arrays.stream(specification.split(",")).map(column -> column.split(":")).toList();
        }

        private void add(Map<String, Object> row) {
            rows.add(row);
        }

        private String sql() {
            String names = columns.stream().map(column -> column[0]).collect(Collectors.joining(","));
            String values = rows.stream().map(row -> columns.stream()
                    .map(column -> literal(row.get(column[0])) + "::" + column[1])
                    .collect(Collectors.joining(",", "(", ")"))).collect(Collectors.joining(",\n"));
            return name + "(" + names + ") AS (VALUES\n" + values + ")";
        }
    }
}
