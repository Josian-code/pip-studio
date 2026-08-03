package com.pip.studio.module.inspiration.service.config;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.inspiration.entity.TbInspirationConfigProfile;
import com.pip.studio.module.inspiration.mapper.TbInspirationConfigProfileMapper;
import com.pip.studio.module.inspiration.model.dto.InspirationNewsConfigImpactPreviewDTO;
import com.pip.studio.module.inspiration.model.dto.InspirationAdminBatchPolicyDTO;
import com.pip.studio.module.inspiration.model.dto.InspirationNewsConfigProfileDTO;
import com.pip.studio.module.inspiration.model.dto.InspirationNewsConfigProfileUpdate;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 资讯选题基础配置版本服务，负责跨平台规则的草稿、发布、回滚和影响预览。
 */
@Service
@RequiredArgsConstructor
public class InspirationNewsConfigService {

    /**
     * 配置状态：草稿。
     */
    public static final String STATUS_DRAFT = "draft";
    /**
     * 配置状态：已发布。
     */
    public static final String STATUS_PUBLISHED = "published";
    /**
     * 配置状态：已归档。
     */
    public static final String STATUS_ARCHIVED = "archived";
    /**
     * 允许版本化管理的资讯选题配置类型。
     */
    private static final Set<String> SUPPORTED_CONFIG_TYPES = Set.of(
            "heat",
            "dedup",
            "industry",
            "collection",
            "retention",
            "quality"
    );
    /** 批量治理默认单次最大目标数。 */
    private static final int DEFAULT_BATCH_MAX_TARGETS = 500;
    /** 批量治理默认预览有效期，单位秒。 */
    private static final int DEFAULT_BATCH_PREVIEW_TTL_SECONDS = 600;
    /** 批量治理默认执行分片大小。 */
    private static final int DEFAULT_BATCH_CHUNK_SIZE = 50;
    /** 批量治理默认单任务并发度。 */
    private static final int DEFAULT_BATCH_MAX_CONCURRENCY = 1;
    /** 批量治理默认单对象超时，单位秒。 */
    private static final int DEFAULT_BATCH_OBJECT_TIMEOUT_SECONDS = 30;
    /** 批量治理默认任务超时，单位秒。 */
    private static final int DEFAULT_BATCH_JOB_TIMEOUT_SECONDS = 3600;
    /** 批量治理默认最大尝试次数。 */
    private static final int DEFAULT_BATCH_MAX_RETRIES = 2;
    /**
     * 配置版本时间戳格式。
     */
    private static final DateTimeFormatter VERSION_TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");
    /**
     * JSON 处理器，只用于配置 JSON 校验和影响预览结构化输出。
     */
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private final TbInspirationConfigProfileMapper configProfileMapper;

    /**
     * 查询资讯选题基础配置版本列表。
     *
     * @return 配置版本快照列表
     */
    public List<InspirationNewsConfigProfileDTO> listProfiles() {
        return configProfileMapper.selectList(new LambdaQueryWrapper<TbInspirationConfigProfile>()
                        .orderByAsc(TbInspirationConfigProfile::getConfigType)
                        .orderByAsc(TbInspirationConfigProfile::getStatus)
                        .orderByDesc(TbInspirationConfigProfile::getUpdateTime))
                .stream()
                .map(this::toDTO)
                .toList();
    }

    /**
     * 查询指定类型当前已发布配置，不存在时返回 null。
     *
     * @param configType 配置类型
     * @return 当前已发布配置快照
     */
    public InspirationNewsConfigProfileDTO currentPublishedProfile(String configType) {
        String normalizedType = clean(configType);
        if (normalizedType.isBlank()) {
            return null;
        }
        TbInspirationConfigProfile profile = configProfileMapper.selectOne(
                new LambdaQueryWrapper<TbInspirationConfigProfile>()
                        .eq(TbInspirationConfigProfile::getConfigType, normalizedType)
                        .eq(TbInspirationConfigProfile::getStatus, STATUS_PUBLISHED)
                        .orderByDesc(TbInspirationConfigProfile::getPublishedTime)
                        .orderByDesc(TbInspirationConfigProfile::getId)
                        .last("LIMIT 1")
        );
        return profile == null ? null : toDTO(profile);
    }

    /**
     * 读取当前批量治理策略。配置缺失或字段非法时使用受控默认值，返回结果可直接写入 Job 快照。
     *
     * @return 批量治理策略快照
     */
    public InspirationAdminBatchPolicyDTO currentAdminBatchPolicy() {
        InspirationNewsConfigProfileDTO profile = currentPublishedProfile("collection");
        JsonNode root = parseObject(profile == null ? "{}" : profile.getConfigJson());
        JsonNode batch = root.path("adminBatchGovernance");
        return new InspirationAdminBatchPolicyDTO(
                profile == null ? "collection-default" : firstNotBlank(profile.getConfigVersion(), "collection-default"),
                boundedInt(batch, "maxTargets", DEFAULT_BATCH_MAX_TARGETS, 1, 2_000),
                boundedInt(batch, "previewTtlSeconds", DEFAULT_BATCH_PREVIEW_TTL_SECONDS, 60, 3_600),
                boundedInt(batch, "chunkSize", DEFAULT_BATCH_CHUNK_SIZE, 1, 500),
                boundedInt(batch, "maxConcurrency", DEFAULT_BATCH_MAX_CONCURRENCY, 1, 8),
                boundedInt(batch, "objectTimeoutSeconds", DEFAULT_BATCH_OBJECT_TIMEOUT_SECONDS, 5, 300),
                boundedInt(batch, "jobTimeoutSeconds", DEFAULT_BATCH_JOB_TIMEOUT_SECONDS, 300, 86_400),
                boundedInt(batch, "maxRetries", DEFAULT_BATCH_MAX_RETRIES, 1, 5)
        );
    }

    /**
     * 保存资讯选题基础配置草稿。每个配置类型只保留一个当前草稿；重复保存同类型草稿会更新原草稿。
     *
     * @param update 草稿保存请求
     * @return 保存后的草稿版本
     */
    @Transactional(rollbackFor = Exception.class)
    public InspirationNewsConfigProfileDTO saveConfigDraft(InspirationNewsConfigProfileUpdate update) {
        InspirationNewsConfigProfileUpdate safeUpdate = requireUpdate(update);
        TbInspirationConfigProfile draft = findDraftTarget(safeUpdate);
        LocalDateTime now = LocalDateTime.now();
        if (draft == null) {
            draft = new TbInspirationConfigProfile();
            draft.setConfigType(safeUpdate.getConfigType());
            draft.setConfigVersion(firstNotBlank(safeUpdate.getConfigVersion(), draftVersion(safeUpdate.getConfigType(), now)));
            draft.setStatus(STATUS_DRAFT);
            draft.setCreateTime(now);
        }
        draft.setTitle(firstNotBlank(safeUpdate.getTitle(), defaultTitle(safeUpdate.getConfigType())));
        draft.setSummary(clean(safeUpdate.getSummary()));
        draft.setConfigJson(validConfigJson(safeUpdate.getConfigJson()));
        draft.setImpactPreviewJson(buildImpactPreviewJson(safeUpdate.getConfigType(), draft.getConfigJson(), false, ""));
        draft.setChangeReason(clean(safeUpdate.getChangeReason()));
        draft.setOperatorUserId(safeUpdate.getOperatorUserId());
        draft.setPublishedTime(null);
        draft.setArchivedTime(null);
        draft.setRefreshTime(System.currentTimeMillis());
        draft.setUpdateTime(now);
        if (draft.getId() == null) {
            configProfileMapper.insert(draft);
        } else {
            configProfileMapper.updateById(draft);
        }
        return toDTO(draft);
    }

    /**
     * 预览资讯选题基础配置变更影响。该方法不写数据库，只返回配置类型影响范围和风险摘要。
     *
     * @param update 待预览配置
     * @return 影响预览结果
     */
    public InspirationNewsConfigImpactPreviewDTO previewImpact(InspirationNewsConfigProfileUpdate update) {
        InspirationNewsConfigProfileUpdate safeUpdate = requireUpdate(update);
        String configJson = validConfigJson(safeUpdate.getConfigJson());
        String previewJson = buildImpactPreviewJson(safeUpdate.getConfigType(), configJson, false, "");
        return InspirationNewsConfigImpactPreviewDTO.builder()
                .configType(safeUpdate.getConfigType())
                .riskLevel(riskLevel(safeUpdate.getConfigType()))
                .impactPreviewJson(previewJson)
                .build();
    }

    /**
     * 发布草稿配置。发布时会先归档同类型当前生效版本，再把草稿切换为已发布。
     *
     * @param profileId      草稿配置 ID
     * @param operatorUserId 操作用户 ID
     * @return 发布后的配置版本
     */
    @Transactional(rollbackFor = Exception.class)
    public InspirationNewsConfigProfileDTO publishDraft(Long profileId, Long operatorUserId) {
        TbInspirationConfigProfile draft = requireProfile(profileId);
        if (!STATUS_DRAFT.equals(draft.getStatus())) {
            throw new BusinessException(Code.STATUS_ERROR, "只有草稿配置可以发布。");
        }
        LocalDateTime now = LocalDateTime.now();
        archiveCurrentPublished(draft.getConfigType(), now, operatorUserId);
        draft.setStatus(STATUS_PUBLISHED);
        draft.setConfigVersion(publishedVersion(draft.getConfigType(), now));
        draft.setPublishedTime(now);
        draft.setArchivedTime(null);
        draft.setOperatorUserId(operatorUserId);
        draft.setImpactPreviewJson(buildImpactPreviewJson(draft.getConfigType(), draft.getConfigJson(), false, ""));
        draft.setRefreshTime(System.currentTimeMillis());
        draft.setUpdateTime(now);
        configProfileMapper.updateById(draft);
        return toDTO(draft);
    }

    /**
     * 回滚到指定历史配置。回滚不会修改历史行，而是复制目标配置生成新的已发布版本。
     *
     * @param targetProfileId 目标历史配置 ID
     * @param operatorUserId  操作用户 ID
     * @param reason          回滚原因
     * @return 新发布的回滚配置版本
     */
    @Transactional(rollbackFor = Exception.class)
    public InspirationNewsConfigProfileDTO rollbackToProfile(Long targetProfileId, Long operatorUserId, String reason) {
        TbInspirationConfigProfile target = requireProfile(targetProfileId);
        if (STATUS_DRAFT.equals(target.getStatus())) {
            throw new BusinessException(Code.STATUS_ERROR, "不能回滚到草稿配置。");
        }
        LocalDateTime now = LocalDateTime.now();
        archiveCurrentPublished(target.getConfigType(), now, operatorUserId);
        TbInspirationConfigProfile rollback = new TbInspirationConfigProfile();
        rollback.setConfigType(target.getConfigType());
        rollback.setConfigVersion(rollbackVersion(target.getConfigType(), now));
        rollback.setStatus(STATUS_PUBLISHED);
        rollback.setTitle("回滚：" + firstNotBlank(target.getTitle(), defaultTitle(target.getConfigType())));
        rollback.setSummary(target.getSummary());
        rollback.setConfigJson(target.getConfigJson());
        rollback.setImpactPreviewJson(buildImpactPreviewJson(target.getConfigType(), target.getConfigJson(), true, target.getConfigVersion()));
        rollback.setChangeReason(firstNotBlank(reason, "回滚到 " + target.getConfigVersion()));
        rollback.setPublishedTime(now);
        rollback.setOperatorUserId(operatorUserId);
        rollback.setRefreshTime(System.currentTimeMillis());
        rollback.setCreateTime(now);
        rollback.setUpdateTime(now);
        configProfileMapper.insert(rollback);
        return toDTO(rollback);
    }

    private TbInspirationConfigProfile findDraftTarget(InspirationNewsConfigProfileUpdate update) {
        if (update.getProfileId() != null) {
            TbInspirationConfigProfile profile = requireProfile(update.getProfileId());
            if (!STATUS_DRAFT.equals(profile.getStatus())) {
                throw new BusinessException(Code.STATUS_ERROR, "只能编辑草稿配置。");
            }
            if (!profile.getConfigType().equals(update.getConfigType())) {
                throw new BusinessException(Code.STATUS_ERROR, "草稿配置类型不能变更。");
            }
            return profile;
        }
        return configProfileMapper.selectOne(new LambdaQueryWrapper<TbInspirationConfigProfile>()
                .eq(TbInspirationConfigProfile::getConfigType, update.getConfigType())
                .eq(TbInspirationConfigProfile::getStatus, STATUS_DRAFT)
                .last("LIMIT 1"));
    }

    private void archiveCurrentPublished(String configType, LocalDateTime archivedAt, Long operatorUserId) {
        TbInspirationConfigProfile current = configProfileMapper.selectOne(new LambdaQueryWrapper<TbInspirationConfigProfile>()
                .eq(TbInspirationConfigProfile::getConfigType, configType)
                .eq(TbInspirationConfigProfile::getStatus, STATUS_PUBLISHED)
                .last("LIMIT 1"));
        if (current == null) {
            return;
        }
        current.setStatus(STATUS_ARCHIVED);
        current.setArchivedTime(archivedAt);
        current.setOperatorUserId(operatorUserId);
        current.setRefreshTime(System.currentTimeMillis());
        current.setUpdateTime(archivedAt);
        configProfileMapper.updateById(current);
    }

    private TbInspirationConfigProfile requireProfile(Long profileId) {
        if (profileId == null) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED, "配置版本 ID 不能为空。");
        }
        TbInspirationConfigProfile profile = configProfileMapper.selectById(profileId);
        if (profile == null) {
            throw new BusinessException(Code.STATUS_ERROR, "配置版本不存在。");
        }
        return profile;
    }

    private InspirationNewsConfigProfileUpdate requireUpdate(InspirationNewsConfigProfileUpdate update) {
        if (update == null) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED, "配置不能为空。");
        }
        String configType = clean(update.getConfigType());
        if (!SUPPORTED_CONFIG_TYPES.contains(configType)) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED, "不支持的资讯选题配置类型。");
        }
        return InspirationNewsConfigProfileUpdate.builder()
                .profileId(update.getProfileId())
                .configType(configType)
                .configVersion(clean(update.getConfigVersion()))
                .title(clean(update.getTitle()))
                .summary(clean(update.getSummary()))
                .configJson(update.getConfigJson())
                .changeReason(clean(update.getChangeReason()))
                .operatorUserId(update.getOperatorUserId())
                .build();
    }

    private String validConfigJson(String configJson) {
        String raw = firstNotBlank(configJson, "{}");
        try {
            JsonNode node = OBJECT_MAPPER.readTree(raw);
            if (!node.isObject()) {
                throw new BusinessException(Code.PARAM_VERIFY_FAILED, "配置 JSON 必须是对象。");
            }
            return OBJECT_MAPPER.writeValueAsString(node);
        } catch (BusinessException exception) {
            throw exception;
        } catch (Exception exception) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED, "配置 JSON 格式不正确。");
        }
    }

    private JsonNode parseObject(String configJson) {
        try {
            JsonNode node = OBJECT_MAPPER.readTree(firstNotBlank(configJson, "{}"));
            return node != null && node.isObject() ? node : OBJECT_MAPPER.createObjectNode();
        } catch (Exception ignored) {
            return OBJECT_MAPPER.createObjectNode();
        }
    }

    private int boundedInt(JsonNode node, String field, int fallback, int min, int max) {
        if (node == null || !node.isObject() || !node.path(field).canConvertToInt()) {
            return fallback;
        }
        return Math.max(min, Math.min(max, node.path(field).asInt(fallback)));
    }

    private String buildImpactPreviewJson(String configType, String configJson, boolean rollback, String rollbackTargetVersion) {
        try {
            ObjectNode root = OBJECT_MAPPER.createObjectNode();
            root.put("configType", configType);
            root.put("riskLevel", riskLevel(configType));
            root.put("rollback", rollback);
            if (rollbackTargetVersion != null && !rollbackTargetVersion.isBlank()) {
                root.put("rollbackTargetVersion", rollbackTargetVersion);
            }
            root.set("affectedModules", affectedModules(configType));
            root.set("checks", checks(configType));
            root.set("configDigest", digestNode(configJson));
            return OBJECT_MAPPER.writeValueAsString(root);
        } catch (Exception exception) {
            throw new BusinessException(Code.STATUS_ERROR, "配置影响预览生成失败。");
        }
    }

    private ArrayNode affectedModules(String configType) {
        ArrayNode result = OBJECT_MAPPER.createArrayNode();
        List<String> modules = switch (configType) {
            case "heat" -> List.of("前台资讯选题列表排序", "热点详情热度解释", "趋势采样和掉榜衰减");
            case "dedup" -> List.of("多平台聚合展示", "话题详情来源证据", "热点去重候选");
            case "industry" -> List.of("行业筛选", "热点详情分类证据", "人工修正规则");
            case "collection" -> List.of("来源扫描器", "渠道默认采集间隔", "后台补采边界");
            case "retention" -> List.of("公共热点清理", "采集 run 保留", "用户引用保护");
            case "quality" -> List.of("平台列表质量指标", "渠道风险提示", "来源健康评估");
            default -> List.of("资讯选题基础配置");
        };
        modules.forEach(result::add);
        return result;
    }

    private ArrayNode checks(String configType) {
        ArrayNode result = OBJECT_MAPPER.createArrayNode();
        Map<String, String> checks = Map.of(
                "heat", "发布前需要抽样回放平台内排名和多平台共振，确认不会把来源内低热误算成高热。",
                "dedup", "发布前需要抽样检查误合并和漏合并，确认 source occurrence 仍保留。",
                "industry", "发布前需要检查排除词和歧义词，例如汽车健康度不能直接归入医疗。",
                "collection", "发布前需要确认扫描周期只检查到期来源，不代表所有平台同时采集。",
                "retention", "发布前需要确认用户引用快照和用户选题资产不会被公共清理策略删除。",
                "quality", "发布前需要确认封面、发布时间、热度证据覆盖率口径和告警口径一致。"
        );
        result.add(checks.getOrDefault(configType, "发布前需要完成配置影响预览。"));
        return result;
    }

    private ObjectNode digestNode(String configJson) {
        ObjectNode result = OBJECT_MAPPER.createObjectNode();
        try {
            JsonNode node = OBJECT_MAPPER.readTree(firstNotBlank(configJson, "{}"));
            result.put("fieldCount", node.isObject() ? node.size() : 0);
            result.put("hasContent", node.isObject() && node.size() > 0);
        } catch (Exception ignored) {
            result.put("fieldCount", 0);
            result.put("hasContent", false);
        }
        return result;
    }

    private String riskLevel(String configType) {
        return switch (configType) {
            case "heat", "dedup", "retention" -> "high";
            case "industry", "collection" -> "medium";
            default -> "low";
        };
    }

    private String draftVersion(String configType, LocalDateTime now) {
        return configType + "-draft-" + now.format(VERSION_TIME_FORMATTER);
    }

    private String publishedVersion(String configType, LocalDateTime now) {
        return configType + "-v" + now.format(VERSION_TIME_FORMATTER);
    }

    private String rollbackVersion(String configType, LocalDateTime now) {
        return configType + "-rollback-" + now.format(VERSION_TIME_FORMATTER);
    }

    private String defaultTitle(String configType) {
        return switch (configType) {
            case "heat" -> "热度算法";
            case "dedup" -> "聚合去重";
            case "industry" -> "行业分类";
            case "collection" -> "采集节奏";
            case "retention" -> "数据保留";
            case "quality" -> "质量规则";
            default -> "资讯选题配置";
        };
    }

    private InspirationNewsConfigProfileDTO toDTO(TbInspirationConfigProfile source) {
        return InspirationNewsConfigProfileDTO.builder()
                .profileId(source.getId())
                .configType(source.getConfigType())
                .configVersion(source.getConfigVersion())
                .status(source.getStatus())
                .title(source.getTitle())
                .summary(source.getSummary())
                .configJson(source.getConfigJson())
                .impactPreviewJson(source.getImpactPreviewJson())
                .changeReason(source.getChangeReason())
                .publishedTime(source.getPublishedTime())
                .archivedTime(source.getArchivedTime())
                .operatorUserId(source.getOperatorUserId())
                .createTime(source.getCreateTime())
                .updateTime(source.getUpdateTime())
                .build();
    }

    private String firstNotBlank(String value, String fallback) {
        String current = clean(value);
        return current.isBlank() ? fallback : current;
    }

    private String clean(String value) {
        return value == null ? "" : value.trim();
    }
}
