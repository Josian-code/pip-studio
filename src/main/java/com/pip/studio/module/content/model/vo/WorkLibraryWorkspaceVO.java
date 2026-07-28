package com.pip.studio.module.content.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

import java.util.List;
import java.util.Map;

/**
 * 作品库工作区视图状态响应。
 */
@Value
@Builder
@Schema(name = "WorkLibraryWorkspaceVO", description = "作品库工作区视图状态响应")
public class WorkLibraryWorkspaceVO {

    @Schema(description = "文件夹列表")
    List<WorkLibraryFolderVO> folders;

    @Schema(description = "文件夹排序标识列表")
    List<String> folderOrderIds;

    @Schema(description = "收藏作品标识列表")
    List<String> favoriteWorkKeys;

    @Schema(description = "自定义排序作品标识列表")
    List<String> workOrderKeys;

    @Schema(description = "作品标识到文件夹标识的映射")
    Map<String, String> workFolderMap;
}
