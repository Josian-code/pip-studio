package com.pip.studio.module.publish.model.dto;

/** 追加式审核事实；current=false 表示晚到旧事件已保存但不改变当前结果。 */
public record PublishProviderStatusDTO(Long receiptId, String status, long providerSequence, boolean current) {}
