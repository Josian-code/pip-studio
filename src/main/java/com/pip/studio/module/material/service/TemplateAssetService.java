package com.pip.studio.module.material.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.material.entity.TbTemplateAsset;
import com.pip.studio.module.material.mapper.TbTemplateAssetMapper;
import com.pip.studio.module.material.model.dto.TemplateAssetSnapshotDTO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static com.pip.studio.common.util.TextValues.blankDefault;
import static com.pip.studio.common.util.TextValues.nullToEmpty;

/**
 * 模板资产服务，负责导入模板源码和组件包快照的数据事实存取。
 */
@Service
@RequiredArgsConstructor
public class TemplateAssetService {

    private final TbTemplateAssetMapper templateAssetMapper;

    /**
     * 保存导入模板源码。相同工作空间、来源格式和源码摘要会复用同一条模板事实。
     *
     * @param workspaceId   工作空间 ID
     * @param ownerUserId   操作者用户 ID
     * @param accountId     当前账号 ID
     * @param templateName  模板名称
     * @param category      模板分类
     * @param sourceType    来源类型
     * @param sourceValue   来源值
     * @param sourceFormat  来源格式
     * @param sourceContent 模板源码
     * @return 模板资产快照
     */
    @Transactional(rollbackFor = Exception.class)
    public TemplateAssetSnapshotDTO saveImportedSource(Long workspaceId,
                                                       Long ownerUserId,
                                                       Long accountId,
                                                       String templateName,
                                                       String category,
        String sourceType,
        String sourceValue,
        String sourceFormat,
        String sourceContent) {
        if (workspaceId == null) {
            throw new BusinessException(Code.TEMPLATE_PARAM_INVALID);
        }
        String content = nullToEmpty(sourceContent).trim();
        if (content.isBlank()) {
            throw new BusinessException(Code.TEMPLATE_PARAM_INVALID);
        }
        String safeFormat = normalizeSourceFormat(sourceFormat);
        String sourceHash = sha1(content, 40);
        TbTemplateAsset row = templateAssetMapper.selectOne(new LambdaQueryWrapper<TbTemplateAsset>()
                .eq(TbTemplateAsset::getWorkspaceId, workspaceId)
                .eq(TbTemplateAsset::getSourceFormat, safeFormat)
                .eq(TbTemplateAsset::getSourceHash, sourceHash)
                .last("limit 1"));
        LocalDateTime now = LocalDateTime.now();
        if (row == null) {
            row = new TbTemplateAsset();
            row.setWorkspaceId(workspaceId);
            row.setRefreshTime(0L);
            row.setVersion(0L);
            row.setDeleted(0);
            row.setCreateTime(now);
            row.setStatus("source_saved");
        }
        row.setOwnerUserId(ownerUserId);
        row.setAccountId(accountId);
        row.setTemplateName(blankDefault(templateName, "用户导入模板"));
        row.setCategory(blankDefault(category, "用户上传"));
        row.setSourceType(blankDefault(sourceType, "uploaded_template"));
        row.setSourceValue(nullToEmpty(sourceValue));
        row.setSourceFormat(safeFormat);
        row.setSourceHash(sourceHash);
        row.setSourceContent(content);
        row.setTemplateId(templateId(row.getCategory(), row.getTemplateName(), safeFormat, sourceHash));
        row.setUpdateTime(now);
        if (row.getId() == null) {
            templateAssetMapper.insert(row);
        } else {
            templateAssetMapper.updateById(row);
        }
        return toSnapshot(row);
    }

    /**
     * 保存模板组件包快照。
     *
     * @param workspaceId      工作空间 ID
     * @param templateId       模板 ID
     * @param stylePackJson    组件包 JSON
     * @param summaryJson      摘要 JSON
     * @param previewHtml      预览 HTML
     * @param extractionMode   提取模式
     * @param engineVersion    引擎版本
     * @return 模板资产快照
     */
    @Transactional(rollbackFor = Exception.class)
    public TemplateAssetSnapshotDTO saveStylePack(Long workspaceId,
                                                  String templateId,
                                                  String stylePackJson,
                                                  String summaryJson,
                                                  String previewHtml,
                                                  String extractionMode,
                                                  String engineVersion) {
        if (workspaceId == null || nullToEmpty(templateId).isBlank()) {
            throw new BusinessException(Code.TEMPLATE_PARAM_INVALID);
        }
        TbTemplateAsset row = templateAssetMapper.selectOne(templateQuery(workspaceId, templateId).last("limit 1"));
        if (row == null) {
            throw new BusinessException(Code.TEMPLATE_NOT_FOUND);
        }
        row.setStylePackJson(nullToEmpty(stylePackJson));
        row.setSummaryJson(nullToEmpty(summaryJson));
        row.setPreviewHtml(nullToEmpty(previewHtml));
        row.setExtractionMode(blankDefault(extractionMode, "rules"));
        row.setEngineVersion(nullToEmpty(engineVersion));
        row.setStatus("ready");
        row.setUpdateTime(LocalDateTime.now());
        templateAssetMapper.updateById(row);
        return toSnapshot(row);
    }

    /**
     * 查询工作空间内所有有效模板资产。
     *
     * @param workspaceId 工作空间 ID
     * @return 模板资产快照列表
     */
    public List<TemplateAssetSnapshotDTO> listWorkspaceAssets(Long workspaceId) {
        if (workspaceId == null) {
            return List.of();
        }
        List<TbTemplateAsset> rows = templateAssetMapper.selectList(new LambdaQueryWrapper<TbTemplateAsset>()
                .eq(TbTemplateAsset::getWorkspaceId, workspaceId)
                .orderByDesc(TbTemplateAsset::getUpdateTime));
        List<TemplateAssetSnapshotDTO> result = new ArrayList<>();
        for (TbTemplateAsset row : rows) {
            result.add(toSnapshot(row));
        }
        return result;
    }

    /**
     * 查询工作空间内指定模板资产。
     *
     * @param workspaceId 工作空间 ID
     * @param templateKey 模板 ID、来源值或摘要中的 sourceFile
     * @return 模板资产快照；不存在时返回 null
     */
    public TemplateAssetSnapshotDTO findWorkspaceAsset(Long workspaceId, String templateKey) {
        String key = nullToEmpty(templateKey).trim();
        if (workspaceId == null || key.isBlank()) {
            return null;
        }
        List<TbTemplateAsset> rows = templateAssetMapper.selectList(new LambdaQueryWrapper<TbTemplateAsset>()
                .eq(TbTemplateAsset::getWorkspaceId, workspaceId));
        for (TbTemplateAsset row : rows) {
            if (matches(row, key)) {
                return toSnapshot(row);
            }
        }
        return null;
    }

    private LambdaQueryWrapper<TbTemplateAsset> templateQuery(Long workspaceId, String templateId) {
        return new LambdaQueryWrapper<TbTemplateAsset>()
                .eq(TbTemplateAsset::getWorkspaceId, workspaceId)
                .eq(TbTemplateAsset::getTemplateId, templateId);
    }

    private boolean matches(TbTemplateAsset row, String key) {
        if (row == null) {
            return false;
        }
        return key.equals(nullToEmpty(row.getTemplateId()))
                || key.equals(nullToEmpty(row.getSourceValue()))
                || key.equals(nullToEmpty(row.getTemplateName()));
    }

    private TemplateAssetSnapshotDTO toSnapshot(TbTemplateAsset row) {
        return TemplateAssetSnapshotDTO.builder()
                .workspaceId(row.getWorkspaceId())
                .templateId(nullToEmpty(row.getTemplateId()))
                .templateName(nullToEmpty(row.getTemplateName()))
                .category(nullToEmpty(row.getCategory()))
                .sourceType(nullToEmpty(row.getSourceType()))
                .sourceValue(nullToEmpty(row.getSourceValue()))
                .sourceFormat(nullToEmpty(row.getSourceFormat()))
                .sourceHash(nullToEmpty(row.getSourceHash()))
                .sourceContent(nullToEmpty(row.getSourceContent()))
                .stylePackJson(nullToEmpty(row.getStylePackJson()))
                .summaryJson(nullToEmpty(row.getSummaryJson()))
                .previewHtml(nullToEmpty(row.getPreviewHtml()))
                .extractionMode(nullToEmpty(row.getExtractionMode()))
                .engineVersion(nullToEmpty(row.getEngineVersion()))
                .status(nullToEmpty(row.getStatus()))
                .build();
    }

    private String normalizeSourceFormat(String sourceFormat) {
        String normalized = nullToEmpty(sourceFormat).toLowerCase();
        return "markdown".equals(normalized) ? "markdown" : "html";
    }

    private String templateId(String category, String templateName, String sourceFormat, String sourceHash) {
        return "tpl_" + sha1(nullToEmpty(category) + "\n" + nullToEmpty(templateName) + "\n" + nullToEmpty(sourceFormat) + "\n" + sourceHash, 12);
    }

    private String sha1(String text, int length) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-1");
            byte[] bytes = digest.digest(nullToEmpty(text).getBytes(StandardCharsets.UTF_8));
            StringBuilder builder = new StringBuilder();
            for (byte item : bytes) {
                builder.append(String.format("%02x", item));
            }
            String value = builder.toString();
            return value.substring(0, Math.min(length, value.length()));
        } catch (Exception ignored) {
            return "";
        }
    }
}
