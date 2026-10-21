package com.pip.studio.module.account.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.enums.CreationContentTypeEnum;
import com.pip.studio.common.enums.SocialPlatformCatalogStageEnum;
import com.pip.studio.common.result.PageResponseVO;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.account.entity.TbPlatformScene;
import com.pip.studio.module.account.entity.TbSocialPlatform;
import com.pip.studio.module.account.mapper.TbPlatformSceneMapper;
import com.pip.studio.module.account.mapper.TbSocialPlatformMapper;
import com.pip.studio.module.account.model.dto.PlatformSceneRefDTO;
import com.pip.studio.module.account.model.dto.PlatformContentTypeDTO;
import com.pip.studio.module.account.model.dto.SocialPlatformAdminSummaryDTO;
import com.pip.studio.module.account.model.dto.SocialPlatformCatalogRowDTO;
import com.pip.studio.module.account.model.dto.SocialPlatformRefDTO;
import com.pip.studio.module.account.model.dto.AccountContentPolicy;
import com.pip.studio.module.account.model.form.SocialPlatformContentSaveForm;
import com.pip.studio.module.account.model.form.SocialPlatformConnectionConfigSaveForm;
import com.pip.studio.module.account.model.form.PlatformSceneSaveForm;
import com.pip.studio.module.account.model.form.PlatformSceneEmergencyDisableForm;
import com.pip.studio.module.account.model.form.SocialPlatformSaveForm;
import com.pip.studio.module.account.model.form.PlatformCapabilityControlForm;
import com.pip.studio.module.admin.service.AdminPermissionService;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.publish.service.PlatformDisableImpactQueryService;
import com.pip.studio.module.publish.service.PublishAccountAdminQueryService;
import com.pip.studio.module.user.model.dto.CurrentUserIdentity;
import jakarta.validation.Validator;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Arrays;
import java.util.Objects;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

import static com.pip.studio.common.enums.PlatformDeliveryActionEnum.*;
import static com.pip.studio.common.enums.AdminPermissionEnum.SOCIAL_PLATFORM_CONFIG_EDIT;
import static com.pip.studio.common.enums.AdminPermissionEnum.SOCIAL_PLATFORM_INTEGRATION_EDIT;
import static com.pip.studio.common.enums.AdminPermissionEnum.SOCIAL_PLATFORM_EMERGENCY_DISABLE;
import static com.pip.studio.common.enums.AdminPermissionEnum.SOCIAL_PLATFORM_READ;
import static com.pip.studio.common.enums.SocialPlatformStatusEnum.DISABLED;

/**
 * 发布平台与场景稳定目录。只拥有 account 配置事实，不调用发布协议，
 * 不从灵感来源目录推断发布平台，也不根据名字生成能力。
 */
@Service
public class SocialPlatformCatalogService {
    /** 同步配置事务最多等待 30 秒，包含身份/授权与目录行锁等待。 */
    private static final int TRANSACTION_TIMEOUT_SECONDS = 30;
    /** 目录物理分页最大页容量。 */
    private static final int MAX_PAGE_SIZE = 100;
    /** 首个规则业务版本号。 */
    private static final int FIRST_RULE_VERSION = 1;
    /** 最多两个候选即可判断是否唯一，不能把目录全量加载到创作准备。 */
    private static final int CREATION_CANDIDATE_LIMIT = 2;
    private final TbSocialPlatformMapper platformMapper;
    private final TbPlatformSceneMapper sceneMapper;
    private final AdminPermissionService adminPermissions;
    private final AuditLogService auditLogService;
    private final Validator validator;
    private final PlatformDisableImpactQueryService disableImpactQuery;
    private final PlatformConnectionConfigService connectionConfigs;
    private final PublishAccountAdminQueryService publishQueries;

    @Autowired
    public SocialPlatformCatalogService(TbSocialPlatformMapper platformMapper,
            TbPlatformSceneMapper sceneMapper, AdminPermissionService adminPermissions,
            AuditLogService auditLogService, Validator validator,
            PlatformDisableImpactQueryService disableImpactQuery, PlatformConnectionConfigService connectionConfigs,
            PublishAccountAdminQueryService publishQueries) {
        this.platformMapper = platformMapper;
        this.sceneMapper = sceneMapper;
        this.adminPermissions = adminPermissions;
        this.auditLogService = auditLogService;
        this.validator = validator;
        this.disableImpactQuery = disableImpactQuery;
        this.connectionConfigs = connectionConfigs;
        this.publishQueries = publishQueries;
    }

    /** 保留目录测试及旧构造调用；使用同一参数定义校验器。 */
    public SocialPlatformCatalogService(TbSocialPlatformMapper platformMapper,
            TbPlatformSceneMapper sceneMapper, AdminPermissionService adminPermissions,
            AuditLogService auditLogService, Validator validator, PlatformDisableImpactQueryService disableImpactQuery) {
        this(platformMapper, sceneMapper, adminPermissions, auditLogService, validator, disableImpactQuery,
                new PlatformConnectionConfigService(validator), null);
    }

    /**
     * 兼容既有单元测试和仅验证目录规则的调用方；没有发布模块时不写停用影响摘要。
     */
    public SocialPlatformCatalogService(TbSocialPlatformMapper platformMapper,
            TbPlatformSceneMapper sceneMapper, AdminPermissionService adminPermissions,
            AuditLogService auditLogService, Validator validator) {
        this(platformMapper, sceneMapper, adminPermissions, auditLogService, validator, null);
    }

    /**
     * 分页读取全局发布目录；没有完整规则或凭据，不产生初始化副作用。
     *
     * @param query 平台名称或标识关键字
     * @param page 从 1 开始的页码
     * @param size 每页 1 至 100 条
     * @return 数据库分页结果，目录开关不能当作可提交结论
     */
    public PageResponseVO<SocialPlatformRefDTO> page(String query, int page, int size) {
        requirePage(page, size);
        String keyword = query == null ? "" : query.strip();
        if (keyword.length() > MAX_PAGE_SIZE) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        var wrapper = Wrappers.<TbSocialPlatform>lambdaQuery()
                .and(!keyword.isEmpty(), w -> w.like(TbSocialPlatform::getName, keyword)
                        .or().like(TbSocialPlatform::getPlatformKey, keyword))
                .orderByAsc(TbSocialPlatform::getSortOrder).orderByAsc(TbSocialPlatform::getPlatformKey);
        var result = platformMapper.selectPage(new Page<>(page, size), wrapper);
        return new PageResponseVO<>(result.getRecords().stream().map(this::platformRef).toList(), result.getTotal());
    }

    /**
     * 分页读取后台平台目录及数据库聚合统计；筛选条件在数据库执行。
     *
     * @param query 平台名称或标识关键字
     * @param status 目录状态，可为空
     * @param catalogStage 后台目录阶段，可为空
     * @param contentType 场景内容形式，可为空
     * @param deliveryMode 实际交付通道，可为空
     * @param verificationStatus 验证状态，可为空
     * @param page 从 1 开始的页码
     * @param size 每页 1 至 100 条
     * @return 平台聚合分页
     */
    public PageResponseVO<SocialPlatformCatalogRowDTO> catalogPage(String query, String status,
            String catalogStage, String contentType, String deliveryMode, String verificationStatus, int page, int size) {
        requirePage(page, size);
        String keyword = query == null ? "" : query.strip();
        if (keyword.length() > MAX_PAGE_SIZE || status != null && status.length() > 32
                || catalogStage != null && catalogStage.length() > 32
                || contentType != null && contentType.length() > 32
                || deliveryMode != null && deliveryMode.length() > 32
                || verificationStatus != null && verificationStatus.length() > 32) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        if (contentType != null && !contentType.isBlank()
                && Arrays.stream(CreationContentTypeEnum.values())
                .noneMatch(value -> value.getValue().equals(contentType))) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        if (catalogStage != null && !catalogStage.isBlank()
                && Arrays.stream(SocialPlatformCatalogStageEnum.values())
                .noneMatch(value -> value.getValue().equals(catalogStage))) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        var result = platformMapper.selectCatalogPage(new Page<>(page, size), keyword,
                trimToNull(status), trimToNull(catalogStage), trimToNull(contentType), trimToNull(deliveryMode),
                trimToNull(verificationStatus));
        return new PageResponseVO<>(result.getRecords().stream().map(row -> row.withConnectionConfig(
                connectionConfigs.resolve(row.platformKey(),
                        com.pip.studio.module.account.model.dto.PlatformConnectionConfigSpecDTO.parse(
                                row.connectionConfigJson())))).toList(), result.getTotal());
    }

    /**
     * 在当前目录物理分页之后组合真实场景声明与发布 Owner 的平台统计，并审计全局读取范围。
     *
     * @param actor 后端认证管理员，需显式平台读取职责
     * @param query 可选目录关键字
     * @param status 可选目录状态
     * @param catalogStage 可选目录阶段
     * @param contentType 可选已登记成品形式
     * @param deliveryMode 可选交付通道
     * @param verificationStatus 可选历史验证状态
     * @param page 页码，从 1 开始
     * @param size 页容量，最多 100
     * @return 当前页完整目录摘要与真实统计，不调用第三方或加载作品详情
     */
    @Transactional(rollbackFor = Exception.class)
    public PageResponseVO<SocialPlatformAdminSummaryDTO> catalogPage(CurrentUserIdentity actor, String query,
            String status, String catalogStage, String contentType, String deliveryMode,
            String verificationStatus, int page, int size) {
        adminPermissions.require(actor, SOCIAL_PLATFORM_READ);
        var result = catalogPage(query, status, catalogStage, contentType, deliveryMode, verificationStatus, page, size);
        var keys = result.getRecords().stream().map(SocialPlatformCatalogRowDTO::platformKey).distinct().toList();
        var statistics = publishQueries.platformStatistics(actor, keys);
        var contentTypes = registeredContentTypes(keys);
        var records = result.getRecords().stream().map(row -> new SocialPlatformAdminSummaryDTO(row,
                contentTypes.getOrDefault(row.platformKey(), List.of()), statistics.get(row.platformKey()))).toList();
        auditLogService.recordSystemAction(actor.userId(), "social_platform", 0L, "socialPlatform.catalog.page",
                null, null, "succeeded", String.valueOf(Code.SUCCESS.getCode()), JsonPayloads.objectNode()
                        .put("page", page).put("size", size).put("returnedCount", records.size()));
        return new PageResponseVO<>(records, result.getTotalCount());
    }

    /**
     * 读取指定真实发布平台；无记录时拒绝，不回退微信或灵感目录。
     *
     * @param platformKey 稳定平台标识
     * @return 目录快照
     */
    public SocialPlatformRefDTO platform(String platformKey) {
        TbSocialPlatform row = platformMapper.selectOne(Wrappers.<TbSocialPlatform>lambdaQuery()
                .eq(TbSocialPlatform::getPlatformKey, platformKey));
        if (row == null) {
            throw new BusinessException(Code.SOCIAL_PLATFORM_NOT_FOUND);
        }
        return platformRef(row);
    }

    /**
     * 分页读取一个平台的真实场景；不构造形式和通道的笛卡尔积。
     *
     * @param platformKey 发布平台
     * @param page 页码
     * @param size 每页数量
     * @return 场景快照及总数
     */
    public PageResponseVO<PlatformSceneRefDTO> scenes(String platformKey, int page, int size) {
        return scenes(platformKey, null, page, size);
    }

    /**
     * 对当前有界平台页汇总真实场景已声明的成品形式，包括停用场景；不检查或授予发送能力。
     *
     * @param platformKeys 当前页稳定平台键，最多 100 项；空集合不查询
     * @return 平台键到去重形式的映射，没有场景的平台没有映射项
     */
    public Map<String, List<String>> registeredContentTypes(List<String> platformKeys) {
        if (platformKeys == null || platformKeys.size() > MAX_PAGE_SIZE
                || platformKeys.stream().anyMatch(value -> value == null || !value.matches("[a-z][a-z0-9_]{0,63}"))) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        if (platformKeys.isEmpty()) return Map.of();
        return sceneMapper.selectRegisteredContentTypes(platformKeys.stream().distinct().toList()).stream()
                .collect(Collectors.groupingBy(PlatformContentTypeDTO::platformKey,
                        Collectors.mapping(PlatformContentTypeDTO::contentType, Collectors.toList())));
    }

    /** 按可选成品形式在数据库分页前过滤；不做内存全量截断，不触发连接检查或平台写入。 */
    public PageResponseVO<PlatformSceneRefDTO> scenes(String platformKey, String contentType, int page, int size) {
        requirePage(page, size);
        if (contentType != null && java.util.Arrays.stream(CreationContentTypeEnum.values())
                .noneMatch(value -> value.getValue().equals(contentType))) throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        platform(platformKey);
        var result = sceneMapper.selectFilteredPage(new Page<>(page, size), platformKey, contentType);
        return new PageResponseVO<>(result.getRecords().stream().map(this::sceneRef).toList(), result.getTotal());
    }

    /**
     * 读取场景固定身份及当前生效指针；不会将最新草稿当作生效版本。
     *
     * @param sceneKey 稳定场景标识
     * @return 场景快照
     */
    public PlatformSceneRefDTO scene(String sceneKey) {
        TbPlatformScene row = sceneMapper.selectOne(Wrappers.<TbPlatformScene>lambdaQuery()
                .eq(TbPlatformScene::getSceneKey, sceneKey));
        if (row == null) {
            throw new BusinessException(Code.SOCIAL_PLATFORM_NOT_FOUND);
        }
        return sceneRef(row);
    }

    /**
     * 查询明确平台与目标形式的有限场景候选；恰好一个时调用方仍需检查其规则。
     *
     * @param workspaceId 当前 Workspace
     * @param accountId 目标账号，灰度场景不得向其他账号建议
     * @param platformKey 真实发布平台键
     * @param contentType 目标形式，不是灵感类型
     * @param presentationSubtype 可选表现子型
     * @return 最多两个已开放且有规则指针的候选；不代表授权或发送资格
     */
    public List<PlatformSceneRefDTO> creationCandidates(Long workspaceId, Long accountId, String platformKey,
            CreationContentTypeEnum contentType, String presentationSubtype) {
        if (workspaceId == null || workspaceId <= 0 || accountId == null || accountId <= 0
                || platformKey == null || platformKey.isBlank() || contentType == null) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        return sceneMapper.selectCreationCandidates(platformKey, workspaceId, accountId,
                contentType.getValue(), presentationSubtype,
                CREATION_CANDIDATE_LIMIT).stream().map(this::sceneRef).toList();
    }

    /**
     * 配置人员创建停用平台或按 CAS 更新名称；开关必须保持原值，开放/停用走独立治理动作。
     *
     * @param actor 服务端认证的全局管理员
     * @param form 平台元数据及更新期望版本
     * @return 保存后的目录快照
     */
    @Transactional(rollbackFor = Exception.class, timeout = TRANSACTION_TIMEOUT_SECONDS)
    public SocialPlatformRefDTO savePlatform(CurrentUserIdentity actor, SocialPlatformSaveForm form) {
        adminPermissions.require(actor, SOCIAL_PLATFORM_READ, SOCIAL_PLATFORM_CONFIG_EDIT);
        requireForm(form);
        if (form.connectionConfig() != null) {
            adminPermissions.require(actor, SOCIAL_PLATFORM_INTEGRATION_EDIT);
            connectionConfigs.validate(form.connectionConfig());
        }
        TbSocialPlatform row = platformMapper.selectOne(Wrappers.<TbSocialPlatform>lambdaQuery()
                .eq(TbSocialPlatform::getPlatformKey, form.platformKey()));
        boolean creating = row == null;
        requireVersion(creating ? null : row.getVersion(), form.expectedVersion());
        String integrationStrategy = form.integrationStrategy() == null || form.integrationStrategy().isBlank()
                ? "newChannel" : form.integrationStrategy();
        if (!creating && form.integrationStrategy() != null && !form.integrationStrategy().isBlank()) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED, "已有平台不能重新选择新增接入策略");
        }
        if (creating ? form.status() != DISABLED || form.allowAddAccount() || form.allowPrepare() || form.allowSubmit()
                : !Objects.equals(row.getStatus(), form.status().getValue())
                    || !Objects.equals(row.getAllowAddAccount(), form.allowAddAccount())
                    || !Objects.equals(row.getAllowPrepare(), form.allowPrepare())
                    || !Objects.equals(row.getAllowSubmit(), form.allowSubmit())) {
            throw new BusinessException(Code.PLATFORM_CONTROL_ACTION_REQUIRED);
        }
        String beforeName = creating ? null : row.getName();
        if (creating) {
            row = new TbSocialPlatform();
            row.setPlatformKey(form.platformKey());
            row.setCreateUserId(actor.userId());
            row.setVersion(0L);
        }
        row.setName(form.name().strip());
        if (creating) {
            row.setStatus(DISABLED.getValue());
            row.setAllowAddAccount(false);
            row.setAllowPrepare(false);
            row.setAllowSubmit(false);
            row.setCatalogStage("recordOnly".equals(integrationStrategy)
                    ? SocialPlatformCatalogStageEnum.RECORDABLE.getValue()
                    : SocialPlatformCatalogStageEnum.PREPARING.getValue());
        }
        row.setOfficialSite(normalizeReference(form.officialSite(), "平台官网"));
        row.setDocumentationUrl(normalizeReference(form.documentationUrl(), "官方文档"));
        row.setServiceRegion(trimToNull(form.serviceRegion()));
        row.setDescription(trimToNull(form.description()));
        row.setLogoUrl(normalizeReference(form.logoUrl(), "Logo"));
        if (form.connectionConfig() != null) {
            applyConnectionConfig(row, form.connectionConfig(), creating);
        } else if (creating) {
            row.setConnectionConfigJson(JsonPayloads.toJsonString(
                    com.pip.studio.module.account.model.dto.PlatformConnectionConfigSpecDTO.empty()));
            row.setConnectionConfigVersion(1L);
        }
        if (form.sortOrder() != null || creating) row.setSortOrder(form.sortOrder() == null ? 0 : form.sortOrder());
        if (creating) {
            row.setContentTypesJson("[]");
            row.setContentDefaultsJson("{}");
        }
        if (creating) row.setDisabledReason(null);
        row.setUpdateUserId(actor.userId());
        try {
            int affected = creating ? platformMapper.insert(row) : platformMapper.updateById(row);
            requireUpdated(affected);
        } catch (DuplicateKeyException e) {
            throw new BusinessException(Code.SOCIAL_PLATFORM_DUPLICATE);
        }
        auditLogService.recordSystemAction(actor.userId(), "social_platform", row.getId(),
                "socialPlatform.save", creating ? "missing" : "existing", row.getStatus(), "succeeded",
                String.valueOf(Code.SUCCESS.getCode()), JsonPayloads.objectNode().put("platformKey", row.getPlatformKey())
                        .put("beforeName", beforeName).put("afterName", row.getName())
                        .put("integrationStrategy", integrationStrategy)
                        .put("expectedVersion", form.expectedVersion()).put("version", row.getVersion())
                        .put("reason", form.reason() == null || form.reason().isBlank() ? "维护平台基本信息" : form.reason().strip()));
        return platformRef(row);
    }

    /** 只保存平台登记形式和建议默认；账号覆盖、对接及发布能力保持各自 Owner。 */
    @Transactional(rollbackFor = Exception.class, timeout = TRANSACTION_TIMEOUT_SECONDS)
    public SocialPlatformRefDTO saveContent(CurrentUserIdentity actor, SocialPlatformContentSaveForm form) {
        adminPermissions.require(actor, SOCIAL_PLATFORM_READ, SOCIAL_PLATFORM_CONFIG_EDIT);
        requireForm(form);
        var row = platformMapper.lockByPlatformKey(form.platformKey());
        if (row == null) throw new BusinessException(Code.SOCIAL_PLATFORM_NOT_FOUND);
        requireVersion(row.getVersion(), form.expectedVersion());
        var declared = AccountContentPolicy.normalizeTypes(form.declaredContentTypes(), Code.PARAM_VERIFY_FAILED);
        var defaults = AccountContentPolicy.normalizeDefaults(form.contentDefaults());
        if (defaults != null && (!validator.validate(defaults).isEmpty()
                || defaults.article() != null && !declared.contains("article")
                || defaults.image() != null && !declared.contains("image")
                || defaults.video() != null && !declared.contains("video")
                || defaults.audio() != null && !declared.contains("audio"))) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED, "创作建议只能配置已登记的投放形式");
        }
        var scenes = sceneMapper.selectList(Wrappers.<TbPlatformScene>lambdaQuery()
                .eq(TbPlatformScene::getPlatformKey, row.getPlatformKey()));
        if (scenes.stream().anyMatch(scene -> (!Boolean.TRUE.equals(scene.getDisabled()) || scene.getCanaryRuleBundleId() != null)
                && !declared.contains(scene.getContentType()))) {
            throw new BusinessException(Code.PLATFORM_RULE_INVALID, "请先关闭仍使用该投放形式的场景或灰度规则");
        }
        row.setContentTypesJson(JsonPayloads.toJsonString(declared));
        row.setContentDefaultsJson(defaults == null ? "{}" : JsonPayloads.toJsonString(defaults));
        row.setUpdateUserId(actor.userId());
        requireUpdated(platformMapper.updateById(row));
        auditLogService.recordSystemAction(actor.userId(), "social_platform", row.getId(),
                "socialPlatform.content.save", null, "saved", "succeeded", String.valueOf(Code.SUCCESS.getCode()),
                JsonPayloads.objectNode().put("platformKey", row.getPlatformKey())
                        .put("expectedVersion", form.expectedVersion()).put("reason", (form.reason() == null || form.reason().isBlank() ? "维护平台配置" : form.reason().strip())));
        return platformRef(row);
    }

    /** 独立维护无秘密表单定义，防止多页签保存全量资料时丢失另一区域的值。 */
    @Transactional(rollbackFor = Exception.class, timeout = TRANSACTION_TIMEOUT_SECONDS)
    public SocialPlatformRefDTO saveConnectionConfig(CurrentUserIdentity actor, SocialPlatformConnectionConfigSaveForm form) {
        adminPermissions.require(actor, SOCIAL_PLATFORM_READ, SOCIAL_PLATFORM_CONFIG_EDIT, SOCIAL_PLATFORM_INTEGRATION_EDIT);
        requireForm(form);
        connectionConfigs.validate(form.connectionConfig());
        var row = platformMapper.lockByPlatformKey(form.platformKey());
        if (row == null) throw new BusinessException(Code.SOCIAL_PLATFORM_NOT_FOUND);
        requireVersion(row.getVersion(), form.expectedVersion());
        applyConnectionConfig(row, form.connectionConfig(), false);
        row.setUpdateUserId(actor.userId());
        requireUpdated(platformMapper.updateById(row));
        auditLogService.recordSystemAction(actor.userId(), "social_platform", row.getId(),
                "socialPlatform.connectionConfig.save", null, "saved", "succeeded", String.valueOf(Code.SUCCESS.getCode()),
                JsonPayloads.objectNode().put("platformKey", row.getPlatformKey())
                        .put("connectionConfigVersion", row.getConnectionConfigVersion()).put("reason", (form.reason() == null || form.reason().isBlank() ? "维护平台配置" : form.reason().strip())));
        return platformRef(row);
    }

    private void applyConnectionConfig(TbSocialPlatform row,
            com.pip.studio.module.account.model.dto.PlatformConnectionConfigSpecDTO next, boolean creating) {
        var previous = com.pip.studio.module.account.model.dto.PlatformConnectionConfigSpecDTO.parse(row.getConnectionConfigJson());
        long version = row.getConnectionConfigVersion() == null ? 1 : row.getConnectionConfigVersion();
        if (version < 1 || version == Long.MAX_VALUE) throw new BusinessException(Code.PLATFORM_VERSION_CONFLICT);
        if (!creating && !connectionConfigs.definitionHash(previous).equals(connectionConfigs.definitionHash(next))) version++;
        row.setConnectionConfigVersion(version);
        row.setConnectionConfigJson(JsonPayloads.toJsonString(next));
    }

    /** 更新平台目录启停；停用关闭入口和投递开关，再启用只开放账号配置，发布仍受原规则约束。 */
    @Transactional(rollbackFor = Exception.class, timeout = TRANSACTION_TIMEOUT_SECONDS)
    public SocialPlatformRefDTO setEnabled(CurrentUserIdentity actor,
            com.pip.studio.module.account.model.form.SocialPlatformEnabledForm form) {
        adminPermissions.require(actor, SOCIAL_PLATFORM_READ, SOCIAL_PLATFORM_CONFIG_EDIT);
        requireForm(form);
        TbSocialPlatform row = platformMapper.lockByPlatformKey(form.platformKey());
        if (row == null || !Objects.equals(row.getVersion(), form.expectedVersion()))
            throw new BusinessException(Code.PLATFORM_VERSION_CONFLICT);
        String before = row.getStatus();
        row.setStatus(form.enabled() ? com.pip.studio.common.enums.SocialPlatformStatusEnum.ACTIVE.getValue() : DISABLED.getValue());
        row.setAllowAddAccount(form.enabled());
        if (!form.enabled() || DISABLED.getValue().equals(before)) {
            row.setAllowPrepare(false);
            row.setAllowSubmit(false);
            row.setCatalogStage(SocialPlatformCatalogStageEnum.RECORDABLE.getValue());
        }
        if (form.enabled() && SocialPlatformCatalogStageEnum.PREPARING.getValue().equals(row.getCatalogStage()))
            row.setCatalogStage(SocialPlatformCatalogStageEnum.RECORDABLE.getValue());
        row.setDisabledReason(form.enabled() ? null : "管理员停用平台");
        row.setUpdateUserId(actor.userId());
        requireUpdated(platformMapper.updateById(row));
        auditLogService.recordSystemAction(actor.userId(), "social_platform", row.getId(), "socialPlatform.directory.enabled",
            before, row.getStatus(), "succeeded", String.valueOf(Code.SUCCESS.getCode()),
            JsonPayloads.objectNode().put("platformKey", row.getPlatformKey()).put("enabled", form.enabled()));
        return platformRef(row);
    }

    /**
     * 独立更新平台目录阶段和账号/准备/提交开关；仅记录可安全开放账号，不改变规则和发布事实。
     *
     * @param actor 当前认证的全局管理员
     * @param form 已读取的平台 CAS、阶段、开关和原因
     * @return 更新后的平台目录快照
     */
    @Transactional(rollbackFor = Exception.class, timeout = TRANSACTION_TIMEOUT_SECONDS)
    public SocialPlatformRefDTO controlCapabilities(CurrentUserIdentity actor, PlatformCapabilityControlForm form) {
        adminPermissions.require(actor, SOCIAL_PLATFORM_READ, SOCIAL_PLATFORM_CONFIG_EDIT);
        requireForm(form);
        TbSocialPlatform row = platformMapper.lockByPlatformKey(form.platformKey());
        if (row == null || !Objects.equals(row.getVersion(), form.expectedVersion())) {
            throw new BusinessException(Code.PLATFORM_VERSION_CONFLICT);
        }
        String stage = form.catalogStage().getValue();
        String beforeStatus = row.getStatus();
        boolean openingRecordsOnly = DISABLED.getValue().equals(beforeStatus)
                && form.catalogStage() == SocialPlatformCatalogStageEnum.RECORDABLE
                && form.allowAddAccount() && !form.allowPrepare() && !form.allowSubmit()
                && Boolean.FALSE.equals(row.getAllowPrepare()) && Boolean.FALSE.equals(row.getAllowSubmit());
        if (form.allowPrepare() && !com.pip.studio.common.enums.SocialPlatformStatusEnum.ACTIVE.getValue()
                .equals(row.getStatus())) {
            throw new BusinessException(Code.PLATFORM_CONTROL_ACTION_REQUIRED, "平台未开放，不能允许准备发布包");
        }
        if (form.allowSubmit() && (!form.allowPrepare()
                || !com.pip.studio.common.enums.SocialPlatformStatusEnum.ACTIVE.getValue().equals(row.getStatus()))) {
            throw new BusinessException(Code.PLATFORM_CONTROL_ACTION_REQUIRED, "提交能力必须依赖已开放的准备能力");
        }
        if (SocialPlatformCatalogStageEnum.DELIVERABLE.getValue().equals(stage)
                && (!form.allowPrepare() || !form.allowSubmit())) {
            throw new BusinessException(Code.PLATFORM_CONTROL_ACTION_REQUIRED, "可交付阶段必须同时允许准备和提交");
        }
        if (SocialPlatformCatalogStageEnum.CONNECTABLE.getValue().equals(stage)
                && !form.allowAddAccount()) {
            throw new BusinessException(Code.PLATFORM_CONTROL_ACTION_REQUIRED, "可连接阶段必须允许记录账号");
        }
        if (!com.pip.studio.common.enums.SocialPlatformStatusEnum.ACTIVE.getValue().equals(row.getStatus())
                && (form.allowAddAccount() || form.allowPrepare() || form.allowSubmit()) && !openingRecordsOnly) {
            throw new BusinessException(Code.PLATFORM_CONTROL_ACTION_REQUIRED, "停用平台不能开放运行能力");
        }
        String before = row.getCatalogStage() == null ? SocialPlatformCatalogStageEnum.PREPARING.getValue()
                : row.getCatalogStage();
        if (openingRecordsOnly) row.setStatus(com.pip.studio.common.enums.SocialPlatformStatusEnum.ACTIVE.getValue());
        row.setCatalogStage(stage);
        row.setAllowAddAccount(form.allowAddAccount());
        row.setAllowPrepare(form.allowPrepare());
        row.setAllowSubmit(form.allowSubmit());
        row.setDisabledReason(trimToNull(form.disabledReason()));
        row.setUpdateUserId(actor.userId());
        if (platformMapper.updateById(row) != 1) {
            throw new BusinessException(Code.PLATFORM_VERSION_CONFLICT);
        }
        auditLogService.recordSystemAction(actor.userId(), "social_platform", row.getId(),
                "socialPlatform.capabilities.control", before, stage, "succeeded",
                String.valueOf(Code.SUCCESS.getCode()), JsonPayloads.objectNode()
                        .put("platformKey", row.getPlatformKey()).put("expectedVersion", form.expectedVersion())
                        .put("beforeStatus", beforeStatus).put("afterStatus", row.getStatus())
                        .put("openingRecordsOnly", openingRecordsOnly)
                        .put("catalogStage", stage).put("allowAddAccount", form.allowAddAccount())
                        .put("allowPrepare", form.allowPrepare()).put("allowSubmit", form.allowSubmit())
                        .put("reason", form.reason().strip()));
        return platformRef(row);
    }

    /**
     * 管理员创建稳定场景或仅更新名称；平台、成品形式、子型、通道和动作创建后不可变。
     * 新场景保持停用且没有生效规则，只能由后续验证治理流程开放。
     *
     * @param actor 服务端认证管理员
     * @param form 场景参数及期望版本
     * @return 保存后的场景
     */
    @Transactional(rollbackFor = Exception.class, timeout = TRANSACTION_TIMEOUT_SECONDS)
    public PlatformSceneRefDTO saveScene(CurrentUserIdentity actor, PlatformSceneSaveForm form) {
        adminPermissions.require(actor, SOCIAL_PLATFORM_READ, SOCIAL_PLATFORM_CONFIG_EDIT);
        requireForm(form);
        platform(form.platformKey());
        if (!form.sceneKey().startsWith(form.platformKey() + ".")
                || form.deliveryAction().getDeliveryMode() != form.deliveryMode()) {
            throw new BusinessException(Code.PLATFORM_RULE_INVALID, "场景身份或交付组合不合法");
        }
        TbPlatformScene row = sceneMapper.lockBySceneKey(form.sceneKey());
        boolean creating = row == null;
        requireVersion(creating ? null : row.getVersion(), form.expectedVersion());
        String beforeName = creating ? null : row.getName();
        if (creating) {
            row = new TbPlatformScene();
            row.setPlatformKey(form.platformKey());
            row.setSceneKey(form.sceneKey());
            row.setContentType(form.contentType().getValue());
            row.setPresentationSubtype(form.presentationSubtype());
            row.setDeliveryMode(form.deliveryMode().getValue());
            row.setDeliveryAction(form.deliveryAction().getValue());
            row.setDisabled(true);
            row.setEmergencyDisabled(false);
            row.setNextVersionNo(FIRST_RULE_VERSION);
            row.setCreateUserId(actor.userId());
            row.setVersion(0L);
        } else if (!Objects.equals(row.getPlatformKey(), form.platformKey())
                || !Objects.equals(row.getContentType(), form.contentType().getValue())
                || !Objects.equals(row.getPresentationSubtype(), form.presentationSubtype())
                || !Objects.equals(row.getDeliveryMode(), form.deliveryMode().getValue())
                || !Objects.equals(row.getDeliveryAction(), form.deliveryAction().getValue())) {
            throw new BusinessException(Code.PLATFORM_RULE_INVALID, "场景固定身份不能改写");
        }
        row.setName(form.name().strip());
        row.setUpdateUserId(actor.userId());
        try {
            requireUpdated(creating ? sceneMapper.insert(row) : sceneMapper.updateById(row));
        } catch (DuplicateKeyException e) {
            throw new BusinessException(Code.SOCIAL_PLATFORM_DUPLICATE);
        }
        auditLogService.recordSystemAction(actor.userId(), "platform_scene", row.getId(),
                "socialPlatform.scene.save", creating ? "missing" : "existing", "saved", "succeeded",
                String.valueOf(Code.SUCCESS.getCode()), JsonPayloads.objectNode().put("sceneKey", row.getSceneKey())
                        .put("beforeName", beforeName).put("afterName", row.getName())
                        .put("expectedVersion", form.expectedVersion()).put("version", row.getVersion())
                        .put("reason", form.reason()));
        return sceneRef(row);
    }

    /**
     * 授权值班人员单向紧急停用已开放的明确场景。持有场景行锁并核对 CAS 后写入，
     * 使后续准备、确认和每次外部提交前的实时资格查询拒绝此场景；不删除历史回执。
     *
     * @param actor 当前认证管理员，需同时拥有读取与紧急停用职责
     * @param form 已查看场景版本及操作原因
     * @return 停用后的场景快照；不自动恢复或更改规则版本
     */
    @Transactional(rollbackFor = Exception.class, timeout = TRANSACTION_TIMEOUT_SECONDS)
    public PlatformSceneRefDTO emergencyDisable(CurrentUserIdentity actor, PlatformSceneEmergencyDisableForm form) {
        adminPermissions.require(actor, SOCIAL_PLATFORM_READ, SOCIAL_PLATFORM_EMERGENCY_DISABLE);
        requireForm(form);
        TbPlatformScene row = sceneMapper.lockBySceneKey(form.sceneKey());
        if (row == null) {
            throw new BusinessException(Code.SOCIAL_PLATFORM_NOT_FOUND);
        }
        requireVersion(row.getVersion(), form.expectedVersion());
        if (Boolean.TRUE.equals(row.getEmergencyDisabled())) {
            throw new BusinessException(Code.PLATFORM_VERSION_CONFLICT, "场景已紧急停用，请重新读取");
        }
        row.setDisabled(true);
        row.setEmergencyDisabled(true);
        row.setUpdateUserId(actor.userId());
        requireUpdated(sceneMapper.updateById(row));
        auditLogService.recordSystemAction(actor.userId(), "platform_scene", row.getId(),
                "socialPlatform.scene.emergencyDisable", "notEmergencyDisabled", "emergencyDisabled", "succeeded",
                String.valueOf(Code.SUCCESS.getCode()), JsonPayloads.objectNode()
                        .put("sceneKey", row.getSceneKey()).put("platformKey", row.getPlatformKey())
                        .put("ruleBundleId", row.getCurrentRuleBundleId())
                        .put("expectedVersion", form.expectedVersion()).put("version", row.getVersion())
                        .put("reason", form.reason().strip()));
        return sceneRef(row);
    }

    /**
     * 旧发布链路在第三方草稿提交前权威复核显式熔断标记。种子场景的普通 disabled
     * 只代表新规则未生效，不阻断已运行的旧微信草稿；缺失场景或读取失败必须拒绝。
     *
     * @param sceneKey 固定平台场景键，不从租户输入推断
     */
    public void requireLegacySubmissionAllowed(String sceneKey) {
        PlatformSceneRefDTO target = scene(sceneKey);
        SocialPlatformRefDTO platform = platform(target.platformKey());
        if (target.emergencyDisabled()) {
            throw new BusinessException(Code.PLATFORM_SCENE_EMERGENCY_DISABLED);
        }
        if (!com.pip.studio.common.enums.SocialPlatformStatusEnum.ACTIVE.getValue().equals(platform.status())
                || !platform.allowSubmit()) {
            throw new BusinessException(Code.PLATFORM_CONTROL_ACTION_REQUIRED, "当前平台已暂停提交");
        }
    }

    private SocialPlatformRefDTO platformRef(TbSocialPlatform row) {
        return new SocialPlatformRefDTO(row.getId(), row.getPlatformKey(), row.getName(), row.getStatus(),
                Boolean.TRUE.equals(row.getAllowAddAccount()), Boolean.TRUE.equals(row.getAllowPrepare()),
                Boolean.TRUE.equals(row.getAllowSubmit()), row.getVersion(), row.getOfficialSite(),
                row.getDocumentationUrl(), row.getServiceRegion(), row.getDescription(), row.getLogoUrl(),
                row.getDisabledReason(), row.getDisabledImpactJson(),
                row.getCatalogStage() == null ? SocialPlatformCatalogStageEnum.PREPARING.getValue()
                        : row.getCatalogStage(),
                connectionConfigs.resolve(row.getPlatformKey(),
                        com.pip.studio.module.account.model.dto.PlatformConnectionConfigSpecDTO.parse(row.getConnectionConfigJson())),
                AccountContentPolicy.types(row.getContentTypesJson(), false),
                AccountContentPolicy.readDefaults(row.getContentDefaultsJson()), row.getSortOrder() == null ? 0 : row.getSortOrder(),
                row.getConnectionConfigVersion() == null ? 1L : row.getConnectionConfigVersion());
    }

    /** 规范化后台登记的公开资料引用，禁止把任意脚本或请求模板写入平台目录。 */
    private String normalizeReference(String value, String label) {
        String normalized = trimToNull(value);
        if (normalized == null) return null;
        String lower = normalized.toLowerCase(Locale.ROOT);
        if (!lower.startsWith("https://") && !lower.startsWith("minio://")) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED, label + "必须使用 HTTPS 或受控对象存储引用");
        }
        return normalized;
    }

    /** 空白文本统一为 null，避免平台资料出现不可搜索的空格值。 */
    private String trimToNull(String value) {
        if (value == null) return null;
        String normalized = value.strip();
        return normalized.isEmpty() ? null : normalized;
    }

    private PlatformSceneRefDTO sceneRef(TbPlatformScene row) {
        var action = Arrays.stream(values()).filter(value -> value.getValue().equals(row.getDeliveryAction()))
                .findFirst().orElseThrow(() -> new BusinessException(Code.PLATFORM_RULE_INVALID));
        if (!action.getDeliveryMode().getValue().equals(row.getDeliveryMode())) {
            throw new BusinessException(Code.PLATFORM_RULE_INVALID);
        }
        return new PlatformSceneRefDTO(row.getId(), row.getPlatformKey(), row.getSceneKey(), row.getName(),
                row.getContentType(), row.getPresentationSubtype(), row.getDeliveryMode(), row.getDeliveryAction(),
                action.getSuccessMeaning(), row.getCurrentRuleBundleId(), row.getCanaryRuleBundleId(),
                Boolean.TRUE.equals(row.getDisabled()),
                Boolean.TRUE.equals(row.getEmergencyDisabled()), row.getVersion());
    }

    private void requireForm(Object form) {
        if (form == null || !validator.validate(form).isEmpty()) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
    }

    private void requirePage(int page, int size) {
        if (page < 1 || size < 1 || size > MAX_PAGE_SIZE) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
    }

    private void requireVersion(Long actual, Long expected) {
        if (actual == null ? expected != null : !actual.equals(expected)) {
            throw new BusinessException(Code.PLATFORM_VERSION_CONFLICT);
        }
    }

    private void requireUpdated(int affected) {
        if (affected != 1) {
            throw new BusinessException(Code.PLATFORM_VERSION_CONFLICT);
        }
    }
}
