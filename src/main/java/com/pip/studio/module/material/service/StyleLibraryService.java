package com.pip.studio.module.material.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.pip.studio.module.material.entity.TbStyleLibrary;
import com.pip.studio.module.material.mapper.TbStyleLibraryMapper;
import com.pip.studio.module.material.model.dto.StyleLibraryItemDTO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static com.pip.studio.common.util.TextValues.blankDefault;
import static com.pip.studio.common.util.TextValues.nullToEmpty;

/**
 * 风格库服务，负责品牌风格列表读取和序列化。
 */
@Service
@RequiredArgsConstructor
public class StyleLibraryService {

    private final TbStyleLibraryMapper styleLibraryMapper;

    /**
     * 查询工作空间风格列表。
     *
     * @param workspaceId 工作空间 ID
     * @param accountId   当前账号 ID
     * @return 风格展示条目
     */
    public List<StyleLibraryItemDTO> listStyles(Long workspaceId, Long accountId) {
        if (workspaceId == null) {
            return List.of();
        }
        LambdaQueryWrapper<TbStyleLibrary> wrapper = new LambdaQueryWrapper<TbStyleLibrary>()
                .eq(TbStyleLibrary::getWorkspaceId, workspaceId)
                .orderByDesc(TbStyleLibrary::getUpdateTime);
        if (accountId != null) {
            wrapper.and(item -> item.isNull(TbStyleLibrary::getAccountId).or().eq(TbStyleLibrary::getAccountId, accountId));
        }
        List<TbStyleLibrary> rows = styleLibraryMapper.selectList(wrapper);
        List<StyleLibraryItemDTO> result = new ArrayList<>();
        Set<String> seenLinkSources = new HashSet<>();
        for (TbStyleLibrary row : rows) {
            String sourceType = nullToEmpty(row.getSourceType());
            String sourceValue = nullToEmpty(row.getSourceValue());
            if ("link".equals(sourceType) && !sourceValue.isBlank()) {
                String dedupeKey = sourceType + "\n" + sourceValue;
                if (!seenLinkSources.add(dedupeKey)) {
                    continue;
                }
            }
            result.add(toStyleItem(row));
        }
        return result;
    }

    /**
     * 保存链接来源的风格记录。
     *
     * @param workspaceId 工作空间 ID
     * @param ownerUserId 操作者用户 ID
     * @param accountId   当前账号 ID
     * @param name        风格名称
     * @param sourceUrl   来源链接
     * @param themeKey    主题键
     * @param status      学习状态
     * @param notes       学习备注
     */
    @Transactional(rollbackFor = Exception.class)
    public void addStyleLink(Long workspaceId, Long ownerUserId, Long accountId, String name, String sourceUrl, String themeKey, String status, String notes) {
        addStyleLink(workspaceId, ownerUserId, accountId, name, sourceUrl, themeKey, status, notes, "", "");
    }

    /**
     * 保存链接来源的风格记录和学习产物。
     *
     * @param workspaceId   工作空间 ID
     * @param ownerUserId   操作者用户 ID
     * @param accountId     当前账号 ID
     * @param name          风格名称
     * @param sourceUrl     来源链接
     * @param themeKey      主题键
     * @param status        学习状态
     * @param notes         学习备注
     * @param themeCss      学习主题 CSS
     * @param snapshotHtml  学习模板骨架 HTML
     */
    @Transactional(rollbackFor = Exception.class)
    public void addStyleLink(Long workspaceId, Long ownerUserId, Long accountId, String name, String sourceUrl, String themeKey, String status, String notes, String themeCss, String snapshotHtml) {
        if (workspaceId == null) {
            return;
        }
        String safeName = nullToEmpty(name).strip();
        String safeUrl = nullToEmpty(sourceUrl).strip();
        LocalDateTime now = LocalDateTime.now();
        TbStyleLibrary row = styleLibraryMapper.selectOne(styleLinkQuery(workspaceId, accountId, safeName, safeUrl).last("limit 1"));
        if (row == null) {
            row = new TbStyleLibrary();
            row.setWorkspaceId(workspaceId);
            row.setOwnerUserId(ownerUserId);
            row.setAccountId(accountId);
            row.setSourceType("link");
            row.setSourceValue(safeUrl);
            row.setRefreshTime(0L);
            row.setVersion(0L);
            row.setDeleted(0);
            row.setCreateTime(now);
        }
        row.setWorkspaceId(workspaceId);
        row.setOwnerUserId(ownerUserId);
        row.setName(safeName);
        row.setThemeKey(blankDefault(themeKey, styleLinkThemeKey(safeName, safeUrl)));
        row.setStatus(blankDefault(status, "learning_failed"));
        row.setNotes(nullToEmpty(notes));
        row.setThemeCss(nullToEmpty(themeCss));
        row.setSnapshotHtml(nullToEmpty(snapshotHtml));
        row.setUpdateTime(now);
        if (row.getId() == null) {
            styleLibraryMapper.insert(row);
        } else {
            styleLibraryMapper.updateById(row);
        }
    }

    /**
     * 删除工作空间学习模板记录，同一账号下相同链接来源的记录需要一起清理。
     *
     * @param workspaceId 工作空间 ID
     * @param styleId     风格记录 ID
     * @return 删除结果和受影响的主题 key
     */
    @Transactional(rollbackFor = Exception.class)
    public DeleteStyleResult deleteLearnedStyle(Long workspaceId, Long styleId) {
        if (workspaceId == null || styleId == null) {
            return DeleteStyleResult.notFound();
        }
        TbStyleLibrary row = styleLibraryMapper.selectOne(new LambdaQueryWrapper<TbStyleLibrary>()
                .eq(TbStyleLibrary::getId, styleId)
                .eq(TbStyleLibrary::getWorkspaceId, workspaceId)
                .last("limit 1"));
        if (row == null) {
            return DeleteStyleResult.notFound();
        }
        List<TbStyleLibrary> relatedRows = relatedRowsForDelete(workspaceId, row);
        if (relatedRows.isEmpty()) {
            return DeleteStyleResult.notFound();
        }
        List<Long> deleteIds = new ArrayList<>();
        Set<String> themeKeys = new LinkedHashSet<>();
        for (TbStyleLibrary relatedRow : relatedRows) {
            deleteIds.add(relatedRow.getId());
            String themeKey = nullToEmpty(relatedRow.getThemeKey()).trim();
            if (!themeKey.isBlank()) {
                themeKeys.add(themeKey);
            }
        }
        styleLibraryMapper.deleteBatchIds(deleteIds);
        return new DeleteStyleResult(true, "学习模板已删除。", new ArrayList<>(themeKeys));
    }

    /**
     * 统计当前仍在使用指定主题 key 的风格记录数量。
     *
     * @param themeKey 主题 key
     * @return 有效风格记录数量
     */
    public long countActiveThemeReferences(String themeKey) {
        String normalized = nullToEmpty(themeKey).trim();
        if (normalized.isBlank()) {
            return 0L;
        }
        return styleLibraryMapper.selectCount(new LambdaQueryWrapper<TbStyleLibrary>()
                .eq(TbStyleLibrary::getThemeKey, normalized));
    }

    /**
     * 查询学习主题配置。
     *
     * @param themeKey 主题 key
     * @return 学习风格条目；不存在时返回 null
     */
    public StyleLibraryItemDTO findActiveTheme(String themeKey) {
        return findActiveTheme(null, themeKey);
    }

    /**
     * 按工作空间查询学习主题配置。
     *
     * @param workspaceId 工作空间 ID
     * @param themeKey    主题 key
     * @return 学习风格条目；不存在时返回 null
     */
    public StyleLibraryItemDTO findActiveTheme(Long workspaceId, String themeKey) {
        String normalized = nullToEmpty(themeKey).trim();
        if (normalized.isBlank()) {
            return null;
        }
        LambdaQueryWrapper<TbStyleLibrary> wrapper = new LambdaQueryWrapper<TbStyleLibrary>()
                .eq(TbStyleLibrary::getThemeKey, normalized);
        if (workspaceId != null) {
            wrapper.eq(TbStyleLibrary::getWorkspaceId, workspaceId);
        }
        TbStyleLibrary row = styleLibraryMapper.selectOne(wrapper.last("limit 1"));
        return row == null ? null : toStyleItem(row);
    }

    /**
     * 查询删除操作需要影响的风格记录。
     *
     * @param workspaceId 工作空间 ID
     * @param row         当前风格记录
     * @return 待删除风格记录列表
     */
    private List<TbStyleLibrary> relatedRowsForDelete(Long workspaceId, TbStyleLibrary row) {
        String sourceType = nullToEmpty(row.getSourceType()).trim();
        String sourceValue = nullToEmpty(row.getSourceValue()).trim();
        if ("link".equals(sourceType) && !sourceValue.isBlank()) {
            LambdaQueryWrapper<TbStyleLibrary> wrapper = new LambdaQueryWrapper<TbStyleLibrary>()
                    .eq(TbStyleLibrary::getWorkspaceId, workspaceId)
                    .eq(TbStyleLibrary::getSourceType, sourceType)
                    .eq(TbStyleLibrary::getSourceValue, sourceValue);
            if (row.getAccountId() == null) {
                wrapper.isNull(TbStyleLibrary::getAccountId);
            } else {
                wrapper.eq(TbStyleLibrary::getAccountId, row.getAccountId());
            }
            return styleLibraryMapper.selectList(wrapper);
        }
        return styleLibraryMapper.selectList(new LambdaQueryWrapper<TbStyleLibrary>()
                .eq(TbStyleLibrary::getId, row.getId())
                .eq(TbStyleLibrary::getWorkspaceId, workspaceId));
    }

    /**
     * 构造链接风格查询条件。
     *
     * @param workspaceId 工作空间 ID
     * @param accountId   当前账号 ID
     * @param name        风格名称
     * @param sourceUrl   来源链接
     * @return 查询条件
     */
    private LambdaQueryWrapper<TbStyleLibrary> styleLinkQuery(Long workspaceId, Long accountId, String name, String sourceUrl) {
        LambdaQueryWrapper<TbStyleLibrary> wrapper = new LambdaQueryWrapper<TbStyleLibrary>()
                .eq(TbStyleLibrary::getWorkspaceId, workspaceId)
                .eq(TbStyleLibrary::getSourceType, "link")
                .eq(TbStyleLibrary::getSourceValue, sourceUrl)
                .eq(TbStyleLibrary::getName, name);
        if (accountId == null) {
            wrapper.isNull(TbStyleLibrary::getAccountId);
        } else {
            wrapper.eq(TbStyleLibrary::getAccountId, accountId);
        }
        return wrapper;
    }

    /**
     * 构造链接风格主题键。
     *
     * @param name      风格名称
     * @param sourceUrl 来源链接
     * @return 主题键
     */
    private String styleLinkThemeKey(String name, String sourceUrl) {
        String seed = nullToEmpty(name) + "\n" + nullToEmpty(sourceUrl);
        return "link-" + Integer.toUnsignedString(seed.hashCode(), 16);
    }

    /**
     * 风格删除结果。
     *
     * @param deleted   是否删除成功
     * @param message   结果文案
     * @param themeKeys 受影响的主题 key
     */
    public record DeleteStyleResult(boolean deleted, String message, List<String> themeKeys) {

        /**
         * 构造记录不存在时的删除结果。
         *
         * @return 删除失败结果
         */
        public static DeleteStyleResult notFound() {
            return new DeleteStyleResult(false, "模板不存在或已经删除。", List.of());
        }
    }

    /**
     * 序列化风格记录。
     *
     * @param item 风格实体
     * @return 风格响应对象
     */
    private StyleLibraryItemDTO toStyleItem(TbStyleLibrary item) {
        String status = nullToEmpty(item.getStatus());
        String sourceType = nullToEmpty(item.getSourceType());
        String notes = normalizedNotes(item.getNotes());
        return StyleLibraryItemDTO.builder()
                .id(item.getId())
                .name(nullToEmpty(item.getName()))
                .status(status)
                .statusLabel(localizeStyleStatus(status))
                .sourceTypeLabel(localizeSourceType(sourceType))
                .themeKey(nullToEmpty(item.getThemeKey()))
                .notes(notes)
                .sourceValue(nullToEmpty(item.getSourceValue()))
                .updatedAt(formatTime(item.getUpdateTime()))
                .previewKind("")
                .previewKey("")
                .description(notes)
                .templateType("style_only")
                .sourceType(sourceType)
                .themeCss(nullToEmpty(item.getThemeCss()))
                .snapshotHtml(nullToEmpty(item.getSnapshotHtml()))
                .build();
    }

    /**
     * 归一化风格备注。
     *
     * @param notes 备注文本
     * @return 归一化后的备注文本
     */
    private String normalizedNotes(String notes) {
        return nullToEmpty(notes)
                .replace("结构快照", "版式骨架")
                .replace("样式与结构快照", "样式与版式骨架")
                .trim();
    }

    /**
     * 本地化来源类型。
     *
     * @param sourceType 来源类型
     * @return 展示名称
     */
    private String localizeSourceType(String sourceType) {
        return switch (sourceType) {
            case "hotspot" -> "热点写作";
            case "title" -> "标题生成";
            case "link" -> "链接改写";
            case "file" -> "文件生成";
            case "draft" -> "手动草稿";
            default -> sourceType;
        };
    }

    /**
     * 本地化风格状态。
     *
     * @param status 状态值
     * @return 展示名称
     */
    private String localizeStyleStatus(String status) {
        return switch (status) {
            case "ready" -> "已就绪";
            case "learning_failed" -> "学习失败";
            default -> status;
        };
    }

    /**
     * 格式化时间字段。
     *
     * @param value 时间值
     * @return 时间字符串
     */
    private String formatTime(LocalDateTime value) {
        return value == null ? "" : DateTimeFormatter.ISO_LOCAL_DATE_TIME.format(value);
    }
}
