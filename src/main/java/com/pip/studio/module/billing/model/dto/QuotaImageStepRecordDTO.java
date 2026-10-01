package com.pip.studio.module.billing.model.dto;

/** 图片步骤的只读恢复证据；资产引用仍需由 material Owner 复核。 */
public record QuotaImageStepRecordDTO(QuotaStepSnapshotDTO step, String inputHash,
        QuotaImageReceiptDTO receipt) {
}
