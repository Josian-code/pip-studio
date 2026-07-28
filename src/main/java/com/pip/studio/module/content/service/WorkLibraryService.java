package com.pip.studio.module.content.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.content.entity.TbWorkLibraryFolder;
import com.pip.studio.module.content.entity.TbWorkLibraryItemState;
import com.pip.studio.module.content.mapper.TbWorkLibraryFolderMapper;
import com.pip.studio.module.content.mapper.TbWorkLibraryItemStateMapper;
import com.pip.studio.module.content.model.form.WorkLibraryFolderForm;
import com.pip.studio.module.content.model.form.WorkLibrarySaveForm;
import com.pip.studio.module.content.model.vo.WorkLibraryFolderVO;
import com.pip.studio.module.content.model.vo.WorkLibraryWorkspaceVO;
import com.pip.studio.module.workspace.service.WorkspaceService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 作品库服务，负责文件夹、收藏和自定义排序等作品管理状态。
 */
@Service
@RequiredArgsConstructor
public class WorkLibraryService {

    /**
     * 作品库快照最多保存的文件夹数量，避免异常请求写入过大视图状态。
     */
    private static final int MAX_FOLDER_COUNT = 500;
    /**
     * 作品库快照最多保存的作品状态数量，避免异常请求写入过大视图状态。
     */
    private static final int MAX_WORK_STATE_COUNT = 5000;
    /**
     * 数据库时间返回给前端的展示格式。
     */
    private static final DateTimeFormatter DATE_TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final TbWorkLibraryFolderMapper folderMapper;
    private final TbWorkLibraryItemStateMapper itemStateMapper;
    private final WorkspaceService workspaceApplicationService;

    /**
     * 查询当前用户默认工作空间的作品库管理状态。
     *
     * @param operatorUserId 操作者用户 ID
     * @param operatorName   操作者名称，可为空
     * @return 作品库工作区视图状态
     */
    public WorkLibraryWorkspaceVO workspaceSnapshot(Long operatorUserId, String operatorName) {
        Long workspaceId = requireWorkspaceId(operatorUserId, operatorName);
        List<TbWorkLibraryFolder> folders = folderMapper.selectList(new LambdaQueryWrapper<TbWorkLibraryFolder>()
                .eq(TbWorkLibraryFolder::getWorkspaceId, workspaceId)
                .orderByAsc(TbWorkLibraryFolder::getSortOrder)
                .orderByDesc(TbWorkLibraryFolder::getUpdateTime)
                .orderByDesc(TbWorkLibraryFolder::getId));
        Set<String> folderKeys = new LinkedHashSet<>();
        List<WorkLibraryFolderVO> folderResponses = new ArrayList<>();
        for (TbWorkLibraryFolder folder : folders) {
            String folderKey = normalizeKey(folder.getFolderKey());
            if (folderKey.isBlank() || folderKeys.contains(folderKey)) {
                continue;
            }
            folderKeys.add(folderKey);
            folderResponses.add(toFolderResponse(folder));
        }

        List<TbWorkLibraryItemState> states = itemStateMapper.selectList(new LambdaQueryWrapper<TbWorkLibraryItemState>()
                .eq(TbWorkLibraryItemState::getWorkspaceId, workspaceId)
                .orderByAsc(TbWorkLibraryItemState::getSortOrder)
                .orderByDesc(TbWorkLibraryItemState::getUpdateTime)
                .orderByDesc(TbWorkLibraryItemState::getId));
        List<String> favoriteWorkKeys = new ArrayList<>();
        List<String> workOrderKeys = new ArrayList<>();
        Map<String, String> workFolderMap = new LinkedHashMap<>();
        Set<String> orderedWorkKeys = new LinkedHashSet<>();
        Set<String> favoriteKeys = new LinkedHashSet<>();
        for (TbWorkLibraryItemState state : states) {
            String workKey = normalizeKey(state.getWorkKey());
            if (workKey.isBlank()) {
                continue;
            }
            if (Boolean.TRUE.equals(state.getFavorite()) && favoriteKeys.add(workKey)) {
                favoriteWorkKeys.add(workKey);
            }
            if (orderedWorkKeys.add(workKey)) {
                workOrderKeys.add(workKey);
            }
            String folderKey = normalizeKey(state.getFolderKey());
            if (!folderKey.isBlank() && folderKeys.contains(folderKey)) {
                workFolderMap.put(workKey, folderKey);
            }
        }

        return WorkLibraryWorkspaceVO.builder()
                .folders(folderResponses)
                .folderOrderIds(new ArrayList<>(folderKeys))
                .favoriteWorkKeys(favoriteWorkKeys)
                .workOrderKeys(workOrderKeys)
                .workFolderMap(workFolderMap)
                .build();
    }

    /**
     * 保存当前用户默认工作空间的作品库管理状态。
     * <p>
     * 该方法按前端当前作品库快照整体覆盖保存，涉及文件夹和作品状态两张表，必须在同一事务内完成。
     * </p>
     *
     * @param operatorUserId 操作者用户 ID
     * @param operatorName   操作者名称，可为空
     * @param form           作品库工作区视图状态保存请求
     * @return 保存后的作品库工作区视图状态
     */
    @Transactional(rollbackFor = Exception.class)
    public WorkLibraryWorkspaceVO saveWorkspaceSnapshot(Long operatorUserId, String operatorName, WorkLibrarySaveForm form) {
        Long workspaceId = requireWorkspaceId(operatorUserId, operatorName);
        WorkLibrarySaveForm payload = form == null ? new WorkLibrarySaveForm() : form;
        List<NormalizedFolder> folders = normalizeFolders(payload);
        Map<String, Integer> folderOrderIndex = orderIndex(payload.getFolderOrderIds(), MAX_FOLDER_COUNT);
        Set<String> folderKeys = new LinkedHashSet<>();
        for (NormalizedFolder folder : folders) {
            folderKeys.add(folder.id());
        }

        folderMapper.delete(new LambdaQueryWrapper<TbWorkLibraryFolder>()
                .eq(TbWorkLibraryFolder::getWorkspaceId, workspaceId));
        itemStateMapper.delete(new LambdaQueryWrapper<TbWorkLibraryItemState>()
                .eq(TbWorkLibraryItemState::getWorkspaceId, workspaceId));

        int fallbackOrder = folderOrderIndex.size();
        for (NormalizedFolder folder : folders) {
            TbWorkLibraryFolder row = new TbWorkLibraryFolder();
            row.setWorkspaceId(workspaceId);
            row.setFolderKey(folder.id());
            row.setName(folder.name());
            row.setParentKey(folderKeys.contains(folder.parentId()) ? folder.parentId() : "");
            row.setPinned(folder.pinned());
            row.setSortOrder(folderOrderIndex.getOrDefault(folder.id(), fallbackOrder++));
            row.setCreateUserId(operatorUserId);
            row.setUpdateUserId(operatorUserId);
            folderMapper.insert(row);
        }

        List<String> favoriteWorkKeys = normalizeKeys(payload.getFavoriteWorkKeys(), MAX_WORK_STATE_COUNT);
        List<String> workOrderKeys = normalizeKeys(payload.getWorkOrderKeys(), MAX_WORK_STATE_COUNT);
        Map<String, String> workFolderMap = normalizeWorkFolderMap(payload.getWorkFolderMap(), folderKeys);
        Map<String, Integer> workOrderIndex = orderIndex(workOrderKeys, MAX_WORK_STATE_COUNT);
        Set<String> stateWorkKeys = new LinkedHashSet<>();
        stateWorkKeys.addAll(workOrderKeys);
        stateWorkKeys.addAll(favoriteWorkKeys);
        stateWorkKeys.addAll(workFolderMap.keySet());
        int stateLimit = 0;
        Set<String> favoriteSet = new LinkedHashSet<>(favoriteWorkKeys);
        for (String workKey : stateWorkKeys) {
            if (stateLimit++ >= MAX_WORK_STATE_COUNT) {
                break;
            }
            TbWorkLibraryItemState row = new TbWorkLibraryItemState();
            row.setWorkspaceId(workspaceId);
            row.setWorkKey(workKey);
            row.setFolderKey(workFolderMap.getOrDefault(workKey, ""));
            row.setFavorite(favoriteSet.contains(workKey));
            row.setSortOrder(workOrderIndex.getOrDefault(workKey, stateLimit + MAX_WORK_STATE_COUNT));
            row.setArchived(false);
            row.setCreateUserId(operatorUserId);
            row.setUpdateUserId(operatorUserId);
            itemStateMapper.insert(row);
        }

        return workspaceSnapshot(operatorUserId, operatorName);
    }

    private Long requireWorkspaceId(Long operatorUserId, String operatorName) {
        if (operatorUserId == null) {
            throw new BusinessException(Code.USER_NOT_FOUND);
        }
        Long workspaceId = workspaceApplicationService.ensureDefaultWorkspaceId(operatorUserId, text(operatorName));
        if (workspaceId == null || !workspaceApplicationService.isActiveMember(workspaceId, operatorUserId)) {
            throw new BusinessException(Code.ACCESS_DENIED);
        }
        return workspaceId;
    }

    private List<NormalizedFolder> normalizeFolders(WorkLibrarySaveForm payload) {
        List<WorkLibraryFolderForm> source = payload.getFolders() == null ? List.of() : payload.getFolders();
        List<NormalizedFolder> result = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        for (WorkLibraryFolderForm item : source) {
            if (result.size() >= MAX_FOLDER_COUNT) {
                break;
            }
            String id = normalizeKey(item == null ? "" : item.getId());
            String name = text(item == null ? "" : item.getName());
            if (id.isBlank() || name.isBlank() || seen.contains(id)) {
                continue;
            }
            seen.add(id);
            result.add(new NormalizedFolder(
                    id,
                    name,
                    normalizeKey(item.getParentId()),
                    Boolean.TRUE.equals(item.getPinned())
            ));
        }
        return result;
    }

    private Map<String, String> normalizeWorkFolderMap(Map<String, String> source, Set<String> folderKeys) {
        if (source == null || source.isEmpty()) {
            return Map.of();
        }
        Map<String, String> result = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : source.entrySet()) {
            if (result.size() >= MAX_WORK_STATE_COUNT) {
                break;
            }
            String workKey = normalizeKey(entry.getKey());
            String folderKey = normalizeKey(entry.getValue());
            if (!workKey.isBlank() && folderKeys.contains(folderKey)) {
                result.put(workKey, folderKey);
            }
        }
        return result;
    }

    private List<String> normalizeKeys(List<String> source, int limit) {
        if (source == null || source.isEmpty()) {
            return List.of();
        }
        List<String> result = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        for (String item : source) {
            if (result.size() >= limit) {
                break;
            }
            String key = normalizeKey(item);
            if (!key.isBlank() && seen.add(key)) {
                result.add(key);
            }
        }
        return result;
    }

    private Map<String, Integer> orderIndex(List<String> source, int limit) {
        List<String> keys = normalizeKeys(source, limit);
        Map<String, Integer> result = new LinkedHashMap<>();
        for (int index = 0; index < keys.size(); index++) {
            result.put(keys.get(index), index);
        }
        return result;
    }

    private WorkLibraryFolderVO toFolderResponse(TbWorkLibraryFolder folder) {
        return WorkLibraryFolderVO.builder()
                .id(normalizeKey(folder.getFolderKey()))
                .name(text(folder.getName()))
                .parentId(normalizeKey(folder.getParentKey()))
                .pinned(Boolean.TRUE.equals(folder.getPinned()))
                .createdAt(formatDateTime(folder.getCreateTime()))
                .updatedAt(formatDateTime(folder.getUpdateTime()))
                .build();
    }

    private String formatDateTime(LocalDateTime value) {
        return value == null ? "" : DATE_TIME_FORMATTER.format(value);
    }

    private String normalizeKey(String value) {
        return text(value).replaceAll("\\s+", "");
    }

    private String text(String value) {
        return value == null ? "" : value.trim();
    }

    private record NormalizedFolder(String id, String name, String parentId, boolean pinned) {
    }
}
