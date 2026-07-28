package com.pip.studio.module.inspiration.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.pip.studio.config.mybatis.handler.PostgresJsonbTypeHandler;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HotspotJsonbEntityMappingTest {

    private static final Set<Class<?>> TABLE_ENTITIES = Set.of(
            TbInspirationPlatform.class,
            TbInspirationChannel.class,
            TbInspirationChannelItem.class,
            TbHotspotItem.class,
            TbInspirationCollectRecord.class,
            TbInspirationItemObservation.class,
            TbInspirationIndustry.class,
            TbInspirationIndustryRelation.class,
            TbInspirationConfigProfile.class,
            TbInspirationUserFollow.class
    );

    private static final Map<Class<?>, List<String>> JSONB_FIELDS = Map.of(
            TbInspirationPlatform.class,
            List.of("aliasJson", "metaJson"),
            TbInspirationChannel.class,
            List.of("templateSchemaJson", "configJson", "fetchCheckpointJson", "complianceJson", "metaJson"),
            TbInspirationChannelItem.class,
            List.of("mediaJson", "metricJson", "metaJson"),
            TbHotspotItem.class,
            List.of("sourceChannelItemIdsJson", "mergeEvidenceJson"),
            TbInspirationCollectRecord.class,
            List.of(
                    "executionSnapshotJson",
                    "inputCheckpointJson",
                    "outputCheckpointJson",
                    "riskEvidenceJson",
                    "diagnosticJson"
            ),
            TbInspirationItemObservation.class,
            List.of("metricJson"),
            TbInspirationConfigProfile.class,
            List.of("configJson", "impactPreviewJson"),
            TbInspirationIndustry.class,
            List.of("keywordJson", "negativeKeywordJson", "ambiguousTermsJson", "metaJson"),
            TbInspirationIndustryRelation.class,
            List.of("evidenceJson")
    );

    @Test
    void jsonbFieldsUsePostgresqlHandlerAndExplicitResultMaps() throws Exception {
        for (Map.Entry<Class<?>, List<String>> entry : JSONB_FIELDS.entrySet()) {
            TableName tableName = entry.getKey().getAnnotation(TableName.class);
            assertNotNull(tableName, entry.getKey().getSimpleName());
            assertTrue(tableName.autoResultMap(), entry.getKey().getSimpleName());
            for (String fieldName : entry.getValue()) {
                Field field = entry.getKey().getDeclaredField(fieldName);
                TableField tableField = field.getAnnotation(TableField.class);
                assertNotNull(tableField, entry.getKey().getSimpleName() + "." + fieldName);
                assertEquals(
                        PostgresJsonbTypeHandler.class,
                        tableField.typeHandler(),
                        entry.getKey().getSimpleName() + "." + fieldName
                );
            }
        }
    }

    @Test
    void finalTenTableEntitiesOnlyExposePersistedFields() {
        for (Class<?> entityType : TABLE_ENTITIES) {
            for (Field field : entityType.getDeclaredFields()) {
                TableField tableField = field.getAnnotation(TableField.class);
                assertTrue(
                        tableField == null || tableField.exist(),
                        entityType.getSimpleName() + "." + field.getName() + " must map a real table field"
                );
            }
        }
    }
}
