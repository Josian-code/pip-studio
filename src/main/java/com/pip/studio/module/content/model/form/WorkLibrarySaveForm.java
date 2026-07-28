package com.pip.studio.module.content.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.util.List;
import java.util.Map;

/**
 * 作品库工作区视图状态保存请求。
 */
@Data
@Schema(name = "WorkLibrarySaveForm", description = "作品库工作区视图状态保存请求")
public class WorkLibrarySaveForm {

    @Schema(description = "文件夹列表")
    private List<WorkLibraryFolderForm> folders;

    @Schema(description = "文件夹排序标识列表")
    private List<String> folderOrderIds;

    @Schema(description = "收藏作品标识列表")
    private List<String> favoriteWorkKeys;

    @Schema(description = "自定义排序作品标识列表")
    private List<String> workOrderKeys;

    @Schema(description = "作品标识到文件夹标识的映射")
    private Map<String, String> workFolderMap;
}
