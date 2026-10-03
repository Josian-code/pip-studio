package com.pip.studio.module.account.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.result.PageResponseVO;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.account.entity.TbPlatformStyleTemplate;
import com.pip.studio.module.account.mapper.TbPlatformStyleTemplateMapper;
import com.pip.studio.module.account.model.dto.PlatformStyleTemplateDTO;
import com.pip.studio.module.account.model.form.PlatformStyleTemplateSaveForm;
import com.pip.studio.module.admin.service.AdminPermissionService;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.user.model.dto.CurrentUserIdentity;
import com.pip.studio.module.publish.service.adapter.PublishAdapterRegistry;
import jakarta.validation.Validator;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import static com.pip.studio.common.enums.AdminPermissionEnum.SOCIAL_PLATFORM_RESOURCE_EDIT;
import static com.pip.studio.common.enums.AdminPermissionEnum.SOCIAL_PLATFORM_READ;

/** 平台场景样式模板后台 Owner；模板只保存受限 JSON，不执行任意 HTML/CSS/脚本。 */
@Service
@RequiredArgsConstructor
public class PlatformStyleTemplateAdminService {
    private static final int MAX_PAGE_SIZE = 100;
    private final TbPlatformStyleTemplateMapper mapper;
    private final SocialPlatformCatalogService catalogService;
    private final AdminPermissionService permissions;
    private final AuditLogService audit;
    private final Validator validator;
    private final PlatformStyleTemplateSchemaService schemaService;
    private final PublishAdapterRegistry adapters;

    /** 分页查询平台场景样式模板。 */
    public PageResponseVO<PlatformStyleTemplateDTO> page(CurrentUserIdentity actor, String sceneKey, int page, int size) {
        permissions.require(actor, SOCIAL_PLATFORM_READ);
        if (sceneKey == null || sceneKey.isBlank() || page < 1 || size < 1 || size > MAX_PAGE_SIZE) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        catalogService.scene(sceneKey);
        var result = mapper.selectPage(new Page<>(page, size), Wrappers.<TbPlatformStyleTemplate>lambdaQuery()
                .eq(TbPlatformStyleTemplate::getSceneKey, sceneKey)
                .orderByAsc(TbPlatformStyleTemplate::getTemplateKey)
                .orderByDesc(TbPlatformStyleTemplate::getTemplateVersion));
        return new PageResponseVO<>(result.getRecords().stream().map(this::toDto).toList(), result.getTotal());
    }

    /** 保存模板版本；同一模板键版本不可原地覆盖，已确认包只引用冻结版本。 */
    @Transactional(rollbackFor = Exception.class)
    public PlatformStyleTemplateDTO save(CurrentUserIdentity actor, PlatformStyleTemplateSaveForm form) {
        permissions.require(actor, SOCIAL_PLATFORM_READ, SOCIAL_PLATFORM_RESOURCE_EDIT);
        if (form == null || !validator.validate(form).isEmpty()) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        var scene = catalogService.scene(form.sceneKey());
        if (!form.platformKey().equals(scene.platformKey()) || !form.contentType().getValue().equals(scene.contentType())) {
            throw new BusinessException(Code.PLATFORM_RULE_INVALID, "模板与场景身份不一致");
        }
        if (form.maxAdapterVersion() < form.minAdapterVersion()) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED, "适配器版本范围无效");
        }
        var descriptor = adapters.descriptor(form.adapterKey().strip());
        if (descriptor == null || descriptor.combinations().stream().noneMatch(combination ->
                combination.platformKeys().contains(form.platformKey())
                        && combination.contentType() == form.contentType()
                        && combination.presentationSubtype().equals(scene.presentationSubtype())
                        && descriptor.version() >= form.minAdapterVersion()
                        && descriptor.version() <= form.maxAdapterVersion())) {
            throw new BusinessException(Code.PLATFORM_RULE_INVALID, "样式模板未绑定当前平台场景的已部署适配器");
        }
        String normalizedSchema = schemaService.normalize(form.schemaJson(), form.contentType().getValue());
        requireObjectOrEmpty(form.previewJson(), "模板预览");
        TbPlatformStyleTemplate row = form.templateId() == null ? new TbPlatformStyleTemplate() : mapper.selectById(form.templateId());
        if (form.templateId() != null && row == null) {
            throw new BusinessException(Code.PLATFORM_RULE_NOT_FOUND, "样式模板不存在");
        }
        if (row.getId() != null && (!form.sceneKey().equals(row.getSceneKey())
                || !form.platformKey().equals(row.getPlatformKey())
                || !form.templateKey().equals(row.getTemplateKey())
                || !form.templateVersion().equals(row.getTemplateVersion()))) {
            throw new BusinessException(Code.PLATFORM_RULE_INVALID, "样式模板版本身份不能修改");
        }
        boolean creating = row.getId() == null;
        if (!creating && (form.expectedVersion() == null || !form.expectedVersion().equals(row.getVersion()))) {
            throw new BusinessException(Code.PLATFORM_VERSION_CONFLICT);
        }
        if (creating) {
            row.setPlatformKey(form.platformKey().strip());
            row.setSceneKey(form.sceneKey().strip());
            row.setContentType(form.contentType().getValue());
            row.setTemplateKey(form.templateKey().strip());
            row.setTemplateVersion(form.templateVersion());
            row.setCreateUserId(actor.userId());
            row.setVersion(0L);
        } else if (!normalizedSchema.equals(row.getSchemaJson())
                || !normalizeJson(form.previewJson(), "{}").equals(row.getPreviewJson())
                || !form.adapterKey().equals(row.getAdapterKey())
                || !form.minAdapterVersion().equals(row.getMinAdapterVersion())
                || !form.maxAdapterVersion().equals(row.getMaxAdapterVersion())) {
            throw new BusinessException(Code.PLATFORM_RULE_INVALID,
                    "样式模板版本不可原地修改，请以新模板版本追加");
        }
        row.setSchemaJson(normalizedSchema);
        row.setPreviewJson(normalizeJson(form.previewJson(), "{}"));
        row.setAdapterKey(form.adapterKey().strip());
        row.setMinAdapterVersion(form.minAdapterVersion());
        row.setMaxAdapterVersion(form.maxAdapterVersion());
        row.setStatus(form.status().strip());
        row.setUpdateUserId(actor.userId());
        int affected = creating ? mapper.insert(row) : mapper.updateById(row);
        if (affected != 1) throw new BusinessException(Code.PLATFORM_VERSION_CONFLICT);
        audit.recordSystemAction(actor.userId(), "platform_style_template", row.getId(),
                "socialPlatform.styleTemplate.save", creating ? "missing" : "existing", row.getStatus(),
                "succeeded", String.valueOf(Code.SUCCESS.getCode()),
                JsonPayloads.objectNode().put("sceneKey", row.getSceneKey())
                        .put("templateKey", row.getTemplateKey()).put("templateVersion", row.getTemplateVersion())
                        .put("reason", form.reason()));
        return toDto(row);
    }

    private PlatformStyleTemplateDTO toDto(TbPlatformStyleTemplate row) {
        return new PlatformStyleTemplateDTO(row.getId(), row.getPlatformKey(), row.getSceneKey(),
                row.getContentType(), row.getTemplateKey(), row.getTemplateVersion(), row.getSchemaJson(),
                row.getPreviewJson(), row.getAdapterKey(), row.getMinAdapterVersion(), row.getMaxAdapterVersion(),
                row.getStatus(), row.getVersion());
    }

    private void requireObject(String value, String label) {
        var node = JsonPayloads.parseJson(value);
        if (node == null || !node.isObject()) throw new BusinessException(Code.PARAM_VERIFY_FAILED, label + "必须是 JSON 对象");
    }

    private void requireObjectOrEmpty(String value, String label) {
        if (value == null || value.isBlank()) return;
        requireObject(value, label);
    }

    private String normalizeJson(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : JsonPayloads.parseJson(value).toString();
    }
}
