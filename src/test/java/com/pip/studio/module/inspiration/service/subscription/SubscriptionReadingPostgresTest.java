package com.pip.studio.module.inspiration.service.subscription;

import com.pip.studio.module.inspiration.mapper.TbInspirationUserFollowMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationChannelItemMapper;
import com.pip.studio.module.inspiration.model.form.InspirationSavedItemForm;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/** 实际 Mapper SQL 只访问会话临时表，搜索路径排除业务表，最后回滚整个夹具事务。 */
@EnabledIfSystemProperty(named = "hotspot.retention.postgres.enabled", matches = "true")
class SubscriptionReadingPostgresTest {
    @Test
    @Timeout(45)
    void isolatesReadersAndPreservesOnlySavedMetadataAfterUnfollow() throws Exception {
        var params = new HashMap<String, Object>();
        params.put("workspaceId", 10);
        params.put("userId", 20);
        params.put("itemIds", List.of(10));
        params.put("unread", false);
        params.put("limit", 30);
        params.put("unreadOnly", true);
        params.put("savedView", "starred");
        params.put("itemId", 10);
        var form = new InspirationSavedItemForm();
        form.setChannelId(1L);
        form.setItemId(10L);
        form.setStarred(true);
        form.setNote("memo");
        params.put("form", form);
        var items = TbInspirationChannelItemMapper.class;
        var mark = sql(items, "setReadState", params);
        var save = sql(items, "saveItem", params);
        var timeline = sql(items, "listSubscriptionTimeline", params);
        var detail = sql(items, "selectReadableSubscriptionDetail", params);
        var count = sql(TbInspirationUserFollowMapper.class, "listUnreadCounts", params);
        params.put("unreadOnly", false);
        var saved = sql(items, "listSavedItems", params);
        params.put("itemIds", List.of(1, 2));
        var batch = sql(items, "setReadState", params);
        params.put("itemIds", List.of(10));
        params.put("unread", true);
        var unread = sql(items, "setReadState", params);
        form.setStarred(null);
        form.setReadLater(true);
        var later = sql(items, "updateSavedItem", params);
        String ddl = Files.readString(Path.of("sql/inspiration/01_schema.sql"));
        var fixture = new StringBuilder();
        for (var table : List.of("channel", "channel_item", "user_follow", "platform", "industry",
                "industry_relation", "user_item_state")) {
            String name = "tb_inspiration_" + table;
            int start = ddl.indexOf("CREATE TABLE " + name + " (");
            if (start < 0) start = ddl.indexOf("CREATE TABLE IF NOT EXISTS " + name + " (");
            String definition = ddl.substring(start, ddl.indexOf("\n);", start) + 3);
            fixture.append(definition.replaceFirst("CREATE TABLE (IF NOT EXISTS )?", "CREATE TEMP TABLE ")
                    .replace(" NOT NULL", "")).append("\n");
        }
        fixture.append("""
                INSERT INTO tb_inspiration_channel (f_id,f_channel_key,f_channel_name,f_source_scope,
                    f_entry_type,f_subscription_enabled,f_lifecycle_status,f_compliance_status,f_deleted)
                SELECT n,'key'||n,'Test','system','executable_channel',true,'active','allowed',0 FROM generate_series(1,2) n;
                INSERT INTO tb_inspiration_user_follow (f_id,f_workspace_id,f_user_id,f_target_id,f_target_type,
                    f_follow_scene,f_inspiration_type,f_follow_status,f_hide_from_timeline,f_deleted)
                SELECT n,w,u,c,'channel','subscription','article','active',false,0
                FROM (VALUES(1,10,20,1),(2,10,21,1),(3,11,20,1),(4,10,20,2)) v(n,w,u,c);
                INSERT INTO tb_inspiration_channel_item (f_id,f_channel_id,f_title,f_feed_time,f_presence_status,f_deleted)
                SELECT n,case when n=11 then 2 else 1 end,'title'||n,now(),'active',0 FROM generate_series(1,11) n;
                """);
        String body = fixture + mark + ";" + mark + ";" + save + ";" + later + ";"
                + "SELECT channel_id,unread_count FROM (" + count + ") q ORDER BY 1;"
                + "SELECT count(*) FROM (" + timeline + ") q;"
                + "SELECT starred,read_later,unread FROM (" + detail + ") q;"
                + "INSERT INTO tb_inspiration_channel_item (f_id,f_channel_id,f_title,f_feed_time,f_presence_status,f_deleted)"
                + " VALUES (12,1,'new',now(),'active',0);"
                + batch + ";" + unread + ";"
                + "SELECT count(*) FROM (" + timeline + ") q WHERE item_id IN (10,11,12);"
                + "SELECT count(*) FROM tb_inspiration_user_item_state WHERE f_workspace_id != 10 OR f_user_id != 20;"
                + "UPDATE tb_inspiration_user_follow SET f_follow_status='inactive' WHERE f_id=1;"
                + "SELECT count(*) FROM (" + detail + ") q;"
                + "SELECT title,note,archived FROM (" + saved + ") q;"
                + "DELETE FROM tb_inspiration_channel_item WHERE f_id=10;"
                + "SELECT title,note,archived FROM (" + saved + ") q;";
        assertThat(execute(body)).containsExactly("1\t9", "2\t1", "10", "t\tt\tf", "3", "0", "0",
                "title10\tmemo\tt", "title10\tmemo\tt");
    }

    private String sql(Class<?> mapper, String method, Map<String, Object> parameters) throws Exception {
        var configuration = new Configuration();
        Path path = Path.of("src/main/resources/mapper", mapper.getSimpleName() + ".xml");
        try (var input = Files.newInputStream(path)) {
            new XMLMapperBuilder(input, configuration, path.toString(), configuration.getSqlFragments()).parse();
        }
        var bound = configuration.getMappedStatement(mapper.getName() + "." + method).getBoundSql(parameters);
        var metadata = configuration.newMetaObject(parameters);
        var parts = bound.getSql().split("\\?(?=(?:[^\']*\'[^\']*\')*[^\']*$)", -1);
        assertThat(parts).hasSize(bound.getParameterMappings().size() + 1);
        var result = new StringBuilder(parts[0]);
        for (int index = 0; index < bound.getParameterMappings().size(); index++) {
            String property = bound.getParameterMappings().get(index).getProperty();
            Object value = bound.hasAdditionalParameter(property)
                    ? bound.getAdditionalParameter(property) : metadata.getValue(property);
            result.append(value == null ? "NULL" : value instanceof Number ? value : "'" + value.toString().replace("'", "''") + "'")
                    .append(parts[index + 1]);
        }
        return result.toString();
    }

    private List<String> execute(String body) throws Exception {
        String container = System.getProperty("hotspot.retention.postgres.container", "pip-studio-postgres");
        var process = new ProcessBuilder("docker", "exec", "-i", container, "psql",
                "-U", "pip_studio", "-d", "pip_studio", "-X", "-v", "ON_ERROR_STOP=1", "-qAt", "-F", "\t")
                .redirectErrorStream(true).start();
        try {
            // 搜索路径仅包含会话临时 schema；遗漏夹具表时直接失败，不允许落到 public 真实表。
            String script = "BEGIN;\nSET LOCAL search_path TO pg_temp;\nSET LOCAL statement_timeout='10s';\n"
                    + "SET LOCAL lock_timeout='2s';\n" + body + "ROLLBACK;\n";
            try (var input = process.getOutputStream()) {
                input.write(script.getBytes(StandardCharsets.UTF_8));
            }
            assertThat(process.waitFor(30, TimeUnit.SECONDS)).as("isolated retention fixture completed").isTrue();
            String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            assertThat(process.exitValue()).as(output).isZero();
            return output.lines().filter(line -> !line.isBlank()).toList();
        } finally {
            if (process.isAlive()) process.destroyForcibly();
        }
    }
}
