package com.pip.studio.module.content.model.dto;

/** 作品头行锁下核对的工作稿与选区；由 content Owner 用于后续冻结独立编辑输入。 */
public record ContentEditSelectionSnapshotDTO(
        Long workspaceId,
        Long itemVersion,
        ContentRevisionDTO base,
        ContentEditSelectionDTO selection) {
}
