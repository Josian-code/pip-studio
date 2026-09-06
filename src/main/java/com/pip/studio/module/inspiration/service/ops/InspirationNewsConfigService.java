package com.pip.studio.module.inspiration.service.ops;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.inspiration.entity.TbInspirationConfigProfile;
import com.pip.studio.module.inspiration.mapper.TbInspirationConfigProfileMapper;
import com.pip.studio.module.inspiration.model.dto.InspirationAdminBatchPolicyDTO;
import com.pip.studio.module.inspiration.model.dto.InspirationNewsConfigProfileDTO;
import com.pip.studio.module.inspiration.model.form.admin.InspirationAdminConfigSaveForm;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * 当前全局灵感策略。保存直接生效，内部不可变快照只用于审计和已受理任务。
 * 不使用 JVM 策略缓存，各实例在下一次业务读取时取得相同数据库事实。
 */
@Service
@RequiredArgsConstructor
public class InspirationNewsConfigService {
    /** 已生效档案，沿用存储状态，不向运营提供发布流程。 */
    public static final String STATUS_PUBLISHED = "published";
    /** 历史执行证据，不在系统配置页列出。 */
    public static final String STATUS_ARCHIVED = "archived";
    /** 系统配置只管理全局，不混入 Workspace 或渠道私有配方。 */
    private static final String GLOBAL = "global";
    /** 策略保存审计操作码。 */
    private static final String SAVE_ACTION = "inspiration.config.save";

    private final TbInspirationConfigProfileMapper configProfileMapper;
    private final AuditLogService auditLogService;
    private final Clock clock;

    /** 查询各类型当前全局策略；没有维护过的类型返回实际默认值，不创建数据库行。 */
    public List<InspirationNewsConfigProfileDTO> listProfiles() {
        var latest = new LinkedHashMap<String, TbInspirationConfigProfile>();
        configProfileMapper.selectList(globalPublishedQuery()
                        .in(TbInspirationConfigProfile::getConfigType, InspirationConfigPolicy.TYPES)
                        .orderByDesc(TbInspirationConfigProfile::getPublishedTime)
                        .orderByDesc(TbInspirationConfigProfile::getId))
                .forEach(profile -> latest.putIfAbsent(profile.getConfigType(), profile));
        return InspirationConfigPolicy.TYPES.stream()
                .map(type -> latest.containsKey(type) ? toDTO(latest.get(type)) : defaults(type)).toList();
    }

    /** 查询指定类型的当前全局持久化快照；没有持久化配置时返回 null。 */
    public InspirationNewsConfigProfileDTO currentPublishedProfile(String configType) {
        InspirationConfigPolicy.fields(configType);
        TbInspirationConfigProfile profile = current(configType);
        return profile == null ? null : toDTO(profile);
    }

    /** 读取一次业务操作使用的完整有效参数。调用方应在批次外读取，避免逐条查询。 */
    public ObjectNode effectiveConfig(String type) {
        InspirationNewsConfigProfileDTO profile = currentPublishedProfile(type);
        return InspirationConfigPolicy.effective(type, JsonPayloads.parseJson(profile == null ? "{}" : profile.getConfigJson()));
    }

    /** 读取单个有界整数参数；字段名只允许由模块内部调用方提供。 */
    public int integer(String type, String path) {
        return InspirationConfigPolicy.at(effectiveConfig(type), path).asInt();
    }

    /** 在用户预览及实际新增前复查总开关；管理员目录维护不调用此门禁。 */
    public void requireUserSourceCreation(boolean opml) {
        JsonNode policy = effectiveConfig("subscription");
        if (!policy.path("userSourceCreationEnabled").asBoolean(true)) {
            throw new BusinessException(Code.INSPIRATION_SOURCE_CREATION_DISABLED, "管理员已暂停新增渠道，已有订阅仍可正常使用");
        }
        if (opml && !policy.path("opmlImportEnabled").asBoolean(true)) {
            throw new BusinessException(Code.INSPIRATION_SOURCE_CREATION_DISABLED, "管理员已暂停 OPML 导入");
        }
    }

    /** 读取当前后台批量策略，任务创建后继续使用其冻结的参数。 */
    public InspirationAdminBatchPolicyDTO currentAdminBatchPolicy() {
        InspirationNewsConfigProfileDTO profile = currentPublishedProfile("collection");
        JsonNode batch = InspirationConfigPolicy.effective("collection",
                JsonPayloads.parseJson(profile == null ? "{}" : profile.getConfigJson())).path("adminBatchGovernance");
        return new InspirationAdminBatchPolicyDTO(
                profile == null ? "collection-default" : profile.getConfigVersion(),
                batch.path("maxTargets").asInt(), batch.path("previewTtlSeconds").asInt(),
                batch.path("chunkSize").asInt(), batch.path("maxConcurrency").asInt(),
                batch.path("objectTimeoutSeconds").asInt(), batch.path("jobTimeoutSeconds").asInt(),
                batch.path("maxRetries").asInt());
    }

    /**
     * 完整保存一个当前策略。事务级数据库锁涵盖首次创建、并发校验、替换和审计；
     * 不执行网络任务，不改渠道状态或既有 Job，不允许覆盖其他管理员的新保存。
     */
    @Transactional(rollbackFor = Exception.class)
    public InspirationNewsConfigProfileDTO saveCurrent(InspirationAdminConfigSaveForm form, Long operatorUserId) {
        if (operatorUserId == null || operatorUserId <= 0) throw new BusinessException(Code.INSP_ADMIN_FORBIDDEN);
        if (form == null || form.getExpectedProfileId() == null || form.getExpectedProfileId() < 0) {
            throw new BusinessException(Code.INSP_INVALID_ARGUMENT, "请重新获取当前配置后保存");
        }
        String type = form.getConfigType();
        ObjectNode values = InspirationConfigPolicy.validate(type, form.getValues());
        configProfileMapper.lockGlobalPolicy(type);
        TbInspirationConfigProfile before = current(type);
        if (!Objects.equals(before == null ? 0L : before.getId(), form.getExpectedProfileId())) {
            throw new BusinessException(Code.INSP_VERSION_CONFLICT, "配置已被其他管理员修改，请重新加载后再保存");
        }
        JsonNode stored = JsonPayloads.parseJson(before == null ? "{}" : before.getConfigJson());
        ObjectNode merged = stored instanceof ObjectNode object ? object.deepCopy() : JsonPayloads.objectNode();
        InspirationConfigPolicy.fields(type).forEach(field ->
                InspirationConfigPolicy.put(merged, field.path(), InspirationConfigPolicy.at(values, field.path())));
        LocalDateTime now = LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
        // 保留历史快照的内容和操作者，只归档旧的全局当前行。
        configProfileMapper.update(null, new LambdaUpdateWrapper<TbInspirationConfigProfile>()
                .eq(TbInspirationConfigProfile::getConfigType, type)
                .eq(TbInspirationConfigProfile::getScopeType, GLOBAL)
                .eq(TbInspirationConfigProfile::getScopeKey, GLOBAL)
                .eq(TbInspirationConfigProfile::getStatus, STATUS_PUBLISHED)
                .set(TbInspirationConfigProfile::getStatus, STATUS_ARCHIVED)
                .set(TbInspirationConfigProfile::getArchivedTime, now)
                .set(TbInspirationConfigProfile::getUpdateTime, now));
        TbInspirationConfigProfile after = new TbInspirationConfigProfile();
        after.setConfigType(type);
        after.setScopeType(GLOBAL);
        after.setScopeKey(GLOBAL);
        after.setConfigVersion(type + "-" + UUID.randomUUID());
        after.setSchemaVersion("inspiration-profile-v1");
        after.setConfigJson(merged.toString());
        after.setConfigHash(new com.pip.studio.module.inspiration.service.hotspot.HotspotIdentityService().sha256(after.getConfigJson()));
        after.setStatus(STATUS_PUBLISHED);
        after.setTitle(InspirationConfigPolicy.title(type));
        after.setSummary(InspirationConfigPolicy.scope(type));
        after.setImpactPreviewJson("{}");
        after.setPreviousConfigId(before == null ? null : before.getId());
        after.setChangeReason("");
        after.setOperatorUserId(operatorUserId);
        after.setPublishedTime(now);
        after.setCreateTime(now);
        after.setUpdateTime(now);
        after.setRefreshTime(clock.millis());
        configProfileMapper.insert(after);
        ObjectNode summary = JsonPayloads.objectNode();
        summary.put("configType", type);
        summary.put("title", InspirationConfigPolicy.title(type));
        ObjectNode previousValues = InspirationConfigPolicy.effective(type, stored);
        summary.set("before", previousValues);
        summary.set("after", values);
        var changes = summary.putArray("changes");
        for (var field : InspirationConfigPolicy.fields(type)) {
            JsonNode oldValue = InspirationConfigPolicy.at(previousValues, field.path());
            JsonNode newValue = InspirationConfigPolicy.at(values, field.path());
            if (!oldValue.equals(newValue)) {
                ObjectNode change = changes.addObject();
                change.put("label", field.label());
                change.set("before", oldValue);
                change.set("after", newValue);
            }
        }
        auditLogService.recordSystemAction(operatorUserId, "inspiration_config", after.getId(),
                SAVE_ACTION, "current", "current", "succeeded", "200", summary);
        return toDTO(after);
    }

    private TbInspirationConfigProfile current(String type) {
        return configProfileMapper.selectOne(globalPublishedQuery()
                .eq(TbInspirationConfigProfile::getConfigType, type)
                .orderByDesc(TbInspirationConfigProfile::getPublishedTime)
                .orderByDesc(TbInspirationConfigProfile::getId).last("LIMIT 1"));
    }

    private LambdaQueryWrapper<TbInspirationConfigProfile> globalPublishedQuery() {
        return new LambdaQueryWrapper<TbInspirationConfigProfile>()
                .eq(TbInspirationConfigProfile::getScopeType, GLOBAL)
                .eq(TbInspirationConfigProfile::getScopeKey, GLOBAL)
                .eq(TbInspirationConfigProfile::getStatus, STATUS_PUBLISHED);
    }

    private InspirationNewsConfigProfileDTO defaults(String type) {
        return InspirationNewsConfigProfileDTO.builder().profileId(0L).configType(type)
                .configVersion(type + "-default").status("default")
                .title(InspirationConfigPolicy.title(type)).summary(InspirationConfigPolicy.scope(type))
                .configJson(InspirationConfigPolicy.effective(type, null).toString()).build();
    }

    private InspirationNewsConfigProfileDTO toDTO(TbInspirationConfigProfile row) {
        return InspirationNewsConfigProfileDTO.builder().profileId(row.getId()).configType(row.getConfigType())
                .configVersion(row.getConfigVersion()).status(row.getStatus()).title(row.getTitle())
                .summary(row.getSummary()).configJson(row.getConfigJson()).impactPreviewJson(row.getImpactPreviewJson())
                .changeReason(row.getChangeReason()).publishedTime(row.getPublishedTime()).archivedTime(row.getArchivedTime())
                .operatorUserId(row.getOperatorUserId()).createTime(row.getCreateTime()).updateTime(row.getUpdateTime()).build();
    }
}
