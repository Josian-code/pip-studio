package com.pip.studio.module.publish.model.dto;

/** 对一页旧任务的数据库聚合关联，异常多包绑定不展开成无限列表。 */
public record LegacyPublishJobBindingDTO(
        Long jobId, Long bindingCount, Long packageId, Long contentItemId, Long accountId, Long commandId,
        Integer deleted
) {
}
